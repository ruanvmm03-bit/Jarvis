package com.jarvis.assistant.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FilterInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Palavra de ativação "JARVIS" 100% offline e SEM conta/chave, usando o Vosk (código aberto).
 * O reconhecedor só conhece "jarvis" (gramática restrita), então é leve. Nada sai do aparelho.
 * Na primeira vez baixa o modelo pequeno de português (~30 MB) para a memória interna do app.
 * Chamar na thread principal. start() e stop() podem ser chamados várias vezes.
 */
class WakeWord(
    ctx: Context,
    private val onStatus: (String?) -> Unit,
    private val onWake: () -> Unit
) {
    private val app = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null
    private var wanted = false
    private var triggered = false
    private var preparing = false
    private var released = false

    companion object {
        private const val MODEL_NAME = "vosk-model-small-pt-0.3"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
        // o modelo em português às vezes escreve o nome de formas parecidas; aceitamos as variações
        private const val GRAMMAR = """["jarvis", "jarves", "jarbas", "já vis", "[unk]"]"""
        private val HITS = listOf("jarvis", "jarves", "jarbas", "já vis", "ja vis")
    }

    fun start() {
        if (released) return
        wanted = true
        if (service != null) return
        val m = model
        if (m == null) prepare() else listen(m)
    }

    /** Para de ouvir e LIBERA o microfone (necessário antes do reconhecimento de comandos). */
    fun stop() {
        wanted = false
        halt()
    }

    fun release() {
        released = true
        wanted = false
        halt()
        val m = model; model = null
        main.postDelayed({ try { m?.close() } catch (_: Exception) {} }, 1000)
    }

    private fun halt() {
        val s = service; service = null
        try { s?.stop() } catch (_: Exception) {}
        try { s?.shutdown() } catch (_: Exception) {}
        val r = recognizer; recognizer = null
        // fecha com atraso: o Vosk ainda pode entregar um resultado final na fila da thread principal
        main.postDelayed({ try { r?.close() } catch (_: Exception) {} }, 1000)
    }

    private fun listen(m: Model) {
        if (service != null || released) return
        var rec: Recognizer? = null
        try {
            rec = Recognizer(m, 16000f, GRAMMAR)
            val s = SpeechService(rec, 16000f)
            triggered = false
            s.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) = check(hypothesis)
                override fun onResult(hypothesis: String?) = check(hypothesis)
                override fun onFinalResult(hypothesis: String?) {}
                override fun onError(exception: Exception?) {
                    main.postDelayed({ if (wanted) { halt(); start() } }, 2000)
                }
                override fun onTimeout() {}
            })
            recognizer = rec
            service = s
            onStatus(null)
        } catch (e: Exception) {
            try { rec?.close() } catch (_: Exception) {}
            onStatus("Palavra-chave indisponível: ${e.message}")
        }
    }

    private fun check(h: String?) {
        if (triggered || !wanted || h == null) return
        val t = h.lowercase()
        if (HITS.any { t.contains(it) }) {
            triggered = true
            onWake()
        }
    }

    private fun prepare() {
        if (preparing) return
        preparing = true
        Thread {
            try {
                val dir = ensureModel()
                val m = Model(dir.absolutePath)
                main.post {
                    preparing = false
                    if (released) { try { m.close() } catch (_: Exception) {}; return@post }
                    model = m
                    if (wanted) listen(m)
                }
            } catch (e: Exception) {
                main.post {
                    preparing = false
                    onStatus("Não consegui preparar o modelo de voz da palavra JARVIS (${e.message}). Verifique a internet; vou tentar de novo.")
                }
            }
        }.start()
    }

    /** Baixa e descompacta o modelo uma única vez. Roda fora da thread principal. */
    private fun ensureModel(): File {
        val root = File(app.filesDir, "vosk")
        val dir = File(root, MODEL_NAME)
        val ok = File(dir, ".ok")
        if (ok.exists()) return dir

        root.deleteRecursively(); root.mkdirs()
        main.post { onStatus("Baixando o modelo de voz da palavra JARVIS (só na primeira vez, ~30 MB)...") }

        val c = URL(MODEL_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 60000
        c.instanceFollowRedirects = true
        if (c.responseCode !in 200..299) throw IllegalStateException("download falhou, código ${c.responseCode}")
        val total = c.contentLengthLong
        var got = 0L
        var lastPct = -1
        val counting = object : FilterInputStream(c.inputStream) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, len)
                if (n > 0 && total > 0) {
                    got += n
                    val p = (got * 100 / total).toInt() / 10 * 10
                    if (p != lastPct) { lastPct = p; main.post { onStatus("Baixando o modelo de voz: $p%") } }
                }
                return n
            }
        }
        val rootPath = root.canonicalPath + File.separator
        ZipInputStream(counting.buffered()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val out = File(root, e.name)
                if (!out.canonicalPath.startsWith(rootPath)) throw SecurityException("arquivo zip inválido")
                if (e.isDirectory) out.mkdirs()
                else { out.parentFile?.mkdirs(); out.outputStream().use { zin.copyTo(it) } }
                e = zin.nextEntry
            }
        }
        c.disconnect()
        if (!File(dir, "conf").exists()) throw IllegalStateException("modelo incompleto")
        ok.writeText("ok")
        return dir
    }
}
