package app.echomusic.tv.player

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.echomusic.tv.EchoApp
import app.echomusic.tv.connect.PeerState
import app.echomusic.tv.connect.tracks
import app.echomusic.tv.data.EpisodeEntity
import app.echomusic.tv.data.Peer
import app.echomusic.tv.data.SettingsStore
import app.echomusic.tv.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

data class PlayerUi(
    val track: Track? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: String = "off", // off | all | one
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val volume: Float = 1f,
    val output: Peer? = null,
)

fun MediaItem.toTrack(): Track {
    val m = mediaMetadata
    val ex = m.extras
    return Track(
        id = mediaId,
        title = m.title?.toString().orEmpty(),
        artist = m.artist?.toString().orEmpty(),
        album = m.albumTitle?.toString().orEmpty(),
        durationSec = ex?.getInt("dur") ?: 0,
        thumbnail = m.artworkUri?.toString().orEmpty(),
        uri = ex?.getString("uri"),
        isPodcast = ex?.getBoolean("pod") ?: false,
    )
}

fun Track.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putInt("dur", durationSec)
        putBoolean("pod", isPodcast)
        if (uri != null) putString("uri", uri)
    }
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri ?: "echo://yt/$id")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title).setArtist(artist).setAlbumTitle(album)
                .setArtworkUri(art(800).takeIf { it.isNotEmpty() }?.let(Uri::parse))
                .setExtras(extras)
                .build()
        )
        .build()
}

/**
 * Fachada única del reproductor. Reproduce en local con Media3 (MediaController ↔ PlaybackService) o,
 * si hay un dispositivo de salida Echo Connect, controla la reproducción del Desktop por /v1/control.
 */
