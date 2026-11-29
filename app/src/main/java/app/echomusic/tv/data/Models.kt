package app.echomusic.tv.data

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSec: Int = 0,
    val thumbnail: String = "",
    val uri: String? = null,
    val isPodcast: Boolean = false,
) {
    val isLocal get() = id.startsWith("local:")

    /** Pide una versión grande de la portada cuando el CDN lo permite (lh3.googleusercontent / ggpht). */
    fun art(size: Int = 800): String =
        if (thumbnail.contains("googleusercontent") || thumbnail.contains("ggpht"))
            thumbnail.replace(Regex("=w\\d+-h\\d+[^&]*"), "=w$size-h$size-l90-rj")
        else thumbnail
}

data class Peer(
    val id: String,
    val name: String,
    val platform: String,
    val host: String,
    val port: Int,
) {
    val baseUrl get() = "http://$host:$port"
}

data class LyricLine(val atMs: Long, val text: String)

data class Lyrics(val synced: List<LyricLine>, val plain: String?, val source: String)
