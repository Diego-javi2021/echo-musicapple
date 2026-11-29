package app.echomusic.tv.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.echomusic.tv.data.LocalMusic
import app.echomusic.tv.data.SettingsStore
import app.echomusic.tv.player.EqualizerManager
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    FocusCard(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), focusedScale = 1.02f, background = EchoColors.Surface, focusedBackground = EchoColors.SurfaceHi) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(value, color = EchoColors.Muted, fontSize = 14.sp)
        }
    }
}

// ------------------------------------------------------------------ Configuración

@Composable
fun SettingsScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val s by app.settings.flow.collectAsState(initial = null)
    val st = s ?: return
    var renaming by remember { mutableStateOf(false) }
    var scanMsg by remember { mutableStateOf("") }

    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun scan() {
        scanMsg = "Escaneando…"
        scope.launch { scanMsg = "${LocalMusic.scan(ctx, app.repo)} canciones locales añadidas" }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) scan() else scanMsg = "Permiso de audio denegado"
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTitle("Configuración") }
        item { SettingRow("Nombre de este dispositivo", st.deviceName) { renaming = true } }
        item { SettingRow("Ecualizador", (if (st.eqOn) "Activado · " else "Desactivado · ") + st.eqPreset) { nav.push(Route.Eq) } }
        item {
            SettingRow("Visualizador de audio (modo ambiente)", if (st.visualizer) "Activado" else "Desactivado") {
                scope.launch { app.settings.set(SettingsStore.K.visualizer, !st.visualizer) }
            }
        }
        item {
            SettingRow("Escanear música local", scanMsg.ifEmpty { "Almacenamiento y USB" }) {
                launcher.launch(perm)
            }
        }
        item {
            SettingRow("Echo Connect", if (st.pairedId.isNotEmpty()) "Emparejado con ${st.pairedName}" else "Sin emparejar") { nav.goSection(Dest.Connect) }
        }
        item {
            Column(Modifier.fillMaxWidth().background(EchoColors.Surface, RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Actualizaciones", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Instala el nuevo APK de Echo Music TV encima del actual (mismo applicationId y firma): tus playlists, favoritos y ajustes se conservan.", color = EchoColors.Muted, fontSize = 13.sp)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().background(EchoColors.Surface, RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Acerca de", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Echo Music TV 1.0.0 · compañero de Echo Music Desktop (EchoMusicApp/Desktop). Licencia GPL-3.0.", color = EchoColors.Muted, fontSize = 13.sp)
                Text("Streams: NewPipeExtractor · Letras: LRCLIB · Reproducción: AndroidX Media3.", color = EchoColors.Muted, fontSize = 13.sp)
            }
        }
    }
    if (renaming) PromptDialog("Nombre del dispositivo", st.deviceName) { n ->
        renaming = false
        if (!n.isNullOrBlank()) scope.launch { app.settings.set(SettingsStore.K.deviceName, n.trim()) }
    }
}

// ------------------------------------------------------------------ Echo Connect

