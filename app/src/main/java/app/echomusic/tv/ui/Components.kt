@file:OptIn(ExperimentalFoundationApi::class)

package app.echomusic.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.echomusic.tv.data.Track
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

object EchoColors {
    val Bg = Color(0xFF0C0C0E)
    val Surface = Color(0xFF1C1C1E)
    val SurfaceHi = Color(0xFF2C2C2E)
    val Accent = Color(0xFFFA243C)
    val Text = Color(0xFFF5F5F7)
    val Muted = Color(0xFF9A9AA6)
}

/** Superficie enfocable con escala + borde blanco claramente visibles a distancia. */
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp),
    focusedScale: Float = 1.06f,
    background: Color = Color.Transparent,
    focusedBackground: Color = background,
    focusRequester: FocusRequester? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, tween(150), label = "focusScale")
    var m = modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
    if (focusRequester != null) m = m.focusRequester(focusRequester)
    Box(
        m
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) focusedBackground else background)
            .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) { content(focused) }
}

@Composable
fun Art(url: String?, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp)) {
    Box(modifier.clip(shape).background(EchoColors.SurfaceHi), contentAlignment = Alignment.Center) {
        if (url.isNullOrEmpty()) {
            Icon(Icons.Filled.MusicNote, null, tint = EchoColors.Muted, modifier = Modifier.size(32.dp))
        } else {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
    }
}

@Composable
fun ScreenTitle(text: String, subtitle: String? = null) {
    Column(Modifier.padding(bottom = 10.dp)) {
        Text(text, color = EchoColors.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = EchoColors.Muted, fontSize = 14.sp)
    }
}

@Composable
fun MediaCard(
    title: String,
    subtitle: String,
    image: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 150.dp,
    round: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    FocusCard(onClick, modifier.width(size), onLongClick = onLongClick, shape = RoundedCornerShape(14.dp), focusedBackground = EchoColors.SurfaceHi) {
        Column(Modifier.padding(6.dp)) {
            Art(image, Modifier.size(size - 12.dp), if (round) CircleShape else RoundedCornerShape(10.dp))
            Spacer(Modifier.height(6.dp))
            Text(title, color = EchoColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = EchoColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun TrackCard(t: Track, tracks: List<Track>, index: Int, size: Dp = 150.dp) {
    val player = rememberApp().player
    val menu = LocalTrackMenu.current
    MediaCard(
        title = t.title, subtitle = t.artist, image = t.art(400),
        onClick = { player.playTracks(tracks, index) },
        onLongClick = { menu(t) },
        size = size,
    )
}

@Composable
fun Shelf(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 14.dp)) {
        Text(title, color = EchoColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
        content()
    }
}

@Composable
fun TrackShelf(title: String, tracks: List<Track>) {
    if (tracks.isEmpty()) return
    Shelf(title) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
            items(tracks.size) { i -> TrackCard(tracks[i], tracks, i) }
        }
    }
}

@Composable
fun SongRow(t: Track, tracks: List<Track>, index: Int, modifier: Modifier = Modifier, focusRequester: FocusRequester? = null) {
    val player = rememberApp().player
    val menu = LocalTrackMenu.current
    val ui by player.ui.collectAsStateCompat()
    val current = ui.track?.id == t.id
    FocusCard(
        onClick = { player.playTracks(tracks, index) },
        onLongClick = { menu(t) },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        focusedScale = 1.02f,
        background = if (current) EchoColors.Accent.copy(alpha = 0.14f) else Color.Transparent,
        focusedBackground = EchoColors.SurfaceHi,
        focusRequester = focusRequester,
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}", color = EchoColors.Muted, fontSize = 13.sp, modifier = Modifier.width(30.dp))
            Art(t.art(200), Modifier.size(42.dp), RoundedCornerShape(6.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = if (current) EchoColors.Accent else EchoColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(t.artist, t.album).filter { it.isNotEmpty() }.joinToString(" · "), color = EchoColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (t.durationSec > 0) Text(fmtTime(t.durationSec * 1000L), color = EchoColors.Muted, fontSize = 13.sp)
        }
    }
}

/** Lista vertical de canciones; el primer elemento recibe el foco al abrir la pantalla. */
@Composable
fun SongList(tracks: List<Track>, empty: String, header: (@Composable () -> Unit)? = null) {
    val first = remember { FocusRequester() }
    LaunchedEffect(tracks.isNotEmpty()) {
        if (tracks.isNotEmpty()) { delay(120); runCatching { first.requestFocus() } }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (header != null) item { header() }
        if (tracks.isEmpty()) item { Text(empty, color = EchoColors.Muted, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp)) }
        items(tracks.size) { i -> SongRow(tracks[i], tracks, i, focusRequester = if (i == 0) first else null) }
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector? = null, primary: Boolean = false, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FocusCard(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50),
        background = if (primary) EchoColors.Accent else EchoColors.Surface,
        focusedBackground = if (primary) EchoColors.Accent else EchoColors.SurfaceHi,
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 52.dp, active: Boolean = false, filled: Boolean = false) {
    FocusCard(
        onClick = onClick, modifier = modifier.size(size), shape = CircleShape, focusedScale = 1.12f,
        background = if (filled) Color.White else Color.Transparent,
        focusedBackground = if (filled) Color.White else Color.White.copy(alpha = 0.18f),
    ) {
        Icon(
            icon, desc,
            tint = if (filled) Color.Black else if (active) EchoColors.Accent else Color.White,
            modifier = Modifier.align(Alignment.Center).size(size * 0.5f),
        )
    }
}

/** Menú de acciones modal (se abre con pulsación larga de OK sobre una pista, o desde botones). */
@Composable
fun ActionDialog(title: String, actions: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(380.dp).clip(RoundedCornerShape(18.dp)).background(EchoColors.Surface).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, color = EchoColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            LazyColumn(Modifier.height((minOf(actions.size, 6) * 48).dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(actions.size) { i ->
                    FocusCard(
                        onClick = { actions[i].second() },
                        modifier = Modifier.fillMaxWidth().let { if (i == 0) it.focusRequester(first) else it },
                        shape = RoundedCornerShape(10.dp), focusedScale = 1.02f, focusedBackground = EchoColors.SurfaceHi,
                    ) {
                        Text(actions[i].first, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun PromptDialog(title: String, initial: String = "", confirm: String = "Aceptar", onResult: (String?) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { fr.requestFocus() } }
    Dialog(onDismissRequest = { onResult(null) }) {
        Column(Modifier.width(420.dp).clip(RoundedCornerShape(18.dp)).background(EchoColors.Surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = EchoColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            BasicTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 18.sp),
                cursorBrush = SolidColor(EchoColors.Accent),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onResult(text) }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                modifier = Modifier.fillMaxWidth().focusRequester(fr).clip(RoundedCornerShape(10.dp)).background(EchoColors.SurfaceHi).padding(12.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancelar", onClick = { onResult(null) })
                PillButton(confirm, primary = true, onClick = { onResult(text) })
            }
        }
    }
}

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

@Composable
fun Gradient(top: Color, bottom: Color, modifier: Modifier = Modifier) {
    Box(modifier.background(Brush.verticalGradient(listOf(top, bottom))))
}
