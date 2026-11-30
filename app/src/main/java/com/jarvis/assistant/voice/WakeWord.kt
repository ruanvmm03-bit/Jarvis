package com.jarvis.assistant.voice

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineManager
import ai.picovoice.porcupine.PorcupineManagerCallback
import android.content.Context

/**
 * Palavra de ativação "JARVIS" processada 100% no aparelho (Picovoice Porcupine).
 * Nenhum áudio é enviado à internet enquanto espera a palavra.
 */
class WakeWord(ctx: Context, accessKey: String, sensitivity: Float, private val onWake: () -> Unit) {
    private val manager: PorcupineManager = PorcupineManager.Builder()
        .setAccessKey(accessKey)
        .setKeyword(Porcupine.BuiltInKeyword.JARVIS)
        .setSensitivity(sensitivity)
        .build(ctx.applicationContext, PorcupineManagerCallback { onWake() })

    fun start() { try { manager.start() } catch (_: Exception) {} }
    fun stop() { try { manager.stop() } catch (_: Exception) {} }
    fun release() {
        try { manager.stop() } catch (_: Exception) {}
        try { manager.delete() } catch (_: Exception) {}
    }
}
