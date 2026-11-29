package app.echomusic.tv.ui

import android.view.KeyEvent as AKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.echomusic.tv.connect.PairUi
import app.echomusic.tv.data.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Root() {
    val app = rememberApp()
    val nav = remember { Nav() }
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var playlistFor by remember { mutableStateOf<Track?>(null) }
    var newPlaylistFor by remember { mutableStateOf<Track?>(null) }

    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }

    CompositionLocalProvider(LocalNav provides nav, LocalTrackMenu provides { menuTrack = it }) {
        Box(Modifier.fillMaxSize().background(EchoColors.Bg)) {
            when (val r = nav.top) {
                is Route.NowPlaying -> AppleNowPlayingScreen()
                is Route.Lyrics -> AppleNowPlayingScreen()
                is Route.Ambient -> AppleNowPlayingScreen()
                is Route.Queue -> QueueScreen()
                is Route.Eq -> EqScreen()
                is Route.Section, is Route.Detail -> Shell(r)
            }
            PairOverlay()
        }

        menuTrack?.let { t ->
            TrackMenu(
                t = t,
                onDismiss = { menuTrack = null },
                onAddToPlaylist = { menuTrack = null; playlistFor = t },
            )
        }
        playlistFor?.let { t ->
            val pls by app.repo.dao.playlists().collectAsState(emptyList())
            val scope = rememberCoroutineScope()
            val actions = buildList<Pair<String, () -> Unit>> {
                add("＋ Nueva playlist…" to { playlistFor = null; newPlaylistFor = t })
                pls.filter { !it.isSpotify }.forEach { p ->
                    add(p.title to { scope.launch { app.repo.addToPlaylist(p.syncId, t) }; playlistFor = null })
                }
            }
            ActionDialog("Añadir a una playlist", actions) { playlistFor = null }
        }
        newPlaylistFor?.let { t ->
            val scope = rememberCoroutineScope()
            PromptDialog("Nombre de la playlist", confirm = "Crear") { name ->
                newPlaylistFor = null
                if (!name.isNullOrBlank()) scope.launch {
                    val id = app.repo.createPlaylist(name)
                    app.repo.addToPlaylist(id, t)
                }
            }
        }
    }
}

@Composable
private fun TrackMenu(t: Track, onDismiss: () -> Unit, onAddToPlaylist: () -> Unit) {
    val app = rememberApp()
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val fav by app.repo.isFavorite(t.id).collectAsState(false)
    val actions = buildList<Pair<String, () -> Unit>> {
        add("Reproducir" to { app.player.playTracks(listOf(t)); onDismiss() })
        add("Reproducir a continuación" to { app.player.playNext(t); onDismiss() })
        add("Añadir a la cola" to { app.player.enqueue(t); onDismiss() })
        add((if (fav) "Quitar de favoritos" else "Añadir a favoritos") to { scope.launch { app.repo.toggleFavorite(t) }; onDismiss() })
        add("Añadir a una playlist" to onAddToPlaylist)
        if (t.artist.isNotEmpty()) add("Más de ${t.artist}" to { onDismiss(); nav.search(t.artist) })
    }
    ActionDialog(t.title, actions, onDismiss)
}

@Composable
private fun Shell(route: Route) {
    val nav = LocalNav.current
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            Spacer(Modifier.width(60.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 24.dp, top = 18.dp)) {
                    when (route) {
                        is Route.Section -> SectionContent(route.dest)
                        is Route.Detail -> DetailScreen(route)
                        else -> {}
                    }
                }
                MiniPlayer()
            }
        }
        val selected = (route as? Route.Section)?.dest
        Rail(selected) { nav.goSection(it) }
    }
}

