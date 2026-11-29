package app.echomusic.tv.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.media.audiofx.Visualizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.palette.graphics.Palette
import app.echomusic.tv.data.Lyrics
import app.echomusic.tv.data.LyricsRepo
import app.echomusic.tv.data.Track
import app.echomusic.tv.player.AudioBus
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max

// ------------------------------------------------------------------ utilidades

/** Colores dominantes de la portada (fondo oscuro, acento). */
@Composable
fun rememberArtColors(url: String?): Pair<Color, Color> {
    val ctx = LocalContext.current
    val default = Color(0xFF14141C) to EchoColors.Accent
    val state by produceState(default, url) {
        if (url.isNullOrEmpty()) { value = default; return@produceState }
        value = withContext(Dispatchers.IO) {
            try {
                val res = ctx.imageLoader.execute(ImageRequest.Builder(ctx).data(url).allowHardware(false).size(160).build())
                val bmp = ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                if (bmp != null) {
                    val p = Palette.from(bmp).generate()
                    val dark = p.getDarkMutedColor(p.getDarkVibrantColor(0xFF14141C.toInt()))
                    val acc = p.getVibrantColor(p.getLightVibrantColor(p.getMutedColor(0xFFFF4F7B.toInt())))
                    Color(dark) to Color(acc)
                } else default
            } catch (e: Exception) {
                default
            }
        }
    }
    return state
}

private fun requireRecordPermission(ctx: android.content.Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Espectro real (FFT) de la salida de audio mediante android.media.audiofx.Visualizer. */
@Composable
fun rememberSpectrum(enabled: Boolean, bars: Int = 48): FloatArray? {
    val ctx = LocalContext.current
    val session by AudioBus.sessionId.collectAsState()
    var data by remember { mutableStateOf<FloatArray?>(null) }
    DisposableEffect(enabled, session) {
        var vis: Visualizer? = null
        if (enabled && session > 0 && requireRecordPermission(ctx)) {
            try {
                val v = Visualizer(session)
                v.captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                val smooth = FloatArray(bars)
                v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                    override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft == null) return
                        val n = fft.size / 2
                        val out = FloatArray(bars)
                        for (b in 0 until bars) {
                            // Bandas en escala logarítmica entre el bin 1 y n-1.
                            val lo = Math.pow((n - 1).toDouble(), b / bars.toDouble()).toInt().coerceIn(1, n - 1)
                            val hi = max(lo + 1, Math.pow((n - 1).toDouble(), (b + 1) / bars.toDouble()).toInt()).coerceAtMost(n)
                            var m = 0f
                            for (k in lo until hi) {
                                val re = fft[2 * k].toFloat(); val im = fft[2 * k + 1].toFloat()
                                m = max(m, hypot(re, im))
                            }
                            val db = 20f * log10(m + 1f)            // 0..~48 dB
                            val target = (db / 42f).coerceIn(0f, 1f)
                            smooth[b] = if (target > smooth[b]) target else smooth[b] * 0.85f + target * 0.15f
                            out[b] = smooth[b]
                        }
                        data = out
                    }
                }, Visualizer.getMaxCaptureRate() / 2, false, true)
                v.enabled = true
                vis = v
            } catch (e: Exception) {
                vis = null
            }
        }
        onDispose {
            try { vis?.enabled = false; vis?.release() } catch (_: Exception) {}
        }
    }
    return data
}

@Composable
private fun SpectrumBars(data: FloatArray?, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val n = data?.size ?: 48
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val v = data?.getOrNull(i) ?: 0.02f
            val h = (size.height * v).coerceAtLeast(3.dp.toPx())
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.25f)), startY = size.height - h, endY = size.height),
                topLeft = Offset(i * (w + gap), size.height - h), size = Size(w, h), cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}

// ------------------------------------------------------------------ Mini reproductor

@Composable
fun MiniPlayer() {
    val app = rememberApp()
    val nav = LocalNav.current
    val ui by app.player.ui.collectAsState()
    val t = ui.track ?: return
    FocusCard(
        onClick = { nav.push(Route.NowPlaying) },
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, bottom = 8.dp).height(62.dp),
        shape = RoundedCornerShape(16.dp), focusedScale = 1.01f,
        background = EchoColors.Surface, focusedBackground = EchoColors.SurfaceHi,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(t.art(200), Modifier.size(44.dp), RoundedCornerShape(8.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        t.artist + (ui.output?.let { " · en ${it.name}" } ?: ""),
                        color = EchoColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(fmtTime(ui.positionMs) + " / " + fmtTime(ui.durationMs), color = EchoColors.Muted, fontSize = 12.sp)
                Spacer(Modifier.width(10.dp))
                Icon(if (ui.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.1f))) {
                val p = if (ui.durationMs > 0) (ui.positionMs.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(EchoColors.Accent))
            }
        }
    }
}

