package com.jarvis.assistant

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Base64
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.jarvis.assistant.core.Brain
import com.jarvis.assistant.core.JarvisBus
import com.jarvis.assistant.core.Prefs
import com.jarvis.assistant.voice.Speaker
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Visão: com a câmera aberta, uma foto é tirada SOMENTE quando você toca em "Analisar".
 * A imagem não é salva no aparelho; é enviada uma vez à IA (Groq) junto com a pergunta.
 */
@Composable
fun VisionSection(camOk: Boolean, onRequestCamera: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val prefs = remember { Prefs(ctx) }
    val speaker = remember { Speaker(ctx) {} }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    val scope = rememberCoroutineScope()
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    }

    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var model by remember { mutableStateOf(prefs.visionModel) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    Section("Visão (câmera)") {
        Text(
            "A câmera só funciona com o app aberto (limite do Android) e a foto só é tirada quando você toca em Analisar. " +
                "Ela não é salva: vai uma vez para a IA e é descartada.",
            color = Color(0xFF8FB8C9), fontSize = 12.sp
        )
        if (!camOk) {
            Button(onClick = onRequestCamera) { Text("Permitir câmera") }
        } else {
            OutlinedButton(onClick = { open = !open; if (!open) provider?.unbindAll() }) {
                Text(if (open) "Fechar câmera" else "Abrir câmera")
            }
            if (open) {
                AndroidView(
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    factory = { c ->
                        val pv = PreviewView(c)
                        val f = ProcessCameraProvider.getInstance(c)
                        f.addListener({
                            val p = f.get()
                            provider = p
                            val prev = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                            p.unbindAll()
                            p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, prev, imageCapture)
                        }, ContextCompat.getMainExecutor(c))
                        pv
                    }
                )
                DisposableEffect(Unit) { onDispose { provider?.unbindAll() } }

                OutlinedTextField(
                    value = question, onValueChange = { question = it },
                    label = { Text("Pergunta (opcional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(enabled = !busy, onClick = {
                    busy = true; answer = null
                    val q = question.ifBlank { "Descreva o que você vê e me ajude com a situação." }
                    imageCapture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            val b64 = try { toJpegBase64(image) } finally { image.close() }
                            scope.launch {
                                prefs.visionModel = model
                                val reply = try {
                                    Brain.askVision(prefs.groqKey, model.ifBlank { prefs.visionModel }, q, b64)
                                } catch (e: Exception) {
                                    e.message ?: "Não consegui analisar a imagem, senhor."
                                }
                                JarvisBus.add(true, "[foto] $q")
                                JarvisBus.add(false, reply)
                                answer = reply
                                busy = false
                                speaker.say(reply) {}
                            }
                        }
                        override fun onError(exception: ImageCaptureException) {
                            answer = "Não consegui capturar a imagem, senhor."
                            busy = false
                        }
                    })
                }) { Text(if (busy) "Analisando…" else "Analisar o que a câmera vê") }
                answer?.let { Text(it, fontSize = 14.sp) }
            }
            OutlinedTextField(
                value = model, onValueChange = { model = it; prefs.visionModel = it },
                label = { Text("Modelo de visão (Groq)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun toJpegBase64(image: ImageProxy): String {
    var bmp = image.toBitmap()
    val rot = image.imageInfo.rotationDegrees
    if (rot != 0) {
        val m = Matrix().apply { postRotate(rot.toFloat()) }
        bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }
    val s = min(1f, 1024f / max(bmp.width, bmp.height))
    if (s < 1f) bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}
