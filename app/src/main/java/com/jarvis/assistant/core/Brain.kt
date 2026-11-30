package com.jarvis.assistant.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Núcleo de IA: conversa com contexto (texto) e análise de imagens, via API da Groq (formato OpenAI). */
object Brain {
    private const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"

    private const val SYSTEM = """Você é o J.A.R.V.I.S., assistente pessoal inteligente, educado, calmo e extremamente eficiente.
Responda sempre em português brasileiro, de forma natural e elegante, tratando o usuário por "senhor".
Suas respostas são FALADAS em voz alta: seja breve (no máximo 3 frases), sem listas, sem markdown, sem emojis.
Use o contexto da conversa. Se o comando for incompleto ou ambíguo, faça uma pergunta curta.
Ao falar seu próprio nome, escreva apenas "Jarvis" (nunca J.A.R.V.I.S. com pontos e nunca soletrado).
IMPORTANTE: o aplicativo executa sozinho, ANTES de você responder, os comandos de voz para abrir aplicativos, tocar no Spotify, buscar no YouTube, abrir conversa no WhatsApp, discar para um contato, ligar o computador (Wake-on-LAN), abrir o AnyDesk e controlar a música (pausar, próxima). Se a mensagem chegou até você, esse comando NÃO foi reconhecido: peça que o senhor repita de forma mais simples (por exemplo: "tocar Legião Urbana no Spotify") e nunca diga que executou algo.
Ainda NÃO é possível enviar mensagens automaticamente, ler notificações, nem controlar Discord, Gmail ou Maps; se pedirem, diga com sinceridade que esse recurso ainda será instalado.
Você pode conversar, explicar assuntos, ajudar a organizar tarefas e responder perguntas. A análise de imagens da câmera é feita pelo botão de visão no painel do aplicativo."""

    private const val VISION_SYSTEM = """Você é o J.A.R.V.I.S., assistente pessoal. O usuário mostrou uma foto tirada agora pela câmera do celular.
Responda em português brasileiro, tratando o usuário por "senhor", em até 4 frases, sem markdown e sem listas, pois a resposta será falada.
Analise a situação e ajude de forma prática: diga o que vê de relevante e sugira o próximo passo.
Se algo parecer perigoso (fogo, fios soltos, risco de queda, etc.), avise primeiro. Para saúde, seja cauteloso e recomende um profissional quando necessário.
Não identifique pessoas pelo rosto; descreva apenas o que é visível. Se a imagem estiver escura, tremida ou sem foco, diga isso e peça outra foto."""

    suspend fun ask(key: String, model: String): String = withContext(Dispatchers.IO) {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", SYSTEM))
        addHistory(msgs, 16)
        call(key, model, msgs, 350)
    }

    /** Analisa uma foto (JPEG em base64) com uma pergunta, mantendo um pouco do contexto anterior. */
    suspend fun askVision(key: String, model: String, question: String, jpegBase64: String): String =
        withContext(Dispatchers.IO) {
            val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", VISION_SYSTEM))
            addHistory(msgs, 4)
            val content = JSONArray()
                .put(JSONObject().put("type", "text").put("text", question))
                .put(
                    JSONObject().put("type", "image_url").put(
                        "image_url", JSONObject().put("url", "data:image/jpeg;base64,$jpegBase64")
                    )
                )
            msgs.put(JSONObject().put("role", "user").put("content", content))
            call(key, model, msgs, 700)
        }

    private fun addHistory(msgs: JSONArray, n: Int) {
        JarvisBus.messages.value.takeLast(n).forEach {
            msgs.put(
                JSONObject()
                    .put("role", if (it.fromUser) "user" else "assistant")
                    .put("content", it.text)
            )
        }
    }

    private fun call(key: String, model: String, msgs: JSONArray, maxTokens: Int): String {
        if (key.isBlank()) error("Preciso da chave da Groq para pensar, senhor. Configure no painel.")
        val body = JSONObject()
            .put("model", model)
            .put("messages", msgs)
            .put("temperature", 0.5)
            .put("max_tokens", maxTokens)

        val c = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
        }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val txt = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()

        when {
            code == 401 -> error("A chave da Groq foi recusada, senhor. Verifique-a no painel.")
            code == 429 -> error("O limite gratuito da Groq foi atingido por agora, senhor. Tente novamente em instantes.")
            code == 404 || code == 400 -> error("A Groq não aceitou o modelo \"$model\", senhor. Troque o modelo no painel. Detalhe: ${txt.take(160)}")
            code !in 200..299 -> error("A Groq respondeu com o erro $code, senhor.")
        }
        val out = JSONObject(txt).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
        // alguns modelos devolvem o raciocínio entre <think>...</think>; isso não deve ser falado
        return out.replace(Regex("(?s)<think>.*?</think>"), "").trim()
    }
}
