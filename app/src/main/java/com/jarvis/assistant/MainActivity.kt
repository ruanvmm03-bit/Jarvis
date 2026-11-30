package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.jarvis.assistant.core.JarvisBus
import com.jarvis.assistant.core.JarvisState
import com.jarvis.assistant.core.Prefs
import com.jarvis.assistant.service.JarvisService
import com.jarvis.assistant.ui.OrbView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { JarvisApp() }
    }
}

private val Cyan = Color(0xFF00E5FF)
private val BG = Color(0xFF050B14)
private val CardBg = Color(0xFF0B1A2B)
private val Soft = Color(0xFF8FB8C9)

@Composable
fun JarvisApp() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val state by JarvisBus.state.collectAsState()
    val running by JarvisBus.running.collectAsState()
    val msgs by JarvisBus.messages.collectAsState()
    val notice by JarvisBus.notice.collectAsState()

    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val micOk = remember(tick) { ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
    val notifOk = remember(tick) { Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
    val camOk = remember(tick) { ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED }
    val overlayOk = remember(tick) { Settings.canDrawOverlays(ctx) }
    val batteryOk = remember(tick) { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
    val battery = remember(tick) { ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    var groq by remember { mutableStateOf(prefs.groqKey) }
    var pico by remember { mutableStateOf(prefs.picoKey) }
    var idleOrb by remember { mutableStateOf(prefs.idleOrb) }

    val stateLabel = when (state) {
        JarvisState.IDLE, JarvisState.INACTIVE -> if (running) "Aguardando" else "Desativado"
        JarvisState.ACTIVATING -> "Ativando"
        JarvisState.LISTENING -> "Ouvindo"
        JarvisState.PROCESSING -> "Processando"
        JarvisState.SPEAKING -> "Falando"
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, onPrimary = Color.Black, background = BG, surface = CardBg, onSurface = Color(0xFFD6F6FF))) {
        Surface(color = BG, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("J.A.R.V.I.S.", color = Cyan, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                        AndroidView(modifier = Modifier.size(200.dp), factory = { OrbView(it) }, update = { it.setState(state) })
                        Text(stateLabel.uppercase(), color = Cyan, letterSpacing = 3.sp, fontSize = 13.sp)
                    }
                }
                notice?.let { n -> item { Text(n, color = Color(0xFFFFB74D), fontSize = 13.sp) } }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(modifier = Modifier.weight(1f), onClick = {
                            if (!micOk) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            else if (running) JarvisService.stop(ctx) else JarvisService.start(ctx)
                        }) { Text(if (running) "Desativar" else "Ativar assistente") }
                        OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                            if (micOk) JarvisService.start(ctx, JarvisService.ACTION_LISTEN)
                            else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }) { Text("Falar agora") }
                    }
                }

                item {
                    Section("Em execução") {
                        Text("Serviço em segundo plano: ${if (running) "ativo" else "inativo"}", color = Soft, fontSize = 13.sp)
                        Text("Bateria do aparelho: $battery%", color = Soft, fontSize = 13.sp)
                    }
                }

                item {
                    Section("Permissões") {
                        PermRow("Microfone", "Para ouvir a palavra JARVIS e seus comandos.", micOk) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        if (Build.VERSION.SDK_INT >= 33)
                            PermRow("Notificações", "Para exibir o aviso de que o JARVIS está ativo.", notifOk) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        PermRow("Câmera", "Para o JARVIS ver e analisar situações quando você pedir (só com o app aberto).", camOk) { camLauncher.launch(Manifest.permission.CAMERA) }
                        PermRow("Sobrepor a outros apps", "Para a esfera aparecer sobre qualquer aplicativo.", overlayOk) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                        }
                        PermRow("Sem restrição de bateria", "Recomendado para o serviço não ser encerrado pelo sistema.", batteryOk) {
                            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                }

                item { VisionSection(camOk) { camLauncher.launch(Manifest.permission.CAMERA) } }

                item {
                    Section("Chaves de acesso") {
                        Text("Groq (cérebro do JARVIS, gratuita):", color = Soft, fontSize = 12.sp)
                        OutlinedTextField(groq, { groq = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        Text("Picovoice AccessKey (palavra JARVIS, gratuita para uso pessoal):", color = Soft, fontSize = 12.sp)
                        OutlinedTextField(pico, { pico = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(idleOrb, { idleOrb = it })
                            Text("  Manter esfera pequena visível em espera", fontSize = 13.sp)
                        }
                        Button(onClick = {
                            prefs.groqKey = groq; prefs.picoKey = pico; prefs.idleOrb = idleOrb
                            JarvisBus.notice.value = null
                            if (running) { JarvisService.stop(ctx); JarvisService.start(ctx) }
                        }) { Text("Salvar") }
                    }
                }

                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Histórico", color = Cyan, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { JarvisBus.clear() }) { Text("Apagar") }
                    }
                }
                items(msgs.takeLast(60)) { m ->
                    Text(
                        (if (m.fromUser) "Você: " else "JARVIS: ") + m.text,
                        color = if (m.fromUser) Soft else Color(0xFFD6F6FF),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(CardBg, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = Cyan, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun PermRow(title: String, desc: String, ok: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(desc, color = Soft, fontSize = 12.sp)
        }
        if (ok) Text("OK", color = Cyan, fontWeight = FontWeight.Bold)
        else OutlinedButton(onClick = onClick) { Text("Permitir") }
    }
}
