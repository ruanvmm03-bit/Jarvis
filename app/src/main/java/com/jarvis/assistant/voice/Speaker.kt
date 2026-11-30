package com.jarvis.assistant.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.jarvis.assistant.core.Prefs
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

/** Síntese de voz (Text-to-Speech do Android) em pt-BR. Voz, tom e velocidade vêm das preferências. */
class Speaker(ctx: Context, private val onLevel: (Float) -> Unit) : TextToSpeech.OnInitListener {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = TextToSpeech(app, this)
    private var ready = false
    private var failed = false
    private var pending: Pair<String, () -> Unit>? = null
    private val callbacks = HashMap<String, () -> Unit>()

    companion object {
        // "JARVIS", "J.A.R.V.I.S.", "J A R V I S"... o TTS soletra; trocamos por uma grafia que ele lê como palavra.
        private val NAME = Regex("""(?i)\bj[\s.]*a[\s.]*r[\s.]*v[\s.]*i[\s.]*s\b""")
        private val MARKDOWN = Regex("[*_#`>]")

        fun normalize(text: String): String = text.replace(NAME, "Járvis").replace(MARKDOWN, "")
    }

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) { failed = true; pending?.second?.invoke(); pending = null; return }
        t.language = Locale("pt", "BR")
        applyPrefs()
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { finish(id) }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { finish(id) }
            override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                main.post { onLevel(0.5f + Random.nextFloat() * 0.5f) }
            }
        })
        ready = true
        pending?.let { say(it.first, it.second) }
        pending = null
    }

    private fun ptVoices(): List<Voice> = try {
        tts?.voices?.filter { it.locale.language == "pt" && it.locale.country == "BR" }.orEmpty().sortedBy { it.name }
    } catch (_: Exception) { emptyList() }

    /** Nomes das vozes pt-BR instaladas (para o botão "Trocar voz"). */
    fun voiceNames(): List<String> = ptVoices().map { it.name }

    /** Reaplica voz, tom e velocidade salvos nas preferências. */
    fun applyPrefs() {
        val t = tts ?: return
        t.setPitch(prefs.voicePitch)
        t.setSpeechRate(prefs.voiceRate)
        try {
            val br = ptVoices()
            val chosen = br.firstOrNull { it.name == prefs.voiceName }
                ?: br.firstOrNull { it.name.contains("ptd") || (it.name.contains("male") && !it.name.contains("female")) }
            if (chosen != null) t.voice = chosen
        } catch (_: Exception) {}
    }

    private fun finish(id: String?) {
        main.post { id?.let { callbacks.remove(it) }?.invoke() }
    }

    fun say(text: String, onDone: () -> Unit) {
        if (failed) { onDone(); return }
        if (!ready) { pending = text to onDone; return }
        BeepGuard.restoreNow(app) // garante que o áudio não ficou silenciado pelo reconhecedor
        val id = UUID.randomUUID().toString()
        callbacks[id] = onDone
        tts?.speak(normalize(text), TextToSpeech.QUEUE_FLUSH, null, id)
    }

    fun stop() { callbacks.clear(); tts?.stop() }

    fun shutdown() { callbacks.clear(); tts?.stop(); tts?.shutdown(); tts = null }
}
