package app.echomusic.tv.data

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

private val Context.echoStore by preferencesDataStore("echo_settings")

data class Settings(
    val deviceName: String,
    val pairedId: String,
    val pairedName: String,
    val pairedHost: String,
    val pairedPort: Int,
    val pairToken: String,
    val eqOn: Boolean,
    val eqBands: List<Float>,
    val eqPreset: String,
    val visualizer: Boolean,
    val volume: Float,
    val lastSyncAt: Long,
)

class SettingsStore(private val ctx: Context) {
    object K {
        val deviceId = stringPreferencesKey("deviceId")
        val deviceName = stringPreferencesKey("deviceName")
        val pairedId = stringPreferencesKey("pairedId")
        val pairedName = stringPreferencesKey("pairedName")
        val pairedHost = stringPreferencesKey("pairedHost")
        val pairedPort = intPreferencesKey("pairedPort")
        val pairToken = stringPreferencesKey("pairToken")
        val eqOn = booleanPreferencesKey("eqOn")
        val eqBands = stringPreferencesKey("eqBands")
        val eqPreset = stringPreferencesKey("eqPreset")
        val visualizer = booleanPreferencesKey("visualizer")
        val volume = floatPreferencesKey("volume")
        val lastSyncAt = longPreferencesKey("lastSyncAt")
    }

    private val store get() = ctx.echoStore

    val flow: Flow<Settings> = store.data.map { p ->
        Settings(
            deviceName = p[K.deviceName] ?: defaultName(),
            pairedId = p[K.pairedId] ?: "",
            pairedName = p[K.pairedName] ?: "",
            pairedHost = p[K.pairedHost] ?: "",
            pairedPort = p[K.pairedPort] ?: 0,
            pairToken = p[K.pairToken] ?: "",
            eqOn = p[K.eqOn] ?: false,
            eqBands = parseBands(p[K.eqBands]),
            eqPreset = p[K.eqPreset] ?: "Flat",
            visualizer = p[K.visualizer] ?: true,
            volume = p[K.volume] ?: 1f,
            lastSyncAt = p[K.lastSyncAt] ?: 0L,
        )
    }

    suspend fun current(): Settings = flow.first()

    suspend fun deviceId(): String {
        val existing = store.data.first()[K.deviceId]
        if (!existing.isNullOrEmpty()) return existing
        val b = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val id = b.joinToString("") { "%02x".format(it) }
        store.edit { it[K.deviceId] = id }
        return id
    }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }

    suspend fun setBands(bands: List<Float>) {
        store.edit { it[K.eqBands] = bands.joinToString(",") }
    }

    suspend fun savePairing(id: String, name: String, host: String, port: Int, token: String) {
        store.edit {
            it[K.pairedId] = id
            it[K.pairedName] = name
            it[K.pairedHost] = host
            it[K.pairedPort] = port
            it[K.pairToken] = token
        }
    }

    suspend fun clearPairing() {
        store.edit {
            it.remove(K.pairedId); it.remove(K.pairedName); it.remove(K.pairedHost)
            it.remove(K.pairedPort); it.remove(K.pairToken)
        }
    }

    private fun defaultName() = "Echo Music TV (${Build.MODEL})"

    private fun parseBands(raw: String?): List<Float> {
        val l = raw?.split(",")?.mapNotNull { it.toFloatOrNull() } ?: emptyList()
        return if (l.size == 10) l else List(10) { 0f }
    }
}
