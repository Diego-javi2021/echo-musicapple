package app.echomusic.tv.connect

import app.echomusic.tv.data.Track
import org.json.JSONArray
import org.json.JSONObject

// Formatos de cable de Echo Connect, copiados de internal/lansync/server.go (Desktop).

fun Track.toDto(): JSONObject = JSONObject().apply {
    put("videoId", id)
    put("title", title)
    put("artist", artist)
    if (album.isNotEmpty()) put("album", album)
    if (durationSec > 0) put("durationSec", durationSec)
    if (thumbnail.isNotEmpty()) put("thumbnail", thumbnail)
    if (isPodcast) put("isPodcast", true)
}

fun JSONObject.toTrack() = Track(
    id = optString("videoId"),
    title = optString("title"),
    artist = optString("artist"),
    album = optString("album"),
    durationSec = optInt("durationSec"),
    thumbnail = optString("thumbnail"),
    isPodcast = optBoolean("isPodcast"),
)

fun JSONArray?.tracks(): List<Track> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it)?.toTrack() }.filter { it.id.isNotBlank() }
}

data class EpisodeDto(
    val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val finished: Boolean,
    val updatedAt: Long,
    val title: String,
    val show: String,
    val thumbnail: String,
) {
    fun toJson() = JSONObject().apply {
        put("videoId", videoId)
        put("positionMs", positionMs)
        if (durationMs > 0) put("durationMs", durationMs)
        if (finished) put("finished", true)
        if (updatedAt > 0) put("updatedAt", updatedAt)
        if (title.isNotEmpty()) put("title", title)
        if (show.isNotEmpty()) put("show", show)
        if (thumbnail.isNotEmpty()) put("thumbnail", thumbnail)
    }

    companion object {
        fun from(o: JSONObject) = EpisodeDto(
            o.optString("videoId"), o.optLong("positionMs"), o.optLong("durationMs"),
            o.optBoolean("finished"), o.optLong("updatedAt"), o.optString("title"),
            o.optString("show"), o.optString("thumbnail"),
        )

        fun list(a: JSONArray?): List<EpisodeDto> =
            if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::from) }.filter { it.videoId.isNotBlank() }
    }
}

/** Respuesta de GET /v1/state y POST /v1/control. */
data class PeerState(
    val deviceId: String = "",
    val deviceName: String = "",
    val platform: String = "",
    val playing: Boolean = false,
    val volume: Double = 1.0,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: String = "off",
    val current: Track? = null,
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val source: String = "",
    val episodes: List<EpisodeDto> = emptyList(),
    val updatedAt: Long = 0,
) {
    fun toJson() = JSONObject().apply {
        put("deviceId", deviceId)
        put("deviceName", deviceName)
        put("platform", platform)
        put("playing", playing)
        put("volume", volume)
        put("positionMs", positionMs)
        put("durationMs", durationMs)
        put("shuffle", shuffle)
        put("repeat", repeat)
        current?.let { put("current", it.toDto()) }
        put("queue", JSONArray().also { a -> queue.forEach { a.put(it.toDto()) } })
        put("index", index)
        if (source.isNotEmpty()) put("source", source)
        if (episodes.isNotEmpty()) put("episodes", JSONArray().also { a -> episodes.forEach { a.put(it.toJson()) } })
        put("updatedAt", updatedAt)
    }

    companion object {
        fun from(o: JSONObject) = PeerState(
            deviceId = o.optString("deviceId"),
            deviceName = o.optString("deviceName"),
            platform = o.optString("platform"),
            playing = o.optBoolean("playing"),
            volume = o.optDouble("volume", 1.0),
            positionMs = o.optLong("positionMs"),
            durationMs = o.optLong("durationMs"),
            shuffle = o.optBoolean("shuffle"),
            repeat = o.optString("repeat", "off").ifEmpty { "off" },
            current = o.optJSONObject("current")?.toTrack(),
            queue = o.optJSONArray("queue").tracks(),
            index = o.optInt("index"),
            source = o.optString("source"),
            episodes = EpisodeDto.list(o.optJSONArray("episodes")),
            updatedAt = o.optLong("updatedAt"),
        )
    }
}

data class PlaylistDto(
    val syncId: String,
    val title: String,
    val thumbnail: String,
    val isSpotify: Boolean,
    val updatedAtMs: Long,
    val tracks: List<Track>,
) {
    fun toJson() = JSONObject().apply {
        put("syncId", syncId)
        put("title", title)
        if (thumbnail.isNotEmpty()) put("thumbnail", thumbnail)
        if (isSpotify) put("isSpotify", true)
        if (updatedAtMs > 0) put("updatedAtMs", updatedAtMs)
        put("tracks", JSONArray().also { a -> tracks.forEach { a.put(it.toDto()) } })
    }

    companion object {
        fun from(o: JSONObject) = PlaylistDto(
            o.optString("syncId"), o.optString("title"), o.optString("thumbnail"),
            o.optBoolean("isSpotify"), o.optLong("updatedAtMs"), o.optJSONArray("tracks").tracks(),
        )

        fun list(a: JSONArray?): List<PlaylistDto> =
            if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::from) }.filter { it.syncId.isNotBlank() }
    }
}

/** Cuerpo de POST /v1/sync. La cookie de cuenta de Google se ignora a propósito (la TV no inicia sesión). */
data class SyncBundle(
    val senderId: String,
    val senderName: String,
    val sentAtMs: Long,
    val localPlaylists: List<PlaylistDto>,
    val spotifyPlaylists: List<PlaylistDto>,
    val episodes: List<EpisodeDto>,
) {
    fun toJson() = JSONObject().apply {
        put("senderId", senderId)
        put("senderName", senderName)
        put("sentAtMs", sentAtMs)
        if (localPlaylists.isNotEmpty()) put("localPlaylists", JSONArray().also { a -> localPlaylists.forEach { a.put(it.toJson()) } })
        if (spotifyPlaylists.isNotEmpty()) put("spotifyPlaylists", JSONArray().also { a -> spotifyPlaylists.forEach { a.put(it.toJson()) } })
        if (episodes.isNotEmpty()) put("episodes", JSONArray().also { a -> episodes.forEach { a.put(it.toJson()) } })
    }

    companion object {
        fun from(o: JSONObject) = SyncBundle(
            o.optString("senderId"), o.optString("senderName"), o.optLong("sentAtMs"),
            PlaylistDto.list(o.optJSONArray("localPlaylists")),
            PlaylistDto.list(o.optJSONArray("spotifyPlaylists")),
            EpisodeDto.list(o.optJSONArray("episodes")),
        )
    }
}
