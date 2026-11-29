package app.echomusic.tv.ui

import android.Manifest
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.echomusic.tv.data.Lyrics
import app.echomusic.tv.data.LyricsRepo
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pantalla "Reproduciendo" con modo ambiente al estilo Apple Music: fondo animado con los colores de la
 * portada, portada grande a la izquierda con los controles y la letra sincronizada a la derecha.
 */
@Composable
fun AppleNowPlayingScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val p = app.player
    val scope = rememberCoroutineScope()
    val ui by p.ui.collectAsState()
    val t = ui.track
    val (bg, accent) = rememberArtColors(t?.art(200))
    val fav by (t?.id?.let { app.repo.isFavorite(it) } ?: kotlinx.coroutines.flow.flowOf(false)).collectAsState(false)
    val settings by app.settings.flow.collectAsState(initial = null)
    val wantVis = settings?.visualizer ?: true
    var granted by remember { mutableStateOf(androidx.core.content.ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(wantVis) { if (wantVis && !granted) launcher.launch(Manifest.permission.RECORD_AUDIO) }
    val spectrum = rememberSpectrum(wantVis && granted && ui.output == null)

    val lyrics by produceState<Lyrics?>(null, t?.id) { value = null; if (t != null) value = LyricsRepo.load(t) }
    var loaded by remember(t?.id) { mutableStateOf(false) }
    LaunchedEffect(lyrics) { if (lyrics != null) loaded = true }
    LaunchedEffect(t?.id) { delay(8000); loaded = true }
    val synced = lyrics?.synced.orEmpty()
    val plain = lyrics?.plain
    val idx by remember(synced) { derivedStateOf { LyricsRepo.indexAt(synced, ui.positionMs) } }
    val showLyrics = synced.isNotEmpty() || !plain.isNullOrBlank()

    val listState = rememberLazyListState()
    LaunchedEffect(idx) { if (idx >= 0 && synced.isNotEmpty()) runCatching { listState.animateScrollToItem(idx, scrollOffset = -190) } }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { playFocus.requestFocus() } }

    val inf = rememberInfiniteTransition(label = "amb")
    val rot1 by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(90000, easing = LinearEasing), RepeatMode.Restart), label = "r1")
    val rot2 by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(120000, easing = LinearEasing), RepeatMode.Restart), label = "r2")
    val energy = spectrum?.take(10)?.average()?.toFloat() ?: 0f
    val pulse by animateFloatAsState(1f + energy * 0.04f, tween(100), label = "pulse")

    Box(Modifier.fillMaxSize().background(bg)) {
        // Fondo animado: la portada desenfocada y girando lentamente, como el modo ambiente de Apple Music.
        Crossfade(t?.art(600), animationSpec = tween(1400), label = "bgArt") { url ->
            Box(Modifier.fillMaxSize()) {
                if (!url.isNullOrEmpty()) {
                    val blurMod: Modifier.() -> Modifier = { if (android.os.Build.VERSION.SDK_INT >= 31) this.blur(70.dp) else this }
                    AsyncImage(url, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().scale(2.4f).rotate(rot1).alpha(0.85f).blurMod())
                    AsyncImage(url, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().scale(1.9f).rotate(rot2).alpha(0.55f).blurMod())
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)))

        if (t == null) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("No hay nada reproduciéndose", color = Color.White, fontSize = 22.sp)
                Spacer(Modifier.height(12.dp))
                PillButton("Volver", primary = true, onClick = { nav.pop() }, modifier = Modifier.focusRequester(playFocus))
            }
            return@Box
        }

        Row(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(if (showLyrics) 0.9f else 1f).fillMaxHeight(),
                horizontalAlignment = if (showLyrics) Alignment.Start else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Crossfade(t.art(1000), animationSpec = tween(900), label = "cover") { url ->
                    Art(url, Modifier.size(if (showLyrics) 290.dp else 320.dp).scale(pulse).shadow(32.dp, RoundedCornerShape(10.dp)), RoundedCornerShape(10.dp))
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(if (showLyrics) 0.92f else 0.5f), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconBtn(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorito", { scope.launch { app.repo.toggleFavorite(t) } }, size = 44.dp, active = fav)
                }
                Spacer(Modifier.height(6.dp))
                SeekBar(ui.positionMs, ui.durationMs, { p.seekTo(it) }, Color.White, Modifier.fillMaxWidth(if (showLyrics) 0.92f else 0.5f))
                Row(Modifier.fillMaxWidth(if (showLyrics) 0.92f else 0.5f), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Icons.Filled.Shuffle, "Aleatorio", { p.toggleShuffle() }, size = 46.dp, active = ui.shuffle)
                    IconBtn(Icons.Filled.SkipPrevious, "Anterior", { p.previous() }, size = 52.dp)
                    IconBtn(if (ui.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (ui.playing) "Pausa" else "Reproducir", { p.togglePlay() }, size = 68.dp, modifier = Modifier.focusRequester(playFocus))
                    IconBtn(Icons.Filled.SkipNext, "Siguiente", { p.next() }, size = 52.dp)
                    IconBtn(if (ui.repeat == "one") Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repetir", { p.cycleRepeat() }, size = 46.dp, active = ui.repeat != "off")
                }
                Row(Modifier.fillMaxWidth(if (showLyrics) 0.92f else 0.5f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Icons.Filled.QueueMusic, "Cola", { nav.push(Route.Queue) }, size = 44.dp)
                    IconBtn(Icons.Filled.Equalizer, "Ecualizador", { nav.push(Route.Eq) }, size = 44.dp)
                    IconBtn(Icons.Filled.Cast, "Echo Connect", { nav.goSection(Dest.Connect) }, size = 44.dp)
                }
            }
            if (showLyrics) {
                Spacer(Modifier.width(40.dp))
                Box(Modifier.weight(1.1f).fillMaxHeight()) {
                    if (synced.isNotEmpty()) {
                        LazyColumn(state = listState, contentPadding = PaddingValues(top = 190.dp, bottom = 300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(synced) { i, line ->
                                val d = kotlin.math.abs(i - idx)
                                val active = d == 0
                                val a by animateFloatAsState(if (active) 1f else if (d == 1) 0.55f else 0.38f, tween(350), label = "la")
                                val s by animateFloatAsState(if (active) 1f else 0.94f, tween(350), label = "ls")
                                val b by animateFloatAsState(if (active) 0f else minOf(d, 4) * 1.4f, tween(350), label = "lb")
                                Text(
                                    line.text.ifEmpty { "♪" },
                                    color = Color.White.copy(alpha = a),
                                    fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp,
                                    modifier = Modifier.fillMaxWidth().scale(s)
                                        .let { m -> if (android.os.Build.VERSION.SDK_INT >= 31 && b > 0.05f) m.blur(b.dp) else m },
                                )
                            }
                        }
                    } else {
                        LazyColumn(contentPadding = PaddingValues(vertical = 40.dp)) {
                            item { Text(plain.orEmpty(), color = Color.White.copy(alpha = 0.9f), fontSize = 22.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(120.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))))
                }
            }
        }
        if (spectrum != null) {
            val n = spectrum.size
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp).padding(horizontal = 56.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                for (i in 0 until n) Box(Modifier.weight(1f).fillMaxHeight(spectrum[i].coerceIn(0.03f, 1f)).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.35f)))
            }
        }
    }
}
