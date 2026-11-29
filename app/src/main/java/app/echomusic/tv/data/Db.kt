package app.echomusic.tv.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val thumbnail: String,
    val uri: String?,
    val isPodcast: Boolean,
    val favorite: Boolean = false,
    val lastPlayedAt: Long = 0,
    val playCount: Int = 0,
    val inLibrary: Boolean = false,
)

fun TrackEntity.toTrack() = Track(id, title, artist, album, durationSec, thumbnail, uri, isPodcast)
fun Track.toEntity(inLibrary: Boolean = false) =
    TrackEntity(id, title, artist, album, durationSec, thumbnail, uri, isPodcast, inLibrary = inLibrary)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val syncId: String,
    val title: String,
    val thumbnail: String,
    val updatedAt: Long,
    val isSpotify: Boolean,
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["syncId", "trackId"])
data class PlaylistTrackEntity(val syncId: String, val trackId: String, val position: Int)

@Entity(tableName = "episodes")
data class EpisodeEntity(
    @PrimaryKey val videoId: String,
    val positionMs: Long,
    val durationMs: Long,
    val finished: Boolean,
    val updatedAt: Long,
    val title: String,
    val show: String,
    val thumbnail: String,
)

data class AlbumRow(val name: String, val artist: String, val thumbnail: String, val cnt: Int)
data class ArtistRow(val name: String, val thumbnail: String, val cnt: Int)
data class PlaylistRow(
    val syncId: String,
    val title: String,
    val thumbnail: String,
    val isSpotify: Boolean,
    val updatedAt: Long,
    val cnt: Int,
)

@Dao
interface EchoDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(t: TrackEntity): Long

    @Query("UPDATE tracks SET title=:title, artist=:artist, album=:album, durationSec=:d, thumbnail=:th WHERE id=:id")
    suspend fun updateMeta(id: String, title: String, artist: String, album: String, d: Int, th: String)

    @Query("UPDATE tracks SET inLibrary=1 WHERE id=:id")
    suspend fun setInLibrary(id: String)

    @Query("UPDATE tracks SET favorite=:fav WHERE id=:id")
    suspend fun setFavorite(id: String, fav: Boolean)

    @Query("UPDATE tracks SET lastPlayedAt=:ts, playCount=playCount+1 WHERE id=:id")
    suspend fun markPlayed(id: String, ts: Long)

    @Query("SELECT favorite FROM tracks WHERE id=:id")
    fun observeFavorite(id: String): Flow<Boolean?>

    @Query("SELECT * FROM tracks WHERE inLibrary=1 OR favorite=1 ORDER BY title COLLATE NOCASE")
    fun songs(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE favorite=1 ORDER BY title COLLATE NOCASE")
    fun favorites(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE favorite=1 AND id NOT LIKE 'local:%' ORDER BY title COLLATE NOCASE")
    suspend fun favoritesRemote(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt>0 ORDER BY lastPlayedAt DESC LIMIT 200")
    fun history(): Flow<List<TrackEntity>>

    @Query("DELETE FROM tracks WHERE lastPlayedAt>0 AND inLibrary=0 AND favorite=0 AND id NOT IN (SELECT trackId FROM playlist_tracks)")
    suspend fun deleteHistoryOnly()

    @Query("UPDATE tracks SET lastPlayedAt=0")
    suspend fun clearHistoryStamps()

    @Query("SELECT album AS name, artist AS artist, MIN(thumbnail) AS thumbnail, COUNT(*) AS cnt FROM tracks WHERE (inLibrary=1 OR favorite=1) AND album!='' GROUP BY album, artist ORDER BY album COLLATE NOCASE")
    fun albums(): Flow<List<AlbumRow>>

    @Query("SELECT artist AS name, MIN(thumbnail) AS thumbnail, COUNT(*) AS cnt FROM tracks WHERE (inLibrary=1 OR favorite=1) AND artist!='' GROUP BY artist ORDER BY artist COLLATE NOCASE")
    fun artists(): Flow<List<ArtistRow>>

    @Query("SELECT * FROM tracks WHERE (inLibrary=1 OR favorite=1) AND album=:album AND artist=:artist ORDER BY title COLLATE NOCASE")
    fun tracksByAlbum(album: String, artist: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE (inLibrary=1 OR favorite=1) AND artist=:artist ORDER BY album COLLATE NOCASE, title COLLATE NOCASE")
    fun tracksByArtist(artist: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE (inLibrary=1 OR favorite=1) AND (title LIKE '%'||:q||'%' OR artist LIKE '%'||:q||'%' OR album LIKE '%'||:q||'%') ORDER BY title COLLATE NOCASE LIMIT 60")
    suspend fun search(q: String): List<TrackEntity>

    // ---- playlists
    @Query("SELECT p.syncId AS syncId, p.title AS title, p.thumbnail AS thumbnail, p.isSpotify AS isSpotify, p.updatedAt AS updatedAt, (SELECT COUNT(*) FROM playlist_tracks WHERE syncId=p.syncId) AS cnt FROM playlists p ORDER BY p.title COLLATE NOCASE")
    fun playlists(): Flow<List<PlaylistRow>>

    @Query("SELECT * FROM playlists")
    suspend fun playlistsOnce(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE syncId=:id")
    suspend fun playlist(id: String): PlaylistEntity?

    @Query("SELECT t.* FROM tracks t JOIN playlist_tracks p ON t.id=p.trackId WHERE p.syncId=:id ORDER BY p.position")
    fun playlistTracks(id: String): Flow<List<TrackEntity>>

    @Query("SELECT t.* FROM tracks t JOIN playlist_tracks p ON t.id=p.trackId WHERE p.syncId=:id ORDER BY p.position")
    suspend fun playlistTracksOnce(id: String): List<TrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(p: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistTrack(p: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE syncId=:id")
    suspend fun clearPlaylistTracks(id: String)

    @Query("DELETE FROM playlist_tracks WHERE syncId=:id AND trackId=:trackId")
    suspend fun removeFromPlaylist(id: String, trackId: String)

    @Query("DELETE FROM playlists WHERE syncId=:id")
    suspend fun deletePlaylist(id: String)

    @Query("SELECT COALESCE(MAX(position),-1)+1 FROM playlist_tracks WHERE syncId=:id")
    suspend fun nextPosition(id: String): Int

    @Query("UPDATE playlists SET updatedAt=:ts WHERE syncId=:id")
    suspend fun touchPlaylist(id: String, ts: Long)

    // ---- episodes
    @Query("SELECT * FROM episodes ORDER BY updatedAt DESC")
    fun episodes(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes")
    suspend fun episodesOnce(): List<EpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisode(e: EpisodeEntity)
}

@Database(
    entities = [TrackEntity::class, PlaylistEntity::class, PlaylistTrackEntity::class, EpisodeEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class EchoDb : RoomDatabase() {
    abstract fun dao(): EchoDao
}
