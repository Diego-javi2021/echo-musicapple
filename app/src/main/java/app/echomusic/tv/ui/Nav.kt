package app.echomusic.tv.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import app.echomusic.tv.EchoApp
import app.echomusic.tv.data.Track
import kotlinx.coroutines.flow.StateFlow

enum class Dest(val label: String, val icon: ImageVector) {
    Home("Inicio", Icons.Filled.Home),
    Explore("Explorar", Icons.Filled.Explore),
    Search("Buscar", Icons.Filled.Search),
    Library("Biblioteca", Icons.Filled.LibraryMusic),
    Songs("Canciones", Icons.Filled.MusicNote),
    Albums("Álbumes", Icons.Filled.Album),
    Artists("Artistas", Icons.Filled.Person),
    Playlists("Playlists", Icons.Filled.QueueMusic),
    Favorites("Favoritos", Icons.Filled.Favorite),
    Podcasts("Podcasts", Icons.Filled.Podcasts),
    History("Historial", Icons.Filled.History),
    Connect("Echo Connect", Icons.Filled.Cast),
    Settings("Configuración", Icons.Filled.Settings),
}

sealed interface Route {
    data class Section(val dest: Dest) : Route
    /** kind: album (key=álbum, key2=artista) | artist (key) | playlist (key=syncId) */
    data class Detail(val kind: String, val key: String, val key2: String, val title: String) : Route
    data object NowPlaying : Route
    data object Lyrics : Route
    data object Ambient : Route
    data object Queue : Route
    data object Eq : Route
}

class Nav {
    val stack = mutableStateListOf<Route>(Route.Section(Dest.Home))
    var searchQuery by mutableStateOf("")

    val top: Route get() = stack.last()

    fun goSection(d: Dest) {
        stack.clear()
        stack.add(Route.Section(d))
    }

    fun push(r: Route) {
        if (top != r) stack.add(r)
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun search(q: String) {
        searchQuery = q
        goSection(Dest.Search)
    }
}

val LocalNav = staticCompositionLocalOf { Nav() }
val LocalTrackMenu = staticCompositionLocalOf<(Track) -> Unit> { {} }

@Composable
fun rememberApp(): EchoApp = LocalContext.current.applicationContext as EchoApp

@Composable
fun <T> StateFlow<T>.collectAsStateCompat(): State<T> = collectAsState()
