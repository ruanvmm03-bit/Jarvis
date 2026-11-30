package com.jarvis.assistant.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

/** Síntese de voz (Text-to-Speech do Android) em pt-BR, tom grave. */
class Speaker(ctx: Context, private val onLevel: (Float) -> Unit) : TextToSpeech.OnInitListener {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = TextToSpeech(ctx.applicationContext, this)
    private var ready = false
    private var failed = false
    private var pending: Pair<String, () -> Unit>? = null
    private val callbacks = HashMap<String, () -> Unit>()

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) { failed = true; pending?.second?.invoke(); pending = null; return }
        t.language = Locale("pt", "BR")
        t.setPitch(0.72f)
        t.setSpeechRate(0.96f)
        // Tenta escolher uma voz masculina pt-BR (os nomes variam conforme o fabricante).
        try {
            val br = t.voices?.filter { it.locale.language == "pt" && it.locale.country == "BR" }.orEmpty()
            val male = br.firstOrNull { it.name.contains("ptd") || (it.name.contains("male") && !it.name.contains("female")) }
            if (male != null) t.voice = male
        } catch (_: Exception) {}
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

    private fun finish(id: String?) {
        main.post { id?.let { callbacks.remove(it) }?.invoke() }
    }

    fun say(text: String, onDone: () -> Unit) {
        if (failed) { onDone(); return }
        if (!ready) { pending = text to onDone; return }
        val id = UUID.randomUUID().toString()
        callbacks[id] = onDone
        val clean = text.replace(Regex("[*_#`>]"), "")
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    fun stop() { callbacks.clear(); tts?.stop() }

    fun shutdown() { callbacks.clear(); tts?.stop(); tts?.shutdown(); tts = null }
}
