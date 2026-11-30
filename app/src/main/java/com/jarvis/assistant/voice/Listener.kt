package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Silencia os "bips" do reconhecedor de voz do Google (o de início e o de quando o microfone para).
 * Os canais são silenciados antes de ouvir e devolvidos ao normal logo depois. Só desfaz o que ele mesmo silenciou.
 */
object BeepGuard {
    private val streams = intArrayOf(
        AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM,
        AudioManager.STREAM_RING, AudioManager.STREAM_MUSIC
    )
    private val mutedByUs = mutableSetOf<Int>()
    private val h = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    fun mute(ctx: Context) {
        pending?.let { h.removeCallbacks(it) }; pending = null
        val am = ctx.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        for (s in streams) {
            if (s in mutedByUs) continue
            try {
                if (!am.isStreamMute(s)) { am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0); mutedByUs.add(s) }
            } catch (_: Exception) { /* modo Não Perturbe pode negar alguns canais */ }
        }
    }

    /** Devolve o som depois de um pequeno atraso (para o bip final não escapar). */
    fun restoreSoon(ctx: Context, delayMs: Long = 300) {
        pending?.let { h.removeCallbacks(it) }
        val r = Runnable { restoreNow(ctx) }
        pending = r
        h.postDelayed(r, delayMs)
    }

    fun restoreNow(ctx: Context) {
        pending?.let { h.removeCallbacks(it) }; pending = null
        if (mutedByUs.isEmpty()) return
        val am = ctx.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        for (s in mutedByUs) {
            try { am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0) } catch (_: Exception) {}
        }
        mutedByUs.clear()
    }
}

/** Reconhecimento de fala (pt-BR) usado SOMENTE depois da palavra de ativação. Chamar na thread principal. */
class Listener(
    private val ctx: Context,
    private val onLevel: (Float) -> Unit,
    private val onText: (String) -> Unit,
    private val onFail: (Int) -> Unit
) {
    private var rec: SpeechRecognizer? = null
    private var done = false

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onFail(-1); return }
        BeepGuard.mute(ctx)
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                if (done) return
                done = true
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                release()
                BeepGuard.restoreSoon(ctx)
                if (t.isNullOrBlank()) onFail(SpeechRecognizer.ERROR_NO_MATCH) else onText(t)
            }
            override fun onError(error: Int) {
                if (done) return
                done = true
                release()
                BeepGuard.restoreSoon(ctx)
                onFail(error)
            }
            override fun onRmsChanged(rmsdB: Float) { onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        r.startListening(i)
    }

    fun cancel() { done = true; release(); BeepGuard.restoreNow(ctx) }

    private fun release() {
        rec?.let { try { it.cancel(); it.destroy() } catch (_: Exception) {} }
        rec = null
    }
}
