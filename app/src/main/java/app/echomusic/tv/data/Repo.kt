package app.echomusic.tv.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

class Repo(private val db: EchoDb) {
    val dao = db.dao()

    /** Guarda (o actualiza metadatos de) una pista sin tocar favorito/contadores. */
    suspend fun save(t: Track, inLibrary: Boolean = false) {
        if (t.id.isBlank()) return
        dao.insertIgnore(t.toEntity(inLibrary))
        dao.updateMeta(t.id, t.title, t.artist, t.album, t.durationSec, t.thumbnail)
        if (inLibrary) dao.setInLibrary(t.id)
    }

    suspend fun played(t: Track) {
        save(t)
        dao.markPlayed(t.id, System.currentTimeMillis())
    }

    suspend fun setFavorite(t: Track, fav: Boolean) {
        save(t)
        dao.setFavorite(t.id, fav)
    }

    suspend fun toggleFavorite(t: Track) {
        save(t)
        val cur = dao.observeFavorite(t.id).first() ?: false
        dao.setFavorite(t.id, !cur)
    }

    fun isFavorite(id: String): Flow<Boolean> = dao.observeFavorite(id).map { it ?: false }

    suspend fun clearHistory() {
        dao.clearHistoryStamps()
    }

    // ---- playlists
    suspend fun createPlaylist(title: String): String {
        val id = UUID.randomUUID().toString()
        dao.upsertPlaylist(PlaylistEntity(id, title.trim().ifEmpty { "Playlist" }, "", System.currentTimeMillis(), false))
        return id
    }

    suspend fun addToPlaylist(syncId: String, t: Track) {
        db.withTransaction {
            save(t, inLibrary = true)
            dao.upsertPlaylistTrack(PlaylistTrackEntity(syncId, t.id, dao.nextPosition(syncId)))
            dao.touchPlaylist(syncId, System.currentTimeMillis())
            val pl = dao.playlist(syncId)
            if (pl != null && pl.thumbnail.isEmpty() && t.thumbnail.isNotEmpty()) dao.upsertPlaylist(pl.copy(thumbnail = t.thumbnail))
        }
    }

    suspend fun removeFromPlaylist(syncId: String, trackId: String) {
        dao.removeFromPlaylist(syncId, trackId)
        dao.touchPlaylist(syncId, System.currentTimeMillis())
    }

    suspend fun deletePlaylist(syncId: String) {
        db.withTransaction {
            dao.clearPlaylistTracks(syncId)
            dao.deletePlaylist(syncId)
        }
    }

    /** Reemplaza el contenido de una playlist (usado por la sincronización). */
    suspend fun replacePlaylist(syncId: String, title: String, thumb: String, isSpotify: Boolean, updatedAt: Long, tracks: List<Track>) {
        db.withTransaction {
            dao.upsertPlaylist(PlaylistEntity(syncId, title, thumb, updatedAt, isSpotify))
            dao.clearPlaylistTracks(syncId)
            tracks.forEachIndexed { i, t ->
                save(t, inLibrary = true)
                dao.upsertPlaylistTrack(PlaylistTrackEntity(syncId, t.id, i))
            }
        }
    }

    /**
     * Fusiona una playlist recibida: gana la más reciente por syncId; si existe otra con el mismo
     * título (sin importar mayúsculas) se unen las pistas por videoId, como describe docs/ECHO_CONNECT.md.
     */
    suspend fun mergeIncomingPlaylist(syncId: String, title: String, thumb: String, isSpotify: Boolean, updatedAt: Long, tracks: List<Track>) {
        val all = dao.playlistsOnce()
        val sameId = all.firstOrNull { it.syncId == syncId }
        val sameTitle = all.firstOrNull { it.syncId != syncId && it.title.equals(title, ignoreCase = true) && it.isSpotify == isSpotify }
        when {
            sameId != null -> if (updatedAt >= sameId.updatedAt) replacePlaylist(syncId, title, thumb, isSpotify, updatedAt, tracks)
            sameTitle != null -> {
                val existing = dao.playlistTracksOnce(sameTitle.syncId).map { it.toTrack() }
                val union = (existing + tracks).distinctBy { it.id }
                replacePlaylist(sameTitle.syncId, sameTitle.title, sameTitle.thumbnail.ifEmpty { thumb }, isSpotify, maxOf(updatedAt, sameTitle.updatedAt), union)
            }
            else -> replacePlaylist(syncId, title, thumb, isSpotify, updatedAt, tracks)
        }
    }

    suspend fun mergeEpisode(e: EpisodeEntity) {
        val cur = dao.episodesOnce().firstOrNull { it.videoId == e.videoId }
        val win = when {
            cur == null -> e
            e.finished && !cur.finished -> e
            cur.finished && !e.finished -> cur
            e.updatedAt > 0 && cur.updatedAt > 0 && e.updatedAt != cur.updatedAt -> if (e.updatedAt > cur.updatedAt) e else cur
            e.positionMs > cur.positionMs -> e
            else -> cur
        }
        dao.upsertEpisode(
            win.copy(
                title = win.title.ifEmpty { e.title.ifEmpty { cur?.title ?: "" } },
                show = win.show.ifEmpty { e.show.ifEmpty { cur?.show ?: "" } },
                thumbnail = win.thumbnail.ifEmpty { e.thumbnail.ifEmpty { cur?.thumbnail ?: "" } },
                durationMs = maxOf(win.durationMs, e.durationMs, cur?.durationMs ?: 0),
            )
        )
    }
}
