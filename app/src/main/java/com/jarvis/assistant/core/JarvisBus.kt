package com.jarvis.assistant.core

import kotlinx.coroutines.flow.MutableStateFlow

enum class JarvisState { IDLE, ACTIVATING, LISTENING, PROCESSING, SPEAKING, INACTIVE }

data class ChatMessage(val fromUser: Boolean, val text: String)

/** Estado compartilhado entre o serviço (que roda em segundo plano) e a tela. */
object JarvisBus {
    val state = MutableStateFlow(JarvisState.IDLE)
    val running = MutableStateFlow(false)
    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val notice = MutableStateFlow<String?>(null)

    fun add(fromUser: Boolean, text: String) {
        messages.value = (messages.value + ChatMessage(fromUser, text)).takeLast(200)
    }

    fun clear() { messages.value = emptyList() }
}
