package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Reconhecimento de fala (pt-BR) usado SOMENTE depois da palavra de ativação. Chamar na thread principal.
 * Silencia os "bipes" de microfone ligando/desligando do reconhecedor do Google durante a escuta.
 */
class Listener(
    private val ctx: Context,
    private val onLevel: (Float) -> Unit,
    private val onText: (String) -> Unit,
    private val onFail: (Int) -> Unit
) {
    private var rec: SpeechRecognizer? = null
    private var done = false
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mutedStreams = mutableListOf<Int>()

    private fun muteBeeps() {
        for (s in intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)) {
            try {
                if (!am.isStreamMute(s)) {
                    am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0)
                    mutedStreams.add(s)
                }
            } catch (_: Exception) { /* ex.: modo Não Perturbe não deixa alterar */ }
        }
    }

    private fun unmuteBeeps() {
        for (s in mutedStreams) {
            try { am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0) } catch (_: Exception) {}
        }
        mutedStreams.clear()
    }

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onFail(-1); return }
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                if (done) return
                done = true
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                release()
                if (t.isNullOrBlank()) onFail(SpeechRecognizer.ERROR_NO_MATCH) else onText(t)
            }
            override fun onError(error: Int) {
                if (done) return
                done = true
                release()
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
        muteBeeps()
        r.startListening(i)
    }

    fun cancel() { done = true; release() }

    private fun release() {
        rec?.let { try { it.cancel(); it.destroy() } catch (_: Exception) {} }
        rec = null
        unmuteBeeps()
    }
}
