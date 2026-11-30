package com.jarvis.assistant.ui

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.jarvis.assistant.core.JarvisState

/** Janela flutuante (SYSTEM_ALERT_WINDOW) que mostra a esfera sobre qualquer aplicativo. */
class OrbOverlay(private val ctx: Context, private val cb: Callbacks) {

    interface Callbacks { fun onTap(); fun onLongPress(); fun onClose() }

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val dm = ctx.resources.displayMetrics
    private val dp = dm.density
    private val big = (220 * dp).toInt()
    private val small = (96 * dp).toInt()
    private val handler = Handler(Looper.getMainLooper())

    private var root: FrameLayout? = null
    private var orb: OrbView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var state = JarvisState.IDLE
    private var posX = -1
    private var posY = -1

    val visible: Boolean get() = root != null

    fun canDraw(): Boolean = Settings.canDrawOverlays(ctx)

    fun show(compact: Boolean, animate: Boolean): Boolean {
        if (!canDraw()) return false
        try {
            if (root == null) create(compact) else resize(compact)
            if (animate) orb?.appear()
            return true
        } catch (_: Exception) {
            root = null
            return false
        }
    }

    fun hide() {
        val o = orb ?: return
        o.disappear { removeNow() }
    }

    fun removeNow() {
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        root = null; orb = null; lp = null
    }

    fun setState(s: JarvisState) { state = s; orb?.setState(s) }
    fun level(v: Float) { orb?.pushLevel(v) }

    private fun create(compact: Boolean) {
        val size = if (compact) small else big
        if (posX < 0) {
            posX = dm.widthPixels - size - (12 * dp).toInt()
            posY = (dm.heightPixels * 0.25f).toInt()
        }
        val o = OrbView(ctx)
        o.setState(state)
        val r = FrameLayout(ctx)
        r.addView(o, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val x = TextView(ctx).apply {
            text = "✕"
            setTextColor(0xFF7FDBFF.toInt())
            textSize = 14f
            gravity = Gravity.CENTER
            setOnClickListener { cb.onClose() }
        }
        r.addView(x, FrameLayout.LayoutParams((26 * dp).toInt(), (26 * dp).toInt(), Gravity.TOP or Gravity.END))

        val p = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; this.x = posX; this.y = posY }

        r.setOnTouchListener(DragTouch(p))
        wm.addView(r, p)
        root = r; orb = o; lp = p
    }

    private fun resize(compact: Boolean) {
        val p = lp ?: return
        val size = if (compact) small else big
        if (p.width == size) return
        val diff = (p.width - size) / 2
        p.x = (p.x + diff).coerceIn(0, max0(dm.widthPixels - size))
        p.y = (p.y + diff).coerceIn((24 * dp).toInt(), max0(dm.heightPixels - size))
        p.width = size; p.height = size
        posX = p.x; posY = p.y
        root?.let { wm.updateViewLayout(it, p) }
    }

    private fun max0(v: Int) = if (v < 0) 0 else v

    private inner class DragTouch(private val p: WindowManager.LayoutParams) : android.view.View.OnTouchListener {
        private var downX = 0f; private var downY = 0f
        private var startX = 0; private var startY = 0
        private var dragging = false
        private var longFired = false
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private val longRun = Runnable { longFired = true; cb.onLongPress() }

        override fun onTouch(v: android.view.View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y
                    dragging = false; longFired = false
                    handler.postDelayed(longRun, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)) {
                        dragging = true; handler.removeCallbacks(longRun)
                    }
                    if (dragging) {
                        p.x = (startX + dx.toInt()).coerceIn(0, max0(dm.widthPixels - p.width))
                        p.y = (startY + dy.toInt()).coerceIn((24 * dp).toInt(), max0(dm.heightPixels - p.height))
                        posX = p.x; posY = p.y
                        try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longRun)
                    if (!dragging && !longFired) cb.onTap()
                }
                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longRun)
            }
            return true
        }
    }
}
