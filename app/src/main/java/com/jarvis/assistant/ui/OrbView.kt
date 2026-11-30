package com.jarvis.assistant.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import com.jarvis.assistant.core.JarvisState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Esfera holográfica 3D desenhada em Canvas: núcleo luminoso, corpo translúcido com meridianos e paralelos
 * girando, anéis inclinados com arcos, partículas orbitando e ondas de energia.
 * Cada estado do assistente muda velocidade, pulsos e ondas. Em espera, redesenha a ~25 fps para poupar bateria.
 */
class OrbView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    private val density = resources.displayMetrics.density
    private val pi = Math.PI.toFloat()
    private val cyan = Color.rgb(0, 229, 255)

    private var state = JarvisState.IDLE
    private var level = 0f
    private var target = 0f
    private var appear = 1f
    private var flash = 0f
    private var clock = 0f
    private var rot = 0f
    private var speed = 0.4f
    private var lastNs = 0L
    private var anim: ValueAnimator? = null

    private var bigR = 0f
    private var r = 0f

    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coreP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = cyan; strokeWidth = 1.2f * density }
    private val thinP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = cyan; strokeWidth = 0.8f * density; alpha = 60 }
    private val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(120, 240, 255); strokeWidth = 3f * density; strokeCap = Paint.Cap.ROUND }
    private val waveP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = cyan; strokeWidth = 2f * density }
    private val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(170, 250, 255) }
    private val rect = RectF()

    private val n = 36
    private val pa = FloatArray(n)
    private val pr = FloatArray(n)
    private val ps = FloatArray(n)
    private val pt = FloatArray(n)

    init {
        val rnd = java.util.Random(7)
        for (i in 0 until n) {
            pa[i] = rnd.nextFloat() * 2 * pi
            pr[i] = 1.1f + rnd.nextFloat() * 0.9f
            ps[i] = (0.3f + rnd.nextFloat()) * (if (rnd.nextBoolean()) 1f else -1f)
            pt[i] = rnd.nextFloat() * pi
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        bigR = min(w, h) / 2f * 0.96f
        r = bigR * 0.5f
        glowP.shader = RadialGradient(0f, 0f, bigR,
            intArrayOf(Color.argb(150, 0, 229, 255), Color.argb(50, 0, 145, 234), 0),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        bodyP.shader = RadialGradient(-r * 0.35f, -r * 0.35f, r * 1.5f,
            intArrayOf(Color.argb(170, 150, 245, 255), Color.argb(110, 0, 160, 240), Color.argb(60, 0, 60, 140)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        coreP.shader = RadialGradient(0f, 0f, r * 0.55f,
            intArrayOf(Color.WHITE, Color.argb(220, 120, 240, 255), 0),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
    }

    fun setState(s: JarvisState) {
        if (s == JarvisState.ACTIVATING) flash = 1f
        state = s
        invalidate()
    }

    /** Nível de áudio 0..1 (microfone ou voz do assistente). */
    fun pushLevel(v: Float) { target = max(target, v.coerceIn(0f, 1f)) }

    fun appear() {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 750
            interpolator = OvershootInterpolator(1.7f)
            addUpdateListener {
                val f = it.animatedValue as Float
                appear = 0.15f + 0.85f * f
                alpha = min(1f, f * 3f)
            }
            start()
        }
    }

    fun disappear(end: () -> Unit) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 500
            addUpdateListener {
                val f = it.animatedValue as Float
                appear = 0.3f + 0.7f * f
                alpha = f
            }
            addListener(object : AnimatorListenerAdapter() {
                var cancelled = false
                override fun onAnimationCancel(a: Animator) { cancelled = true }
                override fun onAnimationEnd(a: Animator) { if (!cancelled) end() }
            })
            start()
        }
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (lastNs == 0L) 0.016f else ((now - lastNs) / 1e9f).coerceIn(0.001f, 0.06f)
        lastNs = now
        if (bigR <= 0f) return

        val sp = when (state) {
            JarvisState.IDLE -> 0.35f
            JarvisState.ACTIVATING -> 2.2f
            JarvisState.LISTENING -> 1f
            JarvisState.PROCESSING -> 3f
            JarvisState.SPEAKING -> 1.4f
            JarvisState.INACTIVE -> 0.3f
        }
        speed += (sp - speed) * min(1f, dt * 4f)
        clock += dt
        rot += dt * speed
        target = max(0f, target - dt * 2.2f)
        level += (target - level) * min(1f, dt * 14f)
        flash = max(0f, flash - dt * 1.4f)

        c.save()
        c.translate(width / 2f, height / 2f)
        c.scale(appear, appear)

        // brilho externo
        val g = 1f + 0.05f * sin(clock * 2f) + level * 0.12f + flash * 0.25f
        c.save(); c.scale(g, g)
        glowP.alpha = (255 * min(1f, 0.55f + flash * 0.45f + level * 0.3f)).toInt()
        c.drawCircle(0f, 0f, bigR, glowP)
        c.restore()

        // corpo translúcido
        c.drawCircle(0f, 0f, r, bodyP)
        lineP.alpha = 200
        c.drawCircle(0f, 0f, r, lineP)

        // meridianos girando (efeito 3D)
        lineP.alpha = 90
        for (k in 0 until 6) {
            val w = abs(cos(rot * 0.5f + k * pi / 6f)) * r
            if (w > 1f) { rect.set(-w, -r, w, r); c.drawOval(rect, lineP) }
        }
        // paralelos
        for (lat in floatArrayOf(-0.66f, -0.33f, 0f, 0.33f, 0.66f)) {
            val rr = r * sqrt(1f - lat * lat)
            rect.set(-rr, lat * r - rr * 0.18f, rr, lat * r + rr * 0.18f)
            c.drawOval(rect, lineP)
        }

        // ondas de energia
        val wa = when (state) {
            JarvisState.ACTIVATING -> 1f
            JarvisState.LISTENING -> 0.15f + 0.85f * level
            JarvisState.SPEAKING -> 0.3f + 0.7f * level
            JarvisState.PROCESSING -> 0.25f
            else -> 0f
        }
        if (wa > 0.01f) {
            for (i in 0 until 3) {
                val p = (clock * 0.7f + i / 3f) % 1f
                waveP.alpha = ((1f - p) * wa * 200f).toInt().coerceIn(0, 255)
                c.drawCircle(0f, 0f, r * (1.05f + p * 0.95f), waveP)
            }
        }

        // anéis holográficos inclinados
        val ringBase = floatArrayOf(1.28f, 1.52f, 1.8f)
        val tilt = floatArrayOf(18f, -38f, 72f)
        for (i in 0..2) {
            val dir = if (i == 1) -1f else 1f
            c.save()
            c.rotate(tilt[i] + rot * 20f * (i + 1) * dir)
            c.scale(1f, 0.36f)
            val rad = r * ringBase[i] * (1f + 0.05f * level * (i + 1))
            rect.set(-rad, -rad, rad, rad)
            c.drawOval(rect, thinP)
            ringP.alpha = 150
            for (j in 0..2) c.drawArc(rect, rot * 50f * (i + 1) * dir + j * 120f, 70f, false, ringP)
            c.restore()
        }

        // partículas orbitando
        val count = if (state == JarvisState.IDLE) n / 2 else n
        for (i in 0 until count) {
            val a = pa[i] + clock * ps[i] * 0.6f * max(0.6f, speed)
            val rad = r * pr[i]
            val x0 = cos(a) * rad
            val y0 = sin(a) * rad * 0.42f
            val ct = cos(pt[i]); val st = sin(pt[i])
            val depth = (sin(a) + 1f) / 2f
            dotP.alpha = (70 + 170 * depth).toInt()
            c.drawCircle(x0 * ct - y0 * st, x0 * st + y0 * ct, (1.2f + 2f * depth) * density, dotP)
        }

        // núcleo luminoso
        val pulse = when (state) {
            JarvisState.PROCESSING -> 0.85f + 0.3f * sin(clock * 8f)
            JarvisState.IDLE -> 0.8f + 0.08f * sin(clock * 2f)
            else -> 0.9f + 0.1f * sin(clock * 3f)
        }
        val cs = pulse + level * 0.45f + flash * 0.6f
        c.save(); c.scale(cs, cs)
        c.drawCircle(0f, 0f, r * 0.55f, coreP)
        c.restore()

        c.restore()

        if (state == JarvisState.IDLE) postInvalidateDelayed(40) else postInvalidateOnAnimation()
    }
}
