package com.jarvis.assistant.core

import android.content.Context

/** Preferências simples (armazenamento privado do app). Etapa 3: mover as chaves para o Keystore. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    var groqKey: String
        get() = sp.getString("groq", "") ?: ""
        set(v) { sp.edit().putString("groq", v.trim()).apply() }

    var idleOrb: Boolean
        get() = sp.getBoolean("idle_orb", false)
        set(v) { sp.edit().putBoolean("idle_orb", v).apply() }

    var model: String
        get() = sp.getString("model", "llama-3.3-70b-versatile") ?: "llama-3.3-70b-versatile"
        set(v) { sp.edit().putString("model", v).apply() }

    var visionModel: String
        get() = sp.getString("vision_model", "qwen/qwen3.6-27b") ?: "qwen/qwen3.6-27b"
        set(v) { sp.edit().putString("vision_model", v.trim()).apply() }

    // ---- voz ----
    var voiceName: String
        get() = sp.getString("voice_name", "") ?: ""
        set(v) { sp.edit().putString("voice_name", v).apply() }

    var voicePitch: Float
        get() = sp.getFloat("voice_pitch", 0.85f)
        set(v) { sp.edit().putFloat("voice_pitch", v).apply() }

    var voiceRate: Float
        get() = sp.getFloat("voice_rate", 0.95f)
        set(v) { sp.edit().putFloat("voice_rate", v).apply() }

    // ---- serviços ----
    var wolMac: String
        get() = sp.getString("wol_mac", "") ?: ""
        set(v) { sp.edit().putString("wol_mac", v.trim()).apply() }

    var wolBroadcast: String
        get() = sp.getString("wol_bc", "255.255.255.255") ?: "255.255.255.255"
        set(v) { sp.edit().putString("wol_bc", v.trim()).apply() }

    var anydeskId: String
        get() = sp.getString("anydesk_id", "") ?: ""
        set(v) { sp.edit().putString("anydesk_id", v.trim()).apply() }
}
