package app.echomusic.tv.connect

import app.echomusic.tv.EchoApp
import app.echomusic.tv.data.EpisodeEntity
import app.echomusic.tv.data.Peer
import app.echomusic.tv.data.Settings
import app.echomusic.tv.data.SettingsStore
import app.echomusic.tv.data.Track
import app.echomusic.tv.data.toTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface PairUi {
    /** La TV inició el emparejamiento: muestra el código y el Desktop lo escribe. */
    data class ShowCode(val peer: Peer, val code: String, val expiresAt: Long) : PairUi

    /** El Desktop inició el emparejamiento: el usuario escribe en la TV el código que muestra el Desktop. */
    data class EnterCode(val peer: Peer, val expiresAt: Long, val error: String? = null, val busy: Boolean = false) : PairUi
}

/**
 * Implementación del lado Android de Echo Connect siguiendo exactamente internal/lansync/server.go
 * del Desktop: mDNS `_echomusic._tcp.`, API HTTP/JSON en el puerto 45870 y emparejamiento por código de 6 dígitos.
 */
class ConnectManager(private val app: EchoApp) {
    companion object {
        const val FAV_ID = "echo-tv-favorites"
        const val FAV_TITLE = "Favoritos (Echo Music TV)"
        private const val PORT = 45870
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings: SettingsStore get() = app.settings
    private val rnd = SecureRandom()

    val peers = MutableStateFlow<List<Peer>>(emptyList())
    val status = MutableStateFlow("Buscando dispositivos…")
    val log = MutableStateFlow<List<String>>(emptyList())
    val pairUi = MutableStateFlow<PairUi?>(null)
    val outputPeer = MutableStateFlow<Peer?>(null)
    val remoteState = MutableStateFlow<PeerState?>(null)
    val port = MutableStateFlow(0)
    val ip = MutableStateFlow<String?>(null)
    val syncing = MutableStateFlow(false)

    val paired: StateFlow<Settings?> = settings.flow.stateIn(scope, SharingStarted.Eagerly, null)

    lateinit var player: app.echomusic.tv.player.PlayerController

    private var http: MiniHttp? = null
    private var nsd: Nsd? = null
    private var deviceId = ""
    private var deviceName = ""

    private var pairJob: Job? = null
    @Volatile private var pendingCode: String? = null
    @Volatile private var pendingPeer: Peer? = null
    @Volatile private var pendingExp = 0L

    fun start() {
        scope.launch {
            deviceId = settings.deviceId()
            deviceName = settings.current().deviceName
            val srv = MiniHttp(PORT, ::handle)
            port.value = srv.start()
            http = srv
            ip.value = localIpv4()
            nsd = Nsd(app, deviceId, deviceName) { list ->
                peers.value = list
                status.value = if (list.isEmpty()) "Buscando dispositivos…" else "${list.size} dispositivo(s) en la red"
            }.also { it.start(port.value) }
            launch { periodicSync() }
            launch { pollRemote() }
        }
    }

    fun stop() {
        nsd?.stop(); http?.stop()
    }

    // ------------------------------------------------------------------ utilidades

    private fun addLog(msg: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        log.value = (listOf("[$stamp] $msg") + log.value).take(20)
    }

    private fun request(method: String, url: String, body: JSONObject?, timeoutMs: Int = 5000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val text = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code >= 400) throw IOException("HTTP $code")
            return text
        } finally {
            c.disconnect()
        }
    }

    private fun randomCode() = (100000 + rnd.nextInt(900000)).toString()
    private fun randomToken() = ByteArray(16).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun pairedPeer(): Peer? {
        val s = paired.value ?: return null
        if (s.pairedId.isEmpty()) return null
        return peers.value.firstOrNull { it.id == s.pairedId }
            ?: if (s.pairedHost.isNotEmpty() && s.pairedPort > 0) Peer(s.pairedId, s.pairedName, "desktop", s.pairedHost, s.pairedPort) else null
    }

    private fun authorized(ip: String): Boolean {
        val s = paired.value ?: return false
        if (s.pairedId.isEmpty()) return false
        if (ip == "127.0.0.1" || ip == "::1") return true
        return ip == s.pairedHost || peers.value.any { it.id == s.pairedId && it.host == ip }
    }

    // ------------------------------------------------------------------ servidor

    private fun json(o: JSONObject) = HttpRes(200, o.toString())

    private fun handle(r: HttpReq): HttpRes {
        val auth = authorized(r.remoteIp)
        return when (r.path) {
            "/v1/state" -> {
                if (r.method != "GET") return HttpRes(405, "{}")
                if (auth) json(player.localState(deviceId, deviceName).toJson())
                else json(PeerState(deviceId = deviceId, deviceName = deviceName, platform = "android", updatedAt = System.currentTimeMillis()).toJson())
            }
            "/v1/pair/start" -> {
                if (r.method != "POST") return HttpRes(405, "{}")
                onPairStart(JSONObject(r.body), r.remoteIp)
                json(JSONObject().put("ok", true))
            }
            "/v1/pair/verify" -> {
                if (r.method != "POST") return HttpRes(405, "{}")
                json(onPairVerify(JSONObject(r.body)))
            }
            "/v1/pair/unpair" -> {
                if (r.method != "POST") return HttpRes(405, "{}")
                if (auth) scope.launch { unpairLocal("Desemparejado por el otro dispositivo") }
                json(JSONObject().put("ok", true))
            }
            "/v1/control", "/v1/handoff", "/v1/episodes/sync", "/v1/sync" -> {
                if (r.method != "POST") return HttpRes(405, "{}")
                if (!auth) return HttpRes(403, "{\"error\":\"not paired\"}")
                val body = JSONObject(r.body)
                when (r.path) {
                    "/v1/control" -> json(player.applyControl(body, deviceId, deviceName).toJson())
                    "/v1/handoff" -> json(player.applyHandoff(body, deviceId, deviceName).toJson())
                    "/v1/episodes/sync" -> {
                        val incoming = EpisodeDto.list(body.optJSONArray("episodes"))
                        val merged = runBlocking {
                            incoming.forEach { app.repo.mergeEpisode(it.toEntity()) }
                            localEpisodes()
                        }
                        json(JSONObject().put("episodes", JSONArray().also { a -> merged.forEach { a.put(it.toJson()) } }))
                    }
                    else -> {
                        val b = SyncBundle.from(body)
                        val (n, reply) = runBlocking { applyBundle(b) to buildBundle() }
                        addLog("Sync recibida de ${b.senderName.ifEmpty { "Desktop" }}: $n playlists")
                        json(reply.toJson())
                    }
                }
            }
            else -> HttpRes(404, "{}")
        }
    }

    // ------------------------------------------------------------------ emparejamiento

    private fun onPairStart(b: JSONObject, remoteIp: String) {
        val id = b.optString("deviceId")
        val known = peers.value.firstOrNull { it.id == id }
        val peer = known ?: Peer(
            id, b.optString("deviceName").ifEmpty { "Desktop" }, b.optString("platform").ifEmpty { "desktop" },
            b.optString("host").ifEmpty { remoteIp }, b.optInt("port"),
        )
        val exp = b.optLong("expiresAtMs").takeIf { it > 0 } ?: (System.currentTimeMillis() + 60_000)
        cancelPairing(keepUi = true)
        pairUi.value = PairUi.EnterCode(peer, exp)
    }

    private fun onPairVerify(req: JSONObject): JSONObject {
        val code = pendingCode
        val peer = pendingPeer
        if (code == null || peer == null || System.currentTimeMillis() > pendingExp)
            return JSONObject().put("ok", false).put("error", "Código caducado. Mira el nuevo código en la TV.")
        if (req.optString("code").trim() != code)
            return JSONObject().put("ok", false).put("error", "Código de 6 dígitos incorrecto.")
        val token = randomToken()
        val id = req.optString("deviceId").ifEmpty { peer.id }
        val name = req.optString("deviceName").ifEmpty { peer.name }
        scope.launch {
            settings.savePairing(id, name, peer.host, peer.port, token)
            cancelPairing()
            addLog("Emparejado con $name")
            status.value = "Emparejado con $name"
            syncNow()
        }
        return JSONObject().put("ok", true).put("pairToken", token)
    }

    /** La TV muestra un código y avisa al Desktop (POST /v1/pair/start); el Desktop lo introduce. */
    fun startPairing(peer: Peer) {
        cancelPairing()
        pairJob = scope.launch {
            while (isActive) {
                val code = randomCode()
                val exp = System.currentTimeMillis() + 60_000
                pendingCode = code; pendingPeer = peer; pendingExp = exp
                pairUi.value = PairUi.ShowCode(peer, code, exp)
                try {
                    request(
                        "POST", peer.baseUrl + "/v1/pair/start",
                        JSONObject()
                            .put("deviceId", deviceId).put("deviceName", deviceName).put("platform", "android")
                            .put("host", ip.value ?: "").put("port", port.value).put("expiresAtMs", exp),
                    )
                } catch (e: Exception) {
                    pairUi.value = null
                    status.value = "No se pudo contactar con ${peer.name}: ${e.message}"
                    addLog("Error al iniciar emparejamiento: ${e.message}")
                    break
                }
                delay(60_000)
            }
        }
    }

    fun cancelPairing(keepUi: Boolean = false) {
        pairJob?.cancel(); pairJob = null
        pendingCode = null; pendingPeer = null
        if (!keepUi) pairUi.value = null
    }

    /** El usuario escribió en la TV el código que muestra el Desktop. */
    fun submitCode(code: String) {
        val ui = pairUi.value as? PairUi.EnterCode ?: return
        if (ui.busy) return
        if (code.length != 6) { pairUi.value = ui.copy(error = "Escribe los 6 dígitos"); return }
        pairUi.value = ui.copy(busy = true, error = null)
        scope.launch {
            try {
                val res = JSONObject(
                    request(
                        "POST", ui.peer.baseUrl + "/v1/pair/verify",
                        JSONObject().put("deviceId", deviceId).put("deviceName", deviceName).put("code", code),
                    )
                )
                if (res.optBoolean("ok")) {
                    settings.savePairing(ui.peer.id, ui.peer.name, ui.peer.host, ui.peer.port, res.optString("pairToken"))
                    pairUi.value = null
                    addLog("Emparejado con ${ui.peer.name}")
                    status.value = "Emparejado con ${ui.peer.name}"
                    syncNow()
                } else {
                    pairUi.value = ui.copy(busy = false, error = res.optString("error").ifEmpty { "Código inválido o caducado" })
                }
            } catch (e: Exception) {
                pairUi.value = ui.copy(busy = false, error = "No se pudo contactar: ${e.message}")
            }
        }
    }

    fun unpair() {
        scope.launch {
            val p = pairedPeer()
            if (p != null) runCatching {
                request("POST", p.baseUrl + "/v1/pair/unpair", JSONObject().put("deviceId", deviceId), 3000)
            }
            unpairLocal("Desemparejado de ${p?.name ?: "dispositivo"}")
        }
    }

    private suspend fun unpairLocal(msg: String) {
        settings.clearPairing()
        outputPeer.value = null
        addLog(msg)
        status.value = msg
    }

    /** Conexión manual por IP cuando mDNS no funciona (redes con aislamiento de clientes, etc.). */
    fun addManual(host: String, onResult: (String) -> Unit) {
        scope.launch {
            val h = host.trim()
            for (p in intArrayOf(45871, 45870)) {
                try {
                    val st = PeerState.from(JSONObject(request("GET", "http://$h:$p/v1/state", null, 2500)))
                    if (st.deviceId.isNotEmpty() && st.deviceId != deviceId) {
                        val peer = Peer(st.deviceId, st.deviceName.ifEmpty { h }, st.platform.ifEmpty { "desktop" }, h, p)
                        peers.value = (peers.value.filter { it.id != peer.id } + peer)
                        onResult("Encontrado: ${peer.name}")
                        return@launch
                    }
                } catch (_: Exception) {
                }
            }
            onResult("No se encontró Echo Music en $h")
        }
    }

    // ------------------------------------------------------------------ sincronización

    private suspend fun localEpisodes(): List<EpisodeDto> =
        app.repo.dao.episodesOnce().map { EpisodeDto(it.videoId, it.positionMs, it.durationMs, it.finished, it.updatedAt, it.title, it.show, it.thumbnail) }

    private fun EpisodeDto.toEntity() = EpisodeEntity(videoId, positionMs, durationMs, finished, updatedAt, title, show, thumbnail)

    private suspend fun buildBundle(): SyncBundle {
        val dao = app.repo.dao
        val local = dao.playlistsOnce().filter { !it.isSpotify }.map { p ->
            PlaylistDto(p.syncId, p.title, p.thumbnail, false, p.updatedAt, dao.playlistTracksOnce(p.syncId).map { it.toTrack() }.filter { !it.isLocal })
        }.toMutableList()
        // Los favoritos de la TV viajan como una playlist local más (el protocolo no tiene campo de favoritos).
        val fav = dao.favoritesRemote().map { it.toTrack() }
        if (fav.isNotEmpty()) local += PlaylistDto(FAV_ID, FAV_TITLE, fav.first().thumbnail, false, System.currentTimeMillis(), fav)
        return SyncBundle(deviceId, deviceName, System.currentTimeMillis(), local, emptyList(), localEpisodes())
    }

    private suspend fun applyBundle(b: SyncBundle): Int {
        var n = 0
        for (p in b.localPlaylists + b.spotifyPlaylists) {
            if (p.syncId == FAV_ID || p.title == FAV_TITLE) continue
            app.repo.mergeIncomingPlaylist(p.syncId, p.title, p.thumbnail, p.isSpotify, p.updatedAtMs, p.tracks)
            n++
        }
        b.episodes.forEach { app.repo.mergeEpisode(it.toEntity()) }
        return n
    }

    fun syncNow() {
        scope.launch {
            val peer = pairedPeer() ?: run { addLog("Sin dispositivo emparejado"); return@launch }
            if (syncing.value) return@launch
            syncing.value = true
            try {
                val reply = SyncBundle.from(JSONObject(request("POST", peer.baseUrl + "/v1/sync", buildBundle().toJson(), 15000)))
                val n = applyBundle(reply)
                settings.set(SettingsStore.K.lastSyncAt, System.currentTimeMillis())
                addLog("Sincronizado con ${peer.name}: $n playlists, ${reply.episodes.size} episodios")
                status.value = "Última sincronización correcta"
            } catch (e: Exception) {
                addLog("Falló la sincronización: ${e.message}")
                status.value = "Falló la sincronización: ${e.message}"
            } finally {
                syncing.value = false
            }
        }
    }

    private suspend fun periodicSync() {
        while (true) {
            delay(5 * 60_000L)
            if (pairedPeer() != null) syncNow()
        }
    }

    // ------------------------------------------------------------------ control remoto

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun pollRemote() {
        outputPeer.collectLatest { p ->
            if (p == null) {
                remoteState.value = null
            } else {
                var fails = 0
                while (true) {
                    try {
                        remoteState.value = PeerState.from(JSONObject(request("GET", p.baseUrl + "/v1/state", null, 2500)))
                        fails = 0
                    } catch (e: Exception) {
                        if (++fails >= 4) {
                            addLog("Se perdió la conexión con ${p.name}")
                            outputPeer.value = null
                            break
                        }
                    }
                    delay(1000)
                }
            }
        }
    }

    fun sendControl(cmd: JSONObject) {
        val p = outputPeer.value ?: return
        scope.launch {
            try {
                remoteState.value = PeerState.from(JSONObject(request("POST", p.baseUrl + "/v1/control", cmd, 3000)))
            } catch (e: Exception) {
                addLog("Control remoto falló: ${e.message}")
            }
        }
    }

    /** Mueve la reproducción a un dispositivo emparejado (cola + posición exacta, POST /v1/handoff). */
    fun handoffTo(peer: Peer, items: List<Track>, index: Int, positionMs: Long, onDone: (Boolean) -> Unit = {}) {
        scope.launch {
            val remote = items.filter { !it.isLocal }
            if (remote.isEmpty()) { addLog("La cola solo tiene archivos locales; no se puede enviar"); onDone(false); return@launch }
            val adj = items.take(index).count { !it.isLocal }.coerceAtMost(remote.size - 1)
            try {
                val payload = JSONObject()
                    .put("items", JSONArray().also { a -> remote.forEach { a.put(it.toDto()) } })
                    .put("index", adj).put("positionMs", positionMs).put("source", "tv").put("playImmediately", true)
                remoteState.value = PeerState.from(JSONObject(request("POST", peer.baseUrl + "/v1/handoff", payload, 8000)))
                outputPeer.value = peer
                addLog("Reproducción movida a ${peer.name}")
                onDone(true)
            } catch (e: Exception) {
                addLog("Handoff falló: ${e.message}")
                onDone(false)
            }
        }
    }

    /** Trae aquí la reproducción que está en el otro dispositivo. */
    fun pullHere(onDone: (Boolean) -> Unit = {}) {
        val p = outputPeer.value
        scope.launch {
            if (p == null) { onDone(false); return@launch }
            try {
                val st = PeerState.from(JSONObject(request("GET", p.baseUrl + "/v1/state", null, 3000)))
                request("POST", p.baseUrl + "/v1/control", JSONObject().put("action", "pause"), 3000)
                outputPeer.value = null
                if (st.queue.isNotEmpty()) player.loadRemoteQueue(st)
                addLog("Reproducción traída desde ${p.name}")
                onDone(true)
            } catch (e: Exception) {
                addLog("No se pudo traer la reproducción: ${e.message}")
                onDone(false)
            }
        }
    }
}
