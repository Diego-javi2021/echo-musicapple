package app.echomusic.tv.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Escanea el audio local del dispositivo (almacenamiento interno / USB indexado por MediaStore). */
object LocalMusic {
    suspend fun scan(ctx: Context, repo: Repo): Int = withContext(Dispatchers.IO) {
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID,
        )
        var n = 0
        ctx.contentResolver.query(uri, proj, "${MediaStore.Audio.Media.IS_MUSIC}!=0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE")?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iT = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iA = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAl = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iD = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iAlId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val artist = c.getString(iA)?.takeIf { it != "<unknown>" } ?: "Artista desconocido"
                val art = ContentUris.withAppendedId(android.net.Uri.parse("content://media/external/audio/albumart"), c.getLong(iAlId))
                repo.save(
                    Track(
                        id = "local:$id",
                        title = c.getString(iT) ?: "Sin título",
                        artist = artist,
                        album = c.getString(iAl) ?: "",
                        durationSec = (c.getLong(iD) / 1000).toInt(),
                        thumbnail = art.toString(),
                        uri = ContentUris.withAppendedId(uri, id).toString(),
                    ),
                    inLibrary = true,
                )
                n++
            }
        }
        n
    }
}
