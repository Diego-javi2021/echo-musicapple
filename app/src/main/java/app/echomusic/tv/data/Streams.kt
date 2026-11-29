package app.echomusic.tv.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

private const val UA = "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"

private class OkDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val data = request.dataToSend()
        val method = request.httpMethod()
        val body = when {
            data != null -> data.toRequestBody(null)
            method == "POST" || method == "PUT" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        val b = okhttp3.Request.Builder().url(request.url()).method(method, body)
        b.header("User-Agent", UA)
        for ((k, values) in request.headers()) {
            b.removeHeader(k)
            for (v in values) b.addHeader(k, v)
        }
        client.newCall(b.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string(), r.request.url.toString())
        }
    }
}

/**
 * Búsqueda y resolución de audio de YouTube Music mediante NewPipeExtractor (GPL-3.0).
 * Toda la red corre fuera del hilo principal.
 */
object Streams {
    private var ready = false
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private data class Cached(val url: String, val at: Long)
    private val urlCache = HashMap<String, Cached>()
    private val searchCache = HashMap<String, Pair<Long, List<Track>>>()

    @Synchronized
    private fun init() {
        if (!ready) {
            NewPipe.init(OkDownloader(http), Localization("es", "EC"))
            ready = true
        }
    }

    private fun videoId(url: String): String =
        Uri.parse(url).getQueryParameter("v") ?: url.substringAfterLast('/').substringBefore('?')

    /** URL de audio directa para ExoPlayer. Bloqueante: se llama desde el hilo de carga de Media3. */
    fun audioUrl(videoId: String): String {
        synchronized(urlCache) {
            urlCache[videoId]?.let { if (System.currentTimeMillis() - it.at < 45 * 60_000) return it.url }
        }
        init()
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val best = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
            .maxByOrNull { it.averageBitrate }
            ?: throw java.io.IOException("Sin stream de audio para $videoId")
        val url = best.content
        synchronized(urlCache) { urlCache[videoId] = Cached(url, System.currentTimeMillis()) }
        return url
    }

    /** Canciones de YouTube Music para una consulta (cache de 10 min). */
    suspend fun searchSongs(query: String): List<Track> = search(query, YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, false)

    /** Vídeos largos (episodios de podcast). */
    suspend fun searchEpisodes(query: String): List<Track> = search(query, YoutubeSearchQueryHandlerFactory.VIDEOS, true)

    private suspend fun search(query: String, filter: String, podcast: Boolean): List<Track> = withContext(Dispatchers.IO) {
        val key = "$filter|$query"
        synchronized(searchCache) {
            searchCache[key]?.let { if (System.currentTimeMillis() - it.first < 10 * 60_000) return@withContext it.second }
        }
        init()
        val svc = ServiceList.YouTube
        val h = svc.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(svc, h)
        val out = info.relatedItems.filterIsInstance<StreamInfoItem>().map {
            Track(
                id = videoId(it.url),
                title = it.name,
                artist = it.uploaderName.orEmpty().removeSuffix(" - Topic"),
                durationSec = it.duration.toInt().coerceAtLeast(0),
                thumbnail = it.thumbnails.maxByOrNull { img -> img.width * img.height }?.url ?: "",
                isPodcast = podcast,
            )
        }.filter { it.id.isNotBlank() }
        synchronized(searchCache) { searchCache[key] = System.currentTimeMillis() to out }
        out
    }
}
