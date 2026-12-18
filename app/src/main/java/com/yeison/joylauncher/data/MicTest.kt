package com.yeison.joylauncher.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Pruebas del micrófono de la pantalla. */
object MicTest {
    /** Las "entradas" de micrófono que puede tener el equipo. En pantallas de carro no siempre es la misma que en un celular. */
    val SOURCES = listOf(
        MediaRecorder.AudioSource.VOICE_RECOGNITION to "Reconocimiento de voz",
        MediaRecorder.AudioSource.MIC to "Micrófono principal",
        MediaRecorder.AudioSource.VOICE_COMMUNICATION to "Manos libres (con eco)",
        MediaRecorder.AudioSource.CAMCORDER to "Video",
        MediaRecorder.AudioSource.UNPROCESSED to "Sin procesar",
        MediaRecorder.AudioSource.DEFAULT to "Predeterminado",
    )

    fun nameOf(src: Int) = SOURCES.firstOrNull { it.first == src }?.second ?: "Automático"

    @SuppressLint("MissingPermission")
    private fun measure(src: Int, ms: Long): Int? {
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching { AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096) * 2) }.getOrNull() ?: return null
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        val buf = ShortArray(1600)
        var peak = 0
        try {
            rec.startRecording()
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                // Volumen típico del pedacito (no un golpe suelto)
                var sum = 0L
                for (i in 0 until n) sum += abs(buf[i].toInt())
                peak = maxOf(peak, (sum / n).toInt())
            }
        } catch (_: Exception) { return null }
        finally { runCatching { rec.stop() }; rec.release() }
        return peak
    }

    /** Volumen que llega por la entrada normal (0 = silencio). */
    suspend fun peakLevel(seconds: Int = 3): Result<Int> = withContext(Dispatchers.IO) {
        runCatching { measure(MediaRecorder.AudioSource.VOICE_RECOGNITION, seconds * 1000L) ?: error("el micrófono no se pudo abrir") }
    }

    /** Prueba cada entrada mientras hablas y devuelve (entrada, volumen), de mejor a peor. */
    suspend fun scan(msEach: Long = 1800, onStep: (String) -> Unit): List<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        SOURCES.mapNotNull { (src, name) ->
            withContext(Dispatchers.Main) { onStep(name) }
            measure(src, msEach)?.let { src to it }
        }.sortedByDescending { it.second }
    }
}
