package app.echomusic.tv.player

import android.media.audiofx.Equalizer
import kotlin.math.ln

/**
 * Ecualizador de 10 bandas (31 Hz – 16 kHz, los mismos preajustes que Echo Music Desktop) aplicado
 * con android.media.audiofx.Equalizer sobre la sesión de audio de ExoPlayer.
 *
 * Los equipos Android suelen exponer solo 5 bandas físicas; las 10 ganancias se interpolan
 * (escala logarítmica de frecuencia) sobre las bandas reales del dispositivo.
 */
object EqualizerManager {
    val FREQS = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    val LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    const val RANGE_DB = 12f

    val PRESETS: List<Pair<String, List<Float>>> = listOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Bass Boost" to listOf(7.5f, 7f, 5.5f, 3.5f, 1f, 0f, 0f, 0f, 0f, 0f),
        "Treble Boost" to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2.5f, 4f, 5.5f, 7f),
        "Rock" to listOf(5.5f, 4.5f, 3.5f, 1.5f, -1.5f, -1.5f, 1.5f, 4f, 5f, 5.5f),
        "Pop" to listOf(-1.5f, -1f, 0f, 2f, 4f, 4f, 2.5f, 0f, -1f, -1.5f),
        "Classical" to listOf(4f, 3f, 2f, 0f, -1f, -1f, 0f, 2f, 3f, 4f),
        "Electronic" to listOf(6f, 5.5f, 2f, 0f, -2f, -1f, 0f, 2f, 4f, 5.5f),
        "Vocal" to listOf(-2f, -1.5f, 0f, 2.5f, 4.5f, 4.5f, 3f, 1.5f, 0f, -1f),
        "Acoustic" to listOf(4f, 3.5f, 2f, 1f, 1.5f, 1.5f, 2.5f, 3f, 3.5f, 3f),
        "Jazz" to listOf(4f, 3f, 1.5f, 2f, -1.5f, -1.5f, 0f, 1.5f, 3f, 4f),
    )

    private var eq: Equalizer? = null
    private var sessionId = 0
    private var enabled = false
    private var gains = List(10) { 0f }

    /** Nº de bandas físicas del dispositivo (0 si el efecto no está disponible). */
    @Volatile var deviceBands: Int = 0
        private set

    @Synchronized
    fun update(on: Boolean, bands: List<Float>) {
        enabled = on
        gains = if (bands.size == 10) bands else List(10) { 0f }
        apply()
    }

    @Synchronized
    fun attach(session: Int) {
        if (session <= 0) return
        if (session == sessionId && eq != null) { apply(); return }
        releaseEffect()
        sessionId = session
        try {
            eq = Equalizer(0, session)
            deviceBands = eq?.numberOfBands?.toInt() ?: 0
        } catch (e: Exception) {
            eq = null
            deviceBands = 0
        }
        apply()
    }

    @Synchronized
    fun release() {
        releaseEffect()
        sessionId = 0
    }

    private fun releaseEffect() {
        try { eq?.release() } catch (_: Exception) {}
        eq = null
    }

    private fun gainAt(freq: Double): Double {
        if (freq <= FREQS.first()) return gains.first().toDouble()
        if (freq >= FREQS.last()) return gains.last().toDouble()
        for (i in 0 until FREQS.size - 1) {
            if (freq <= FREQS[i + 1]) {
                val t = (ln(freq) - ln(FREQS[i])) / (ln(FREQS[i + 1]) - ln(FREQS[i]))
                return gains[i] + (gains[i + 1] - gains[i]) * t
            }
        }
        return 0.0
    }

    private fun apply() {
        val e = eq ?: return
        try {
            val range = e.bandLevelRange
            val min = range[0].toInt()
            val max = range[1].toInt()
            for (b in 0 until e.numberOfBands) {
                val centerHz = e.getCenterFreq(b.toShort()) / 1000.0
                val mb = (gainAt(centerHz) * 100).toInt().coerceIn(min, max)
                e.setBandLevel(b.toShort(), mb.toShort())
            }
            e.enabled = enabled
        } catch (_: Exception) {
        }
    }
}