@Composable
fun ConnectScreen() {
    val app = rememberApp()
    val c = app.connect
    val player = app.player
    val s by app.settings.flow.collectAsState(initial = null)
    val peers by c.peers.collectAsState()
    val status by c.status.collectAsState()
    val log by c.log.collectAsState()
    val ip by c.ip.collectAsState()
    val port by c.port.collectAsState()
    val syncing by c.syncing.collectAsState()
    val output by c.outputPeer.collectAsState()
    val ui by player.ui.collectAsState()
    var manual by remember { mutableStateOf(false) }
    var manualMsg by remember { mutableStateOf("") }
    val st = s ?: return
    val paired = c.pairedPeer()

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTitle("Echo Connect", status) }
        item {
            Column(Modifier.fillMaxWidth().background(EchoColors.Surface, RoundedCornerShape(12.dp)).padding(16.dp)) {
                Text("Este dispositivo", color = EchoColors.Muted, fontSize = 12.sp)
                Text(st.deviceName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${ip ?: "sin IP"} : $port", color = EchoColors.Muted, fontSize = 13.sp)
            }
        }
        if (paired != null) {
            item {
                Column(Modifier.fillMaxWidth().background(EchoColors.Surface, RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Emparejado con", color = EchoColors.Muted, fontSize = 12.sp)
                    Text(paired.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (st.lastSyncAt > 0) "Última sincronización: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(st.lastSyncAt)) else "Aún sin sincronizar",
                        color = EchoColors.Muted, fontSize = 13.sp,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp)) {
                        item { PillButton(if (syncing) "Sincronizando…" else "Sincronizar ahora", primary = true, onClick = { c.syncNow() }) }
                        if (output == null) item {
                            PillButton("Reproducir en ${paired.name}", onClick = {
                                val u = ui
                                if (u.queue.isNotEmpty()) c.handoffTo(paired, u.queue, u.index, u.positionMs)
                                else c.outputPeer.value = paired
                            })
                        } else {
                            item { PillButton("Traer a la TV", onClick = { c.pullHere() }) }
                            item { PillButton("Salir del control remoto", onClick = { c.outputPeer.value = null }) }
                        }
                        item { PillButton("Desemparejar", onClick = { c.unpair() }) }
                    }
                    if (output != null) Text("Controlando la reproducción de ${output!!.name}. Los botones del reproductor actúan sobre ese equipo.", color = EchoColors.Muted, fontSize = 12.sp)
                }
            }
        }
        item { Text("Dispositivos en la red", color = EchoColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
        val others = peers.filter { it.id != st.pairedId }
        if (others.isEmpty()) item { Text("Abre Echo Music Desktop en la misma red Wi-Fi/Ethernet. Si no aparece, usa «Conectar por IP».", color = EchoColors.Muted, fontSize = 14.sp) }
        items(others) { p ->
            FocusCard({ c.startPairing(p) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), focusedScale = 1.02f, background = EchoColors.Surface, focusedBackground = EchoColors.SurfaceHi) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("${p.platform} · ${p.host}:${p.port}", color = EchoColors.Muted, fontSize = 12.sp)
                    }
                    Text("Emparejar", color = EchoColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton("Conectar por IP…", onClick = { manual = true })
                if (manualMsg.isNotEmpty()) Text(manualMsg, color = EchoColors.Muted, fontSize = 13.sp)
            }
        }
        if (log.isNotEmpty()) {
            item { Text("Actividad", color = EchoColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
            items(log) { Text(it, color = EchoColors.Muted, fontSize = 12.sp) }
        }
    }
    if (manual) PromptDialog("IP del equipo con Echo Music Desktop", confirm = "Buscar") { ip0 ->
        manual = false
        if (!ip0.isNullOrBlank()) { manualMsg = "Buscando…"; c.addManual(ip0) { manualMsg = it } }
    }
}

// ------------------------------------------------------------------ Ecualizador

@Composable
fun EqScreen() {
    val app = rememberApp()
    val scope = rememberCoroutineScope()
    val s by app.settings.flow.collectAsState(initial = null)
    val st = s ?: return
    val bands = st.eqBands

    fun save(on: Boolean = st.eqOn, b: List<Float> = bands, preset: String = st.eqPreset) {
        scope.launch {
            app.settings.set(SettingsStore.K.eqOn, on)
            app.settings.setBands(b)
            app.settings.set(SettingsStore.K.eqPreset, preset)
        }
    }

    Column(Modifier.fillMaxSize().background(EchoColors.Bg).padding(horizontal = 40.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Ecualizador de 10 bandas", "Arriba/abajo ajusta la banda · izquierda/derecha cambia de banda")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(if (st.eqOn) "Activado" else "Desactivado", primary = st.eqOn, onClick = { save(on = !st.eqOn) })
            PillButton("Restablecer", onClick = { save(b = List(10) { 0f }, preset = "Flat") })
            val n = EqualizerManager.deviceBands
            Text(
                if (n > 0) "Tu dispositivo expone $n bandas físicas; las 10 se interpolan sobre ellas." else "El efecto de ecualizador se activa al reproducir una canción.",
                color = EchoColors.Muted, fontSize = 12.sp,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp)) {
            items(EqualizerManager.PRESETS) { (name, g) ->
                PillButton(name, primary = st.eqPreset == name, onClick = { save(on = true, b = g, preset = name) })
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            bands.forEachIndexed { i, g ->
                FocusCard(
                    onClick = {},
                    modifier = Modifier.weight(1f).fillMaxHeight().onKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown) when (e.key) {
                            Key.DirectionUp -> { save(on = true, b = bands.toMutableList().also { it[i] = (g + 1f).coerceAtMost(EqualizerManager.RANGE_DB) }, preset = "Personalizado"); true }
                            Key.DirectionDown -> { save(on = true, b = bands.toMutableList().also { it[i] = (g - 1f).coerceAtLeast(-EqualizerManager.RANGE_DB) }, preset = "Personalizado"); true }
                            else -> false
                        } else false
                    },
                    shape = RoundedCornerShape(14.dp), focusedScale = 1.04f, background = EchoColors.Surface, focusedBackground = EchoColors.SurfaceHi,
                ) {
                    Column(Modifier.fillMaxSize().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text((if (g > 0) "+" else "") + "${g.toInt()} dB", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.weight(1f).width(10.dp).padding(vertical = 8.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))) {
                            val frac = (g + EqualizerManager.RANGE_DB) / (2 * EqualizerManager.RANGE_DB)
                            // Barra desde el centro (0 dB) hacia arriba/abajo.
                            Column(Modifier.fillMaxSize()) {
                                val up = (g.coerceAtLeast(0f) / EqualizerManager.RANGE_DB)
                                val down = (-g.coerceAtMost(0f) / EqualizerManager.RANGE_DB)
                                Spacer(Modifier.weight(1f - 0.5f - up / 2f + 0.0001f))
                                Box(Modifier.weight(up / 2f + 0.0001f).fillMaxWidth().background(EchoColors.Accent))
                                Box(Modifier.weight(down / 2f + 0.0001f).fillMaxWidth().background(Color(0xFF5AA9FF)))
                                Spacer(Modifier.weight(0.5f - down / 2f + 0.0001f))
                            }
                            if (frac < 0f) Spacer(Modifier)
                        }
                        Text(EqualizerManager.LABELS[i], color = EchoColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}
