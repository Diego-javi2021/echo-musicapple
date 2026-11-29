package app.echomusic.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Letras sincronizadas desde LRCLIB (https://lrclib.net), API pública sin clave. */
object LyricsRepo {
    private const val UA = "EchoMusicTV/1.0 (https://github.com/EchoMusicApp/Desktop)"
    private val cache = HashMap<String, Lyrics?>()
    private val stamp = Regex("\\[(\\d+):(\\d{1,2}(?:[.:]\\d+)?)]")

    suspend fun load(t: Track): Lyrics? {
        synchronized(cache) { if (cache.containsKey(t.id)) return cache[t.id] }
        val r = withContext(Dispatchers.IO) { runCatching { fetch(t) }.getOrNull() }
        // Solo se cachean aciertos; un fallo de red no debe quedar memorizado.
        if (r != null) synchronized(cache) { cache[t.id] = r }
        return r
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("User-Agent", UA)
        return try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun fetch(t: Track): Lyrics? {
        val title = t.title.replace(Regex("\\s*[(\\[].*?[)\\]]"), "").trim().ifEmpty { t.title }
        val q = buildString {
            append("https://lrclib.net/api/get?track_name=${enc(title)}&artist_name=${enc(t.artist)}")
            if (t.album.isNotEmpty()) append("&album_name=${enc(t.album)}")
            if (t.durationSec > 0) append("&duration=${t.durationSec}")
        }
        val direct = get(q)?.let { parseObj(JSONObject(it)) }
        if (direct != null) return direct
        val s = get("https://lrclib.net/api/search?q=${enc("$title ${t.artist}")}") ?: return null
        val arr = JSONArray(s)
        var plainFallback: Lyrics? = null
        for (i in 0 until arr.length()) {
            val l = parseObj(arr.getJSONObject(i)) ?: continue
            if (l.synced.isNotEmpty()) return l
            if (plainFallback == null) plainFallback = l
        }
        return plainFallback
    }

    private fun parseObj(o: JSONObject): Lyrics? {
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let { parseLrc(it) } ?: emptyList()
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (synced.isEmpty() && plain == null) return null
        return Lyrics(synced, plain, "LRCLIB")
    }

    fun parseLrc(text: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (raw in text.lines()) {
            val stamps = stamp.findAll(raw).toList()
            if (stamps.isEmpty()) continue
            val body = raw.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].replace(':', '.').toDouble()
                out += LyricLine((min * 60_000 + (sec * 1000).toLong()), body)
            }
        }
        return out.sortedBy { it.atMs }
    }

    /** Índice de la línea activa para una posición (o -1 si aún no empieza la primera). */
    fun indexAt(lines: List<LyricLine>, posMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].atMs <= posMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }
}