// ------------------------------------------------------------------ Barra de progreso con mando

@Composable
fun SeekBar(posMs: Long, durMs: Long, onSeek: (Long) -> Unit, accent: Color, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val frac = if (durMs > 0) (posMs.toFloat() / durMs).coerceIn(0f, 1f) else 0f
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().height(22.dp)
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown) when (e.key) {
                        Key.DirectionLeft -> { onSeek((posMs - 10_000).coerceAtLeast(0)); true }
                        Key.DirectionRight -> { onSeek((posMs + 10_000).coerceAtMost(max(durMs, 0))); true }
                        else -> false
                    } else false
                }
                .onFocusChanged { focused = it.isFocused }
                .focusable(),
            contentAlignment = Alignment.CenterStart,
        ) {
            val h = if (focused) 10.dp else 5.dp
            Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(if (focused) Color.White else accent))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(fmtTime(posMs), color = EchoColors.Muted, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(if (focused) "◀ ▶ ±10 s" else fmtTime(durMs), color = EchoColors.Muted, fontSize = 12.sp)
        }
    }
}

// ------------------------------------------------------------------ Reproduciendo

@Composable
fun NowPlayingScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val p = app.player
    val scope = rememberCoroutineScope()
    val ui by p.ui.collectAsState()
    val t = ui.track
    val (bg, accent) = rememberArtColors(t?.art(200))
    val fav by (t?.id?.let { app.repo.isFavorite(it) } ?: kotlinx.coroutines.flow.flowOf(false)).collectAsState(false)
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { playFocus.requestFocus() } }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bg, Color.Black)))) {
        if (t == null) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("No hay nada reproduciéndose", color = Color.White, fontSize = 22.sp)
                Spacer(Modifier.height(12.dp))
                PillButton("Volver", primary = true, onClick = { nav.pop() }, modifier = Modifier.focusRequester(playFocus))
            }
            return@Box
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Crossfade(t.art(800), label = "cover") { url ->
                Art(url, Modifier.size(300.dp), RoundedCornerShape(16.dp))
            }
            Spacer(Modifier.width(36.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t.title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = accent, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.album.isNotEmpty()) Text(t.album, color = EchoColors.Muted, fontSize = 15.sp, maxLines = 1)
                ui.output?.let { Text("Reproduciendo en ${it.name}", color = EchoColors.Muted, fontSize = 13.sp) }
                if (ui.buffering) Text("Cargando…", color = EchoColors.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                SeekBar(ui.positionMs, ui.durationMs, { p.seekTo(it) }, accent)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Icons.Filled.Shuffle, "Aleatorio", { p.toggleShuffle() }, active = ui.shuffle)
                    IconBtn(Icons.Filled.SkipPrevious, "Anterior", { p.previous() })
                    IconBtn(if (ui.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (ui.playing) "Pausa" else "Reproducir", { p.togglePlay() }, size = 64.dp, filled = true, modifier = Modifier.focusRequester(playFocus))
                    IconBtn(Icons.Filled.SkipNext, "Siguiente", { p.next() })
                    IconBtn(if (ui.repeat == "one") Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repetir", { p.cycleRepeat() }, active = ui.repeat != "off")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorito", { scope.launch { app.repo.toggleFavorite(t) } }, active = fav)
                    IconBtn(Icons.Filled.Mic, "Letras", { nav.push(Route.Lyrics) })
                    IconBtn(Icons.Filled.GraphicEq, "Modo ambiente", { nav.push(Route.Ambient) })
                    IconBtn(Icons.Filled.QueueMusic, "Cola", { nav.push(Route.Queue) })
                    IconBtn(Icons.Filled.Cast, "Dispositivos Echo Connect", { nav.goSection(Dest.Connect) })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    IconBtn(Icons.Filled.VolumeDown, "Bajar volumen", { p.setVolume(ui.volume - 0.1f) }, size = 40.dp)
                    Box(Modifier.width(220.dp).height(6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth(ui.volume.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                    }
                    IconBtn(Icons.Filled.VolumeUp, "Subir volumen", { p.setVolume(ui.volume + 0.1f) }, size = 40.dp)
                    Text("${(ui.volume * 100).toInt()}%", color = EchoColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Cola

@Composable
fun QueueScreen() {
    val app = rememberApp()
    val p = app.player
    val ui by p.ui.collectAsState()
    val state = rememberLazyListState()
    LaunchedEffect(ui.index) { runCatching { state.scrollToItem(max(0, ui.index - 1)) } }
    Column(Modifier.fillMaxSize().background(EchoColors.Bg).padding(horizontal = 44.dp, vertical = 24.dp)) {
        ScreenTitle("Cola de reproducción", "${ui.queue.size} canciones · OK para saltar · mantén OK para más acciones")
        LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(ui.queue) { i, t ->
                val menu = LocalTrackMenu.current
                val cur = i == ui.index
                FocusCard(
                    onClick = { p.playIndex(i) }, onLongClick = { menu(t) }, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp), focusedScale = 1.02f,
                    background = if (cur) EchoColors.Accent.copy(alpha = 0.16f) else Color.Transparent, focusedBackground = EchoColors.SurfaceHi,
                ) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = EchoColors.Muted, fontSize = 13.sp, modifier = Modifier.width(30.dp))
                        Art(t.art(200), Modifier.size(40.dp), RoundedCornerShape(6.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, color = if (cur) EchoColors.Accent else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, color = EchoColors.Muted, fontSize = 12.sp, maxLines = 1)
                        }
                        if (cur) Icon(Icons.Filled.GraphicEq, null, tint = EchoColors.Accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Letras

@Composable
fun LyricsScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val ui by app.player.ui.collectAsState()
    val t = ui.track
    var withCover by remember { mutableStateOf(true) }
    val (bg, accent) = rememberArtColors(t?.art(200))
    val lyrics by produceState<Lyrics?>(null, t?.id) { value = null; if (t != null) value = LyricsRepo.load(t) }
    var loaded by remember(t?.id) { mutableStateOf(false) }
    LaunchedEffect(lyrics) { if (lyrics != null) loaded = true }
    LaunchedEffect(t?.id) { delay(8000); loaded = true }

    val synced = lyrics?.synced.orEmpty()
    val idx by remember(synced) { derivedStateOf { LyricsRepo.indexAt(synced, ui.positionMs) } }
    val listState = rememberLazyListState()
    LaunchedEffect(idx) { if (idx >= 0 && synced.isNotEmpty()) runCatching { listState.animateScrollToItem(idx, scrollOffset = -140) } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { focus.requestFocus() } }

    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bg, Color.Black)))
            .focusRequester(focus)
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) when (e.key) {
                    Key.DirectionCenter, Key.Enter -> { withCover = !withCover; true }
                    Key.DirectionLeft -> { app.player.seekRelative(-10_000); true }
                    Key.DirectionRight -> { app.player.seekRelative(10_000); true }
                    Key.MediaPlayPause -> { app.player.togglePlay(); true }
                    else -> false
                } else false
            }
            .focusable(),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            if (withCover && t != null) {
                Column(Modifier.width(260.dp)) {
                    Art(t.art(800), Modifier.size(260.dp), RoundedCornerShape(16.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(t.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text(t.artist, color = accent, fontSize = 15.sp, maxLines = 1)
                    Spacer(Modifier.height(10.dp))
                    SeekBarStatic(ui.positionMs, ui.durationMs, accent)
                }
                Spacer(Modifier.width(44.dp))
            }
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                when {
                    t == null -> Text("No hay nada reproduciéndose", color = Color.White, fontSize = 22.sp)
                    synced.isNotEmpty() -> LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 200.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(synced) { i, line ->
                            val active = i == idx
                            val a by animateFloatAsState(if (active) 1f else if (i < idx) 0.28f else 0.45f, tween(300), label = "lineAlpha")
                            val s by animateFloatAsState(if (active) 1f else 0.9f, tween(300), label = "lineScale")
                            Text(
                                line.text.ifEmpty { "♪" },
                                color = if (active) Color.White else Color.White.copy(alpha = a),
                                fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp,
                                modifier = Modifier.fillMaxWidth().scale(s).alpha(a.coerceAtLeast(if (active) 1f else a)),
                            )
                        }
                    }
                    lyrics?.plain != null -> LazyColumn(contentPadding = PaddingValues(vertical = 40.dp)) {
                        item { Text(lyrics!!.plain!!, color = Color.White, fontSize = 22.sp, lineHeight = 32.sp) }
                    }
                    !loaded -> Text("Buscando letras…", color = EchoColors.Muted, fontSize = 20.sp)
                    else -> Text("No se encontraron letras para esta canción.", color = EchoColors.Muted, fontSize = 20.sp, textAlign = TextAlign.Center)
                }
            }
        }
        Text(
            "OK: portada/letras · ◀ ▶ ±10 s · Atrás: volver" + (lyrics?.let { " · ${it.source}" } ?: ""),
            color = EchoColors.Muted.copy(alpha = 0.7f), fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
        )
    }
}