class PlayerController(private val app: EchoApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mc: MediaController? = null
    private val local = MutableStateFlow(PlayerUi())
    private var queueCache: List<Track> = emptyList()

    val ui: StateFlow<PlayerUi> = combine(local, app.connect.remoteState, app.connect.outputPeer) { l, r, o ->
        if (o != null && r != null) r.toUi(o) else l.copy(output = o)
    }.stateIn(scope, SharingStarted.Eagerly, PlayerUi())

    private fun PeerState.toUi(o: Peer) = PlayerUi(
        track = current, playing = playing, positionMs = positionMs, durationMs = durationMs,
        shuffle = shuffle, repeat = repeat, queue = queue, index = index, volume = volume.toFloat(), output = o,
    )

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                queueCache = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toTrack() }
            }
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                player.currentMediaItem?.toTrack()?.let { t -> app.appScope.launch { app.repo.played(t) } }
            }
            refresh()
        }
    }

    fun connect() {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        f.addListener({
            try {
                val c = f.get()
                mc = c
                c.addListener(listener)
                scope.launch { c.volume = app.settings.current().volume }
                queueCache = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toTrack() }
                refresh()
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(app))
        scope.launch {
            var ticks = 0
            while (true) {
                delay(250)
                val c = mc ?: continue
                if (c.isPlaying) local.update { it.copy(positionMs = c.currentPosition.coerceAtLeast(0)) }
                // Progreso de podcasts: se guarda cada ~10 s para poder continuar y sincronizar con el Desktop.
                if (c.isPlaying && ++ticks % 40 == 0) {
                    val t = c.currentMediaItem?.toTrack()
                    if (t != null && t.isPodcast) {
                        val pos = c.currentPosition
                        val dur = c.duration.takeIf { it > 0 } ?: 0L
                        app.appScope.launch {
                            app.repo.mergeEpisode(
                                EpisodeEntity(t.id, pos, dur, dur > 0 && pos >= dur - 15_000, System.currentTimeMillis(), t.title, t.artist, t.thumbnail)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun refresh() {
        val p = mc ?: return
        val item = p.currentMediaItem
        val t = item?.toTrack()
        local.update {
            it.copy(
                track = t,
                playing = p.isPlaying,
                buffering = p.playbackState == Player.STATE_BUFFERING,
                positionMs = p.currentPosition.coerceAtLeast(0),
                durationMs = p.duration.takeIf { d -> d > 0 } ?: ((t?.durationSec ?: 0) * 1000L),
                shuffle = p.shuffleModeEnabled,
                repeat = when (p.repeatMode) { Player.REPEAT_MODE_ONE -> "one"; Player.REPEAT_MODE_ALL -> "all"; else -> "off" },
                queue = queueCache,
                index = p.currentMediaItemIndex.coerceAtLeast(0),
                volume = p.volume,
            )
        }
    }

    private val remote get() = app.connect.outputPeer.value

    private fun ctl(action: String, build: JSONObject.() -> Unit = {}) {
        app.connect.sendControl(JSONObject().put("action", action).apply(build))
    }

    // -------------------------------------------------------------- comandos de UI

    /** Reproduce una lista desde un índice. Con salida remota la envía al Desktop (handoff). */
    fun playTracks(list: List<Track>, start: Int = 0, shuffle: Boolean = false, startMs: Long = 0) {
        if (list.isEmpty()) return
        val idx = start.coerceIn(0, list.lastIndex)
        val r = remote
        if (r != null) {
            app.connect.handoffTo(r, list, idx, startMs)
            return
        }
        val c = mc ?: return
        c.shuffleModeEnabled = shuffle
        c.setMediaItems(list.map { it.toMediaItem() }, if (shuffle) (0 until list.size).random() else idx, startMs)
        c.prepare()
        c.play()
    }

    fun togglePlay() {
        if (remote != null) { ctl("toggle"); return }
        val c = mc ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun play() { if (remote != null) ctl("play") else mc?.play() }
    fun pause() { if (remote != null) ctl("pause") else mc?.pause() }

    fun next() { if (remote != null) ctl("next") else mc?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() } }
    fun previous() {
        if (remote != null) { ctl("previous"); return }
        mc?.let { if (it.currentPosition > 4000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() }
    }

    fun seekTo(ms: Long) {
        val m = ms.coerceAtLeast(0)
        if (remote != null) ctl("seek") { put("positionMs", m) } else mc?.seekTo(m)
    }

    fun seekRelative(deltaMs: Long) {
        val u = ui.value
        val max = if (u.durationMs > 0) u.durationMs else Long.MAX_VALUE
        seekTo((u.positionMs + deltaMs).coerceIn(0, max))
    }

    fun setVolume(v: Float) {
        val x = v.coerceIn(0f, 1f)
        if (remote != null) { ctl("volume") { put("volume", x.toDouble()) }; return }
        mc?.volume = x
        local.update { it.copy(volume = x) }
        app.appScope.launch { app.settings.set(SettingsStore.K.volume, x) }
    }

    fun toggleShuffle() {
        val on = !ui.value.shuffle
        if (remote != null) ctl("shuffle") { put("shuffle", on) } else mc?.shuffleModeEnabled = on
    }

    fun cycleRepeat() {
        val next = when (ui.value.repeat) { "off" -> "all"; "all" -> "one"; else -> "off" }
        if (remote != null) { ctl("repeat") { put("repeat", next) }; return }
        mc?.repeatMode = when (next) { "one" -> Player.REPEAT_MODE_ONE; "all" -> Player.REPEAT_MODE_ALL; else -> Player.REPEAT_MODE_OFF }
    }

    fun playIndex(i: Int) {
        if (remote != null) { ctl("play_index") { put("index", i) }; return }
        mc?.let { it.seekToDefaultPosition(i); it.play() }
    }

    fun enqueue(t: Track) {
        if (remote != null) { ctl("queue_add") { put("item", app.echoDto(t)) }; return }
        val c = mc ?: return
        if (c.mediaItemCount == 0) playTracks(listOf(t)) else c.addMediaItem(t.toMediaItem())
    }

    fun playNext(t: Track) {
        if (remote != null) { enqueue(t); return }
        val c = mc ?: return
        if (c.mediaItemCount == 0) playTracks(listOf(t)) else c.addMediaItem(c.currentMediaItemIndex + 1, t.toMediaItem())
    }

    fun removeFromQueue(i: Int) {
        if (remote != null) return
        mc?.removeMediaItem(i)
    }

    // -------------------------------------------------------------- lado servidor Echo Connect

    private fun <T> main(block: () -> T): T =
        if (Looper.myLooper() == Looper.getMainLooper()) block() else runBlocking(Dispatchers.Main.immediate) { block() }

    /** Estado local que se publica en GET /v1/state (sin archivos locales: no existen en el otro equipo). */
    fun localState(id: String, name: String): PeerState = main {
        val u = local.value
        val remoteQueue = u.queue.filter { !it.isLocal }
        val cur = u.track?.takeIf { !it.isLocal }
        PeerState(
            deviceId = id, deviceName = name, platform = "android",
            playing = u.playing, volume = u.volume.toDouble(), positionMs = u.positionMs, durationMs = u.durationMs,
            shuffle = u.shuffle, repeat = u.repeat, current = cur, queue = remoteQueue,
            index = remoteQueue.indexOfFirst { it.id == cur?.id }.coerceAtLeast(0),
            source = "tv", updatedAt = System.currentTimeMillis(),
        )
    }

    fun applyControl(cmd: JSONObject, id: String, name: String): PeerState {
        main {
            val c = mc
            if (c != null) when (cmd.optString("action")) {
                "play" -> c.play()
                "pause" -> c.pause()
                "toggle" -> if (c.isPlaying) c.pause() else c.play()
                "next" -> if (c.hasNextMediaItem()) c.seekToNextMediaItem()
                "previous" -> if (c.currentPosition > 4000 || !c.hasPreviousMediaItem()) c.seekTo(0) else c.seekToPreviousMediaItem()
                "seek" -> c.seekTo(cmd.optLong("positionMs"))
                "volume" -> {
                    var v = cmd.optDouble("volume", 1.0)
                    if (v > 1.0) v /= 100.0
                    c.volume = v.toFloat().coerceIn(0f, 1f)
                }
                "shuffle" -> if (cmd.has("shuffle")) c.shuffleModeEnabled = cmd.optBoolean("shuffle")
                "repeat" -> c.repeatMode = when (cmd.optString("repeat")) {
                    "one" -> Player.REPEAT_MODE_ONE; "all" -> Player.REPEAT_MODE_ALL; else -> Player.REPEAT_MODE_OFF
                }
                "play_index" -> {
                    // El índice del Desktop se refiere a la cola publicada (sin archivos locales).
                    val target = localState(id, name).queue.getOrNull(cmd.optInt("index"))
                    val real = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == target?.id }
                    if (real != null) { c.seekToDefaultPosition(real); c.play() }
                }
                "queue_add" -> cmd.optJSONObject("item")?.let { o ->
                    val t = app.echoTrack(o)
                    if (t.id.isNotBlank()) c.addMediaItem(t.toMediaItem())
                }
            }
            refresh()
        }
        return localState(id, name)
    }

    fun applyHandoff(body: JSONObject, id: String, name: String): PeerState {
        val items = body.optJSONArray("items").tracks()
        main {
            val c = mc
            if (c != null && items.isNotEmpty()) {
                val idx = body.optInt("index").coerceIn(0, items.lastIndex)
                c.setMediaItems(items.map { it.toMediaItem() }, idx, body.optLong("positionMs"))
                c.prepare()
                if (body.optBoolean("playImmediately", true)) c.play()
                // La TV pasa a ser el dispositivo activo.
                app.connect.outputPeer.value = null
            }
            refresh()
        }
        return localState(id, name)
    }

    /** Carga localmente la cola/posición de un estado remoto (acción «Traer aquí»). */
    fun loadRemoteQueue(st: PeerState) {
        scope.launch {
            val c = mc ?: return@launch
            c.setMediaItems(st.queue.map { it.toMediaItem() }, st.index.coerceIn(0, st.queue.lastIndex), st.positionMs)
            c.shuffleModeEnabled = st.shuffle
            c.prepare()
            c.play()
        }
    }
}
