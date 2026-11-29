package app.echomusic.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.echomusic.tv.data.Streams
import app.echomusic.tv.data.Track
import app.echomusic.tv.data.toTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

// ------------------------------------------------------------------ helpers

@Composable
private fun <T, R> List<T>.mapRemembered(f: (T) -> R): List<R> = remember(this) { map(f) }

@Composable
fun WebShelf(title: String, query: String, podcast: Boolean = false) {
    val state by produceState<Result<List<Track>>?>(null, query) {
        value = runCatching { if (podcast) Streams.searchEpisodes(query) else Streams.searchSongs(query) }
    }
    val s = state
    when {
        s == null -> Shelf(title) { Text("Cargando…", color = EchoColors.Muted, fontSize = 14.sp) }
        s.isSuccess -> TrackShelf(title, s.getOrThrow())
        else -> Shelf(title) {
            Text("No disponible sin conexión o el extractor falló: ${s.exceptionOrNull()?.message ?: ""}", color = EchoColors.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlayAllHeader(tracks: List<Track>, title: String? = null, subtitle: String? = null, extra: @Composable () -> Unit = {}) {
    val player = rememberApp().player
    Column(Modifier.padding(bottom = 8.dp)) {
        if (title != null) ScreenTitle(title, subtitle)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tracks.isNotEmpty()) {
                PillButton("Reproducir", Icons.Filled.PlayArrow, primary = true, onClick = { player.playTracks(tracks, 0) })
                PillButton("Aleatorio", Icons.Filled.Shuffle, onClick = { player.playTracks(tracks, 0, shuffle = true) })
            }
            extra()
        }
    }
}

// ------------------------------------------------------------------ Inicio

@Composable
fun HomeScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val history by app.repo.dao.history().collectAsState(emptyList())
    val favs by app.repo.dao.favorites().collectAsState(emptyList())
    val pls by app.repo.dao.playlists().collectAsState(emptyList())
    val h = history.take(20).mapRemembered { it.toTrack() }
    val f = favs.take(20).mapRemembered { it.toTrack() }
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = if (hour < 12) "Buenos días" else if (hour < 19) "Buenas tardes" else "Buenas noches"

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTitle(greeting, "Echo Music TV") }
        if (h.isEmpty() && f.isEmpty() && pls.isEmpty()) {
            item {
                Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tu biblioteca está vacía. Empieza por aquí:", color = EchoColors.Muted, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Explorar música", primary = true, onClick = { nav.goSection(Dest.Explore) })
                        PillButton("Emparejar con el Desktop", onClick = { nav.goSection(Dest.Connect) })
                        PillButton("Música local", onClick = { nav.goSection(Dest.Settings) })
                    }
                }
            }
        }
        item { TrackShelf("Escuchado recientemente", h) }
        item { TrackShelf("Tus favoritos", f) }
        if (pls.isNotEmpty()) item {
            Shelf("Tus playlists") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
                    items(pls.size) { i ->
                        val p = pls[i]
                        MediaCard(p.title, "${p.cnt} canciones", p.thumbnail, { nav.push(Route.Detail("playlist", p.syncId, "", p.title)) })
                    }
                }
            }
        }
        item { WebShelf("Descubre", "éxitos del momento") }
        item { WebShelf("Pop latino", "pop latino hits") }
    }
}

// ------------------------------------------------------------------ Explorar

private val exploreShelves = listOf(
    "Éxitos globales" to "top global hits",
    "Reguetón" to "reggaeton hits",
    "Rock en español" to "rock en español clásicos",
    "Salsa y tropical" to "salsa éxitos",
    "Electrónica" to "electronic dance hits",
    "Hip-hop" to "hip hop hits",
    "Chill y relax" to "chill lofi relax",
    "Clásica" to "classical music essentials",
    "Alabanza y adoración" to "alabanza y adoración",
)

@Composable
fun ExploreScreen() {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTitle("Explorar", "Música de YouTube Music") }
        items(exploreShelves.size) { i -> WebShelf(exploreShelves[i].first, exploreShelves[i].second) }
    }
}

// ------------------------------------------------------------------ Buscar