@Composable
private fun Rail(selected: Dest?, onSelect: (Dest) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val w by animateDpAsState(if (expanded) 210.dp else 60.dp, label = "rail")
    Column(
        Modifier.width(w).fillMaxHeight().background(if (expanded) EchoColors.Surface else Color(0xFF101017))
            .onFocusChanged { expanded = it.hasFocus }
            .verticalScroll(rememberScrollState()).padding(vertical = 10.dp, horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Dest.entries.forEach { d ->
            val sel = d == selected
            FocusCard(
                onClick = { onSelect(d) }, modifier = Modifier.fillMaxWidth().height(38.dp),
                shape = RoundedCornerShape(10.dp), focusedScale = 1.0f,
                background = if (sel) EchoColors.Accent.copy(alpha = 0.22f) else Color.Transparent,
                focusedBackground = EchoColors.SurfaceHi,
            ) {
                Row(Modifier.padding(horizontal = 9.dp).fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(d.icon, d.label, tint = if (sel) EchoColors.Accent else Color.White, modifier = Modifier.size(22.dp))
                    if (expanded) {
                        Spacer(Modifier.width(12.dp))
                        Text(d.label, color = Color.White, fontSize = 15.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionContent(d: Dest) {
    when (d) {
        Dest.Home -> HomeScreen()
        Dest.Explore -> ExploreScreen()
        Dest.Search -> SearchScreen()
        Dest.Library -> LibraryScreen()
        Dest.Songs -> SongsScreen()
        Dest.Albums -> AlbumsScreen()
        Dest.Artists -> ArtistsScreen()
        Dest.Playlists -> PlaylistsScreen()
        Dest.Favorites -> FavoritesScreen()
        Dest.Podcasts -> PodcastsScreen()
        Dest.History -> HistoryScreen()
        Dest.Connect -> ConnectScreen()
        Dest.Settings -> SettingsScreen()
    }
}

// ------------------------------------------------------------------ emparejamiento (global)

@Composable
private fun PairOverlay() {
    val app = rememberApp()
    val ui by app.connect.pairUi.collectAsState()
    when (val u = ui) {
        is PairUi.ShowCode -> ShowCodeDialog(u)
        is PairUi.EnterCode -> EnterCodeDialog(u)
        null -> {}
    }
}

@Composable
private fun ShowCodeDialog(u: PairUi.ShowCode) {
    val app = rememberApp()
    val fr = remember { FocusRequester() }
    var remaining by remember(u.code) { mutableStateOf(((u.expiresAt - System.currentTimeMillis()) / 1000).toInt()) }
    LaunchedEffect(u.code) {
        while (remaining > 0) { delay(1000); remaining = ((u.expiresAt - System.currentTimeMillis()) / 1000).toInt() }
    }
    LaunchedEffect(Unit) { delay(100); runCatching { fr.requestFocus() } }
    Dialog(onDismissRequest = { app.connect.cancelPairing() }) {
        Column(
            Modifier.width(460.dp).background(EchoColors.Surface, RoundedCornerShape(20.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Emparejar con ${u.peer.name}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Escribe este código en la ventana que apareció en ${u.peer.name}.", color = EchoColors.Muted, fontSize = 14.sp)
            Text(u.code.substring(0, 3) + " " + u.code.substring(3), color = EchoColors.Accent, fontSize = 48.sp, fontWeight = FontWeight.Bold)
            Text("Se renueva en ${remaining.coerceAtLeast(0)} s", color = EchoColors.Muted, fontSize = 13.sp)
            PillButton("Cancelar", onClick = { app.connect.cancelPairing() }, modifier = Modifier.focusRequester(fr))
        }
    }
}

@Composable
private fun EnterCodeDialog(u: PairUi.EnterCode) {
    val app = rememberApp()
    var code by remember(u.peer.id) { mutableStateOf("") }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { fr.requestFocus() } }
    fun add(d: Char) { if (code.length < 6) code += d }
    Dialog(onDismissRequest = { app.connect.cancelPairing() }) {
        Column(
            Modifier.width(440.dp).background(EchoColors.Surface, RoundedCornerShape(20.dp)).padding(20.dp)
                .onPreviewKeyEvent { e ->
                    val k = e.nativeKeyEventCode()
                    if (e.type == KeyEventType.KeyDown && k in AKeyEvent.KEYCODE_0..AKeyEvent.KEYCODE_9) { add('0' + (k - AKeyEvent.KEYCODE_0)); true }
                    else if (e.type == KeyEventType.KeyDown && k in AKeyEvent.KEYCODE_NUMPAD_0..AKeyEvent.KEYCODE_NUMPAD_9) { add('0' + (k - AKeyEvent.KEYCODE_NUMPAD_0)); true }
                    else false
                },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Emparejar con ${u.peer.name}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Escribe el código de 6 dígitos que muestra ${u.peer.name}.", color = EchoColors.Muted, fontSize = 13.sp)
            Text(
                code.padEnd(6, '·').chunked(3).joinToString("  "),
                color = EchoColors.Accent, fontSize = 40.sp, fontWeight = FontWeight.Bold,
            )
            if (u.error != null) Text(u.error, color = Color(0xFFFF6B6B), fontSize = 13.sp)
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
            for (r in 0 until 4) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in 0 until 3) {
                        val k = keys[r * 3 + c]
                        FocusCard(
                            onClick = {
                                when (k) {
                                    "⌫" -> code = code.dropLast(1)
                                    "OK" -> app.connect.submitCode(code)
                                    else -> add(k[0])
                                }
                            },
                            modifier = Modifier.width(90.dp).height(44.dp).let { if (k == "5") it.focusRequester(fr) else it },
                            shape = RoundedCornerShape(12.dp),
                            background = if (k == "OK") EchoColors.Accent else EchoColors.SurfaceHi,
                            focusedBackground = if (k == "OK") EchoColors.Accent else Color(0xFF34343F),
                        ) {
                            if (k == "⌫") Icon(Icons.Filled.Backspace, "Borrar", tint = Color.White, modifier = Modifier.align(Alignment.Center).size(22.dp))
                            else Text(k, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
            if (u.busy) Text("Verificando…", color = EchoColors.Muted, fontSize = 13.sp)
            PillButton("Cancelar", onClick = { app.connect.cancelPairing() })
        }
    }
}

private fun androidx.compose.ui.input.key.KeyEvent.nativeKeyEventCode(): Int = key.nativeKeyCode
