package app.echomusic.tv

import android.app.Application
import androidx.room.Room
import app.echomusic.tv.connect.ConnectManager
import app.echomusic.tv.connect.toDto
import app.echomusic.tv.connect.toTrack
import app.echomusic.tv.data.EchoDb
import app.echomusic.tv.data.Repo
import app.echomusic.tv.data.SettingsStore
import app.echomusic.tv.data.Track
import app.echomusic.tv.player.EqualizerManager
import app.echomusic.tv.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

class EchoApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var settings: SettingsStore
    lateinit var repo: Repo
    lateinit var connect: ConnectManager
    lateinit var player: PlayerController

    fun echoDto(t: Track): JSONObject = t.toDto()
    fun echoTrack(o: JSONObject): Track = o.toTrack()

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        repo = Repo(Room.databaseBuilder(this, EchoDb::class.java, "echo_tv.db").build())
        connect = ConnectManager(this)
        player = PlayerController(this)
        connect.player = player

        player.connect()
        connect.start()

        // El ecualizador sigue siempre a los ajustes persistidos.
        appScope.launch {
            settings.flow.collect { EqualizerManager.update(it.eqOn, it.eqBands) }
        }
    }
}