@Composable
private fun SeekBarStatic(pos: Long, dur: Long, accent: Color) {
    val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Column {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(accent))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(fmtTime(pos), color = EchoColors.Muted, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text(fmtTime(dur), color = EchoColors.Muted, fontSize = 11.sp)
        }
    }
}

// ------------------------------------------------------------------ Modo ambiente

@Composable
fun AmbientScreen() {
    val app = rememberApp()
    val ctx = LocalContext.current
    val ui by app.player.ui.collectAsState()
    val settings by app.settings.flow.collectAsState(initial = null)
    val t = ui.track
    val (bg, accent) = rememberArtColors(t?.art(200))
    val wantVis = settings?.visualizer ?: true
    var granted by remember { mutableStateOf(requireRecordPermission(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(wantVis) { if (wantVis && !granted) launcher.launch(Manifest.permission.RECORD_AUDIO) }
    val spectrum = rememberSpectrum(wantVis && granted && ui.output == null)

    val lyrics by produceState<Lyrics?>(null, t?.id) { value = null; if (t != null) value = LyricsRepo.load(t) }
    val synced = lyrics?.synced.orEmpty()
    val idx by remember(synced) { derivedStateOf { LyricsRepo.indexAt(synced, ui.positionMs) } }

    // Ken Burns lento: movimiento continuo que además evita marcas en pantallas OLED.
    val inf = rememberInfiniteTransition(label = "ambient")
    val zoom by inf.animateFloat(1.0f, 1.12f, infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Reverse), label = "zoom")
    val energy = spectrum?.take(12)?.average()?.toFloat() ?: 0f
    val pulse by animateFloatAsState(1f + energy * 0.06f, tween(90), label = "pulse")
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { focus.requestFocus() } }

    Box(
        Modifier.fillMaxSize().background(bg)
            .focusRequester(focus)
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause -> { app.player.togglePlay(); true }
                    Key.DirectionRight -> { app.player.next(); true }
                    Key.DirectionLeft -> { app.player.previous(); true }
                    else -> false
                } else false
            }
            .focusable(),
    ) {
        Crossfade(t?.art(1000), animationSpec = tween(1400), label = "bgArt") { url ->
            Box(Modifier.fillMaxSize()) {
                if (!url.isNullOrEmpty()) {
                    AsyncImage(
                        model = url, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().scale(zoom * 1.2f).alpha(0.38f)
                            .let { if (android.os.Build.VERSION.SDK_INT >= 31) it.androidBlur(28f) else it },
                    )
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))

        if (t == null) {
            Text("No hay nada reproduciéndose", color = Color.White, fontSize = 22.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            Row(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                Crossfade(t.art(1000), animationSpec = tween(1200), label = "cover") { url ->
                    Art(url, Modifier.size(320.dp).scale(pulse), RoundedCornerShape(18.dp))
                }
                Spacer(Modifier.width(44.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t.title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = accent, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Spacer(Modifier.height(10.dp))
                    val line = synced.getOrNull(idx)?.text.orEmpty()
                    Crossfade(line, animationSpec = tween(350), label = "line") { l ->
                        Text(l, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium, lineHeight = 32.sp, maxLines = 3, modifier = Modifier.height(100.dp))
                    }
                    SeekBarStatic(ui.positionMs, ui.durationMs, accent)
                }
            }
            if (wantVis && granted && ui.output == null) {
                SpectrumBars(spectrum, accent, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(90.dp).padding(horizontal = 56.dp, vertical = 8.dp))
            }
            val note = when {
                !wantVis -> null
                ui.output != null -> "El visualizador solo está disponible al reproducir en esta TV"
                !granted -> "Concede el permiso de micrófono para activar el visualizador de audio"
                else -> null
            }
            if (note != null) Text(note, color = EchoColors.Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
        }
    }
}

private fun Modifier.androidBlur(radius: Float): Modifier = this.blur(radius.dp)