@Composable
fun SearchScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    var text by remember { mutableStateOf(nav.searchQuery) }
    var submitted by remember { mutableStateOf(nav.searchQuery) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { fr.requestFocus() } }

    val local by produceState<List<Track>>(emptyList(), submitted) {
        value = if (submitted.isBlank()) emptyList() else app.repo.dao.search(submitted).map { it.toTrack() }
    }
    val web by produceState<Result<List<Track>>?>(null, submitted) {
        value = if (submitted.isBlank()) null else runCatching { Streams.searchSongs(submitted) }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            ScreenTitle("Buscar")
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp).background(EchoColors.SurfaceHi, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = EchoColors.Muted, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                    cursorBrush = SolidColor(EchoColors.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitted = text.trim() }),
                    modifier = Modifier.weight(1f).focusRequester(fr),
                    decorationBox = { inner ->
                        if (text.isEmpty()) Text("Canciones, artistas, álbumes… (OK para escribir)", color = EchoColors.Muted, fontSize = 16.sp)
                        inner()
                    },
                )
            }
        }
        if (submitted.isBlank()) item { Text("Escribe y pulsa Buscar en el teclado.", color = EchoColors.Muted, fontSize = 15.sp) }
        if (local.isNotEmpty()) {
            item { Text("En tu biblioteca", color = EchoColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp)) }
            items(local.size) { i -> SongRow(local[i], local, i) }
        }
        val w = web
        if (submitted.isNotBlank()) {
            item { Text("En YouTube Music", color = EchoColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp)) }
            when {
                w == null -> item { Text("Buscando…", color = EchoColors.Muted, fontSize = 14.sp) }
                w.isFailure -> item { Text("No se pudo buscar: ${w.exceptionOrNull()?.message}", color = EchoColors.Muted, fontSize = 14.sp) }
                else -> {
                    val list = w.getOrThrow()
                    if (list.isEmpty()) item { Text("Sin resultados.", color = EchoColors.Muted, fontSize = 14.sp) }
                    items(list.size) { i -> SongRow(list[i], list, i) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Biblioteca

@Composable
fun LibraryScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val songs by app.repo.dao.songs().collectAsState(emptyList())
    val albums by app.repo.dao.albums().collectAsState(emptyList())
    val artists by app.repo.dao.artists().collectAsState(emptyList())
    val pls by app.repo.dao.playlists().collectAsState(emptyList())
    val favs by app.repo.dao.favorites().collectAsState(emptyList())
    val all = songs.mapRemembered { it.toTrack() }
    val tiles = listOf(
        Triple(Dest.Songs, "${songs.size} canciones", ""),
        Triple(Dest.Albums, "${albums.size} álbumes", ""),
        Triple(Dest.Artists, "${artists.size} artistas", ""),
        Triple(Dest.Playlists, "${pls.size} playlists", ""),
        Triple(Dest.Favorites, "${favs.size} favoritos", ""),
        Triple(Dest.History, "Reproducido hace poco", ""),
    )
    Column {
        ScreenTitle("Biblioteca")
        PlayAllHeader(all)
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(columns = GridCells.Adaptive(180.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tiles) { (d, sub, _) ->
                FocusCard(
                    onClick = { nav.goSection(d) }, modifier = Modifier.fillMaxWidth().height(90.dp),
                    shape = RoundedCornerShape(16.dp), background = EchoColors.Surface, focusedBackground = EchoColors.SurfaceHi,
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(d.icon, null, tint = EchoColors.Accent, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(d.label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text(sub, color = EchoColors.Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SongsScreen() {
    val app = rememberApp()
    val songs by app.repo.dao.songs().collectAsState(emptyList())
    val list = songs.mapRemembered { it.toTrack() }
    SongList(list, "Aún no hay canciones. Añade favoritos o playlists, empareja con el Desktop o escanea tu música local en Configuración.") {
        PlayAllHeader(list, "Canciones", "${list.size} en tu biblioteca")
    }
}

@Composable
fun FavoritesScreen() {
    val app = rememberApp()
    val favs by app.repo.dao.favorites().collectAsState(emptyList())
    val list = favs.mapRemembered { it.toTrack() }
    SongList(list, "Mantén pulsado OK sobre una canción y elige «Añadir a favoritos», o usa el corazón del reproductor.") {
        PlayAllHeader(list, "Favoritos", "${list.size} canciones")
    }
}

@Composable
fun HistoryScreen() {
    val app = rememberApp()
    val scope = rememberCoroutineScope()
    val hist by app.repo.dao.history().collectAsState(emptyList())
    val list = hist.mapRemembered { it.toTrack() }
    SongList(list, "Todavía no has reproducido nada.") {
        PlayAllHeader(list, "Historial", "Últimas ${list.size} reproducciones") {
            if (list.isNotEmpty()) PillButton("Borrar historial", onClick = { scope.launch { app.repo.clearHistory() } })
        }
    }
}

@Composable
fun AlbumsScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val albums by app.repo.dao.albums().collectAsState(emptyList())
    LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { ScreenTitle("Álbumes", "${albums.size} álbumes") }
        if (albums.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("Aún no hay álbumes con metadatos en tu biblioteca.", color = EchoColors.Muted, fontSize = 15.sp) }
        items(albums) { a -> MediaCard(a.name, a.artist, a.thumbnail, { nav.push(Route.Detail("album", a.name, a.artist, a.name)) }) }
    }
}

@Composable
fun ArtistsScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val artists by app.repo.dao.artists().collectAsState(emptyList())
    LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { ScreenTitle("Artistas", "${artists.size} artistas") }
        if (artists.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("Aún no hay artistas en tu biblioteca.", color = EchoColors.Muted, fontSize = 15.sp) }
        items(artists) { a -> MediaCard(a.name, "${a.cnt} canciones", a.thumbnail, { nav.push(Route.Detail("artist", a.name, "", a.name)) }, round = true) }
    }
}

@Composable
fun PlaylistsScreen() {
    val app = rememberApp()
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val pls by app.repo.dao.playlists().collectAsState(emptyList())
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }

    LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { ScreenTitle("Playlists", "Mantén pulsado OK para eliminar una playlist") }
        item {
            FocusCard({ creating = true }, Modifier.width(150.dp).height(190.dp), shape = RoundedCornerShape(14.dp), background = EchoColors.Surface, focusedBackground = EchoColors.SurfaceHi) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Filled.Add, null, tint = EchoColors.Accent, modifier = Modifier.size(44.dp))
                    Text("Nueva playlist", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        items(pls) { p ->
            MediaCard(
                p.title, (if (p.isSpotify) "Spotify · " else "") + "${p.cnt} canciones", p.thumbnail,
                { nav.push(Route.Detail("playlist", p.syncId, "", p.title)) },
                onLongClick = { deleting = p.syncId },
            )
        }
    }
    if (creating) PromptDialog("Nombre de la playlist", confirm = "Crear") { n ->
        creating = false
        if (!n.isNullOrBlank()) scope.launch { app.repo.createPlaylist(n) }
    }
    deleting?.let { id ->
        ActionDialog("¿Eliminar esta playlist?", listOf(
            "Eliminar" to { scope.launch { app.repo.deletePlaylist(id) }; deleting = null },
            "Cancelar" to { deleting = null },
        )) { deleting = null }
    }
}

// ------------------------------------------------------------------ Podcasts

@Composable
fun PodcastsScreen() {
    val app = rememberApp()
    val player = app.player
    val eps by app.repo.dao.episodes().collectAsState(emptyList())
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTitle("Podcasts", "Episodios sincronizados con tu Desktop y más") }
        if (eps.isNotEmpty()) item { Text("Continuar escuchando", color = EchoColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp)) }
        items(eps.size) { i ->
            val e = eps[i]
            val t = Track(e.videoId, e.title.ifEmpty { "Episodio" }, e.show, "", (e.durationMs / 1000).toInt(), e.thumbnail, isPodcast = true)
            FocusCard(
                onClick = { player.playTracks(listOf(t), 0, startMs = if (e.finished) 0 else e.positionMs) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), focusedScale = 1.02f, focusedBackground = EchoColors.SurfaceHi,
            ) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(t.art(200), Modifier.size(54.dp), RoundedCornerShape(8.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = EchoColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(t.artist, if (e.finished) "Completado" else "${fmtTime(e.positionMs)} / ${fmtTime(e.durationMs)}").filter { it.isNotEmpty() }.joinToString(" · "), color = EchoColors.Muted, fontSize = 12.sp, maxLines = 1)
                        if (!e.finished && e.durationMs > 0) {
                            LinearProgressIndicator(progress = { (e.positionMs.toFloat() / e.durationMs).coerceIn(0f, 1f) }, color = EchoColors.Accent, trackColor = EchoColors.SurfaceHi, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)); WebShelf("Episodios populares", "podcast episodio completo", podcast = true) }
        item { WebShelf("Entrevistas y noticias", "podcast entrevistas español", podcast = true) }
    }
}

// ------------------------------------------------------------------ Detalle (álbum / artista / playlist)

@Composable
fun DetailScreen(r: Route.Detail) {
    val app = rememberApp()
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val dao = app.repo.dao
    val flow = remember(r) {
        when (r.kind) {
            "album" -> dao.tracksByAlbum(r.key, r.key2)
            "artist" -> dao.tracksByArtist(r.key)
            else -> dao.playlistTracks(r.key)
        }
    }
    val rows by flow.collectAsState(emptyList())
    val list = rows.mapRemembered { it.toTrack() }
    var confirmDelete by remember { mutableStateOf(false) }
    SongList(list, "No hay canciones aquí todavía.") {
        PlayAllHeader(list, r.title, when (r.kind) { "album" -> "Álbum · ${r.key2}"; "artist" -> "Artista"; else -> "Playlist" } + " · ${list.size} canciones") {
            if (r.kind == "playlist") PillButton("Eliminar playlist", onClick = { confirmDelete = true })
        }
    }
    if (confirmDelete) ActionDialog("¿Eliminar «${r.title}»?", listOf(
        "Eliminar" to { scope.launch { app.repo.deletePlaylist(r.key) }; confirmDelete = false; nav.pop() },
        "Cancelar" to { confirmDelete = false },
    )) { confirmDelete = false }
}
