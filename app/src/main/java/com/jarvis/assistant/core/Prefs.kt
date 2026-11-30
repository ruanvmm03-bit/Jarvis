package com.jarvis.assistant.core

import android.content.Context

/** Preferências simples (armazenamento privado do app). Etapa 2: mover as chaves para o Keystore. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    var groqKey: String
        get() = sp.getString("groq", "") ?: ""
        set(v) { sp.edit().putString("groq", v.trim()).apply() }

    var picoKey: String
        get() = sp.getString("pico", "") ?: ""
        set(v) { sp.edit().putString("pico", v.trim()).apply() }

    var idleOrb: Boolean
        get() = sp.getBoolean("idle_orb", false)
        set(v) { sp.edit().putBoolean("idle_orb", v).apply() }

    var model: String
        get() = sp.getString("model", "llama-3.3-70b-versatile") ?: "llama-3.3-70b-versatile"
        set(v) { sp.edit().putString("model", v).apply() }

    var visionModel: String
        get() = sp.getString("vision_model", "qwen/qwen3.6-27b") ?: "qwen/qwen3.6-27b"
        set(v) { sp.edit().putString("vision_model", v.trim()).apply() }
}
