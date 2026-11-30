package com.jarvis.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.core.Brain
import com.jarvis.assistant.core.JarvisBus
import com.jarvis.assistant.core.JarvisState
import com.jarvis.assistant.core.Prefs
import com.jarvis.assistant.ui.OrbOverlay
import com.jarvis.assistant.voice.Listener
import com.jarvis.assistant.voice.Speaker
import com.jarvis.assistant.voice.WakeWord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Serviço em primeiro plano (tipo microfone): espera "JARVIS", mostra a esfera, ouve, pensa e fala.
 * Fluxo: palavra-chave -> esfera + saudação -> escuta -> IA -> fala -> escuta de novo, até haver silêncio.
 */
class JarvisService : Service() {

    companion object {
        const val ACTION_STOP = "com.jarvis.assistant.STOP"
        const val ACTION_LISTEN = "com.jarvis.assistant.LISTEN"
        private const val CHANNEL = "jarvis"
        private const val NOTIF_ID = 1

        fun start(ctx: Context, action: String? = null) {
            val i = Intent(ctx, JarvisService::class.java)
            action?.let { i.action = it }
            ContextCompat.startForegroundService(ctx, i)
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, JarvisService::class.java)) }
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var prefs: Prefs
    private lateinit var speaker: Speaker
    private var overlay: OrbOverlay? = null
    private var wake: WakeWord? = null
    private var listener: Listener? = null
    private var inConversation = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        speaker = Speaker(this) { overlay?.level(it) }
        overlay = OrbOverlay(this, object : OrbOverlay.Callbacks {
            override fun onTap() { main.post { onOrbTap() } }
            override fun onLongPress() {
                startActivity(Intent(this@JarvisService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            override fun onClose() { main.post { closeOrb() } }
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        try {
            goForeground()
        } catch (e: Exception) {
            JarvisBus.notice.value = "O Android não permitiu iniciar o serviço em segundo plano: ${e.message}"
            stopSelf(); return START_NOT_STICKY
        }
        JarvisBus.running.value = true
        if (wake == null) startWake()
        if (prefs.idleOrb && !inConversation) showIdleOrb()
        if (intent?.action == ACTION_LISTEN) main.post { if (!inConversation) begin(greet = false) }
        return START_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "JARVIS ativo", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, JarvisService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("J.A.R.V.I.S. ativo")
            .setContentText("Diga \"JARVIS\" para começar.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Desativar", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(NOTIF_ID, n)
    }

    private fun startWake() {
        val key = prefs.picoKey
        if (key.isBlank()) {
            JarvisBus.notice.value = "Informe a chave da Picovoice para ativar a palavra JARVIS. O botão \"Falar agora\" e o toque na esfera funcionam sem ela."
            return
        }
        try {
            val w = WakeWord(this, key, 0.7f) { main.post { if (!inConversation) begin(greet = true) } }
            w.start()
            wake = w
            JarvisBus.notice.value = null
        } catch (e: Exception) {
            wake = null
            JarvisBus.notice.value = "Palavra-chave indisponível: ${e.message}"
        }
    }

    private fun setState(s: JarvisState) {
        JarvisBus.state.value = s
        overlay?.setState(s)
    }

    private fun showIdleOrb() {
        if (overlay?.show(compact = true, animate = overlay?.visible != true) == false) noOverlayNotice()
        setState(JarvisState.IDLE)
    }

    private fun noOverlayNotice() {
        JarvisBus.notice.value = "Sem a permissão \"Sobrepor a outros apps\" a esfera não aparece; só a voz funciona."
    }

    private fun begin(greet: Boolean) {
        inConversation = true
        wake?.stop()
        setState(JarvisState.ACTIVATING)
        if (overlay?.show(compact = false, animate = overlay?.visible != true) == false) noOverlayNotice()
        if (greet) speaker.say("Sim, senhor. Estou ouvindo.") { listen() }
        else main.postDelayed({ listen() }, 300)
    }

    private fun onOrbTap() {
        when {
            !inConversation -> begin(greet = false)
            JarvisBus.state.value == JarvisState.SPEAKING -> { speaker.stop(); listen() }
            else -> {}
        }
    }

    private fun listen() {
        if (!inConversation) return
        setState(JarvisState.LISTENING)
        listener = Listener(this, { overlay?.level(it) }, { handleText(it) }, { handleFail(it) }).also { it.start() }
    }

    private fun handleText(text: String) {
        JarvisBus.add(true, text)
        val t = text.lowercase()
        if (listOf("tchau", "até logo", "pode fechar", "encerrar", "dispensado").any { t.contains(it) }) {
            speakThenEnd("Até logo, senhor.")
            return
        }
        setState(JarvisState.PROCESSING)
        scope.launch {
            val reply = try {
                Brain.ask(prefs.groqKey, prefs.model)
            } catch (e: Exception) {
                e.message?.takeIf { it.contains("senhor") } ?: "Desculpe, senhor. Não consegui falar com a inteligência artificial. Verifique a internet."
            }
            if (!inConversation) return@launch
            JarvisBus.add(false, reply)
            setState(JarvisState.SPEAKING)
            speaker.say(reply) { if (inConversation) listen() }
        }
    }

    private fun handleFail(code: Int) {
        when (code) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT -> end()
            -1 -> speakThenEnd("O reconhecimento de voz do Google não está disponível neste aparelho, senhor.")
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> speakThenEnd("Preciso da permissão do microfone, senhor.")
            else -> speakThenEnd("Não consegui ouvi-lo, senhor. Verifique a conexão com a internet.")
        }
    }

    private fun speakThenEnd(msg: String) {
        setState(JarvisState.SPEAKING)
        speaker.say(msg) { end() }
    }

    private fun end() {
        if (!inConversation) return
        inConversation = false
        listener?.cancel(); listener = null
        speaker.stop()
        setState(JarvisState.INACTIVE)
        if (prefs.idleOrb) {
            overlay?.show(compact = true, animate = false)
            setState(JarvisState.IDLE)
        } else {
            overlay?.hide()
        }
        JarvisBus.state.value = JarvisState.IDLE
        wake?.start()
    }

    private fun closeOrb() {
        if (inConversation) end()
        overlay?.hide()
    }

    override fun onDestroy() {
        inConversation = false
        listener?.cancel()
        wake?.release(); wake = null
        speaker.shutdown()
        overlay?.removeNow()
        scope.cancel()
        JarvisBus.running.value = false
        JarvisBus.state.value = JarvisState.IDLE
        super.onDestroy()
    }
}
