package com.jarvis.assistant.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Núcleo de IA: conversa com contexto (texto) e análise de imagens, via API da Groq (formato OpenAI). */
object Brain {
    private const val BASE = "https://api.groq.com/openai/v1"

    private class ModelRejected(val detail: String) : Exception(detail)

    // Modelos que funcionaram nesta sessão depois que o escolhido nas configurações foi recusado.
    @Volatile private var chatOverride: String? = null
    @Volatile private var visionOverride: String? = null

    private const val SYSTEM = """Você é o J.A.R.V.I.S., assistente pessoal inteligente, educado, calmo e extremamente eficiente.
Responda sempre em português brasileiro, de forma natural e elegante, tratando o usuário por "senhor".
Suas respostas são FALADAS em voz alta: seja breve (no máximo 3 frases), sem listas, sem markdown, sem emojis.
Use o contexto da conversa. Se o comando for incompleto ou ambíguo, faça uma pergunta curta.
IMPORTANTE: você ainda NÃO consegue executar ações no celular (abrir aplicativos, ligar, enviar mensagens, tocar música, ler notificações). Se pedirem isso, diga com sinceridade que esse recurso ainda será instalado, e nunca finja ter executado a ação.
Você pode conversar, explicar assuntos, ajudar a organizar tarefas e responder perguntas. A análise de imagens da câmera é feita pelo botão de visão no painel do aplicativo."""

    private const val VISION_SYSTEM = """Você é o J.A.R.V.I.S., assistente pessoal. O usuário mostrou uma foto tirada agora pela câmera do celular.
Responda em português brasileiro, tratando o usuário por "senhor", em até 4 frases, sem markdown e sem listas, pois a resposta será falada.
Analise a situação e ajude de forma prática: diga o que vê de relevante e sugira o próximo passo.
Se algo parecer perigoso (fogo, fios soltos, risco de queda, etc.), avise primeiro. Para saúde, seja cauteloso e recomende um profissional quando necessário.
Não identifique pessoas pelo rosto; descreva apenas o que é visível. Se a imagem estiver escura, tremida ou sem foco, diga isso e peça outra foto."""

    suspend fun ask(key: String, model: String): String = withContext(Dispatchers.IO) {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", SYSTEM))
        addHistory(msgs, 16)
        withModelFallback(key, vision = false, chosen = model) { m -> call(key, m, msgs, 350) }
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
            withModelFallback(key, vision = true, chosen = model) { m -> call(key, m, msgs, 700) }
        }

    /** Tenta o modelo escolhido; se a Groq o recusar, consulta a lista de modelos e tenta outro automaticamente. */
    private fun withModelFallback(key: String, vision: Boolean, chosen: String, run: (String) -> String): String {
        val first = (if (vision) visionOverride else chatOverride) ?: chosen
        try {
            return run(first)
        } catch (e: ModelRejected) {
            val alt = pickModel(key, vision, exclude = first)
                ?: error("A Groq não aceitou o modelo \"$first\" e não achei outro disponível, senhor. Detalhe: ${e.detail.take(140)}")
            try {
                val out = run(alt)
                if (vision) visionOverride = alt else chatOverride = alt
                return out
            } catch (e2: ModelRejected) {
                error("A Groq recusou o pedido, senhor. Modelos testados: $first e $alt. Detalhe: ${e2.detail.take(140)}")
            }
        }
    }

    private fun pickModel(key: String, vision: Boolean, exclude: String): String? {
        val ids = try { listModels(key) } catch (_: Exception) { return null }.filter { it != exclude }
        val prefs = if (vision)
            listOf("meta-llama/llama-4-scout-17b-16e-instruct", "meta-llama/llama-4-maverick-17b-128e-instruct", "qwen/qwen3.6-27b", "qwen/qwen3.8-27b")
        else
            listOf("llama-3.3-70b-versatile", "openai/gpt-oss-120b", "openai/gpt-oss-20b", "llama-3.1-8b-instant", "qwen/qwen3-32b", "moonshotai/kimi-k2-instruct-0905")
        prefs.firstOrNull { it in ids }?.let { return it }
        val skip = Regex("whisper|guard|tts|orpheus|embed|safeguard|playai|distil-whisper", RegexOption.IGNORE_CASE)
        return if (vision) ids.firstOrNull { Regex("scout|maverick|vision|qwen3\\.\\d|-vl", RegexOption.IGNORE_CASE).containsMatchIn(it) && !skip.containsMatchIn(it) }
        else ids.firstOrNull { !skip.containsMatchIn(it) }
    }

    private fun listModels(key: String): List<String> {
        val c = (URL("$BASE/models").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000
            setRequestProperty("Authorization", "Bearer $key")
        }
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        val arr = JSONObject(txt).getJSONArray("data")
        return (0 until arr.length()).map { arr.getJSONObject(it).getString("id") }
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

        val c = (URL("$BASE/chat/completions").openConnection() as HttpURLConnection).apply {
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
            code == 404 || code == 400 -> throw ModelRejected(txt)
            code !in 200..299 -> error("A Groq respondeu com o erro $code, senhor.")
        }
        val out = JSONObject(txt).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
        // alguns modelos devolvem o raciocínio entre <think>...</think>; isso não deve ser falado
        return out.replace(Regex("(?s)<think>.*?</think>"), "").trim()
    }
}
