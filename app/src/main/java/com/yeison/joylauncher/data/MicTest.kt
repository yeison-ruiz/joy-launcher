package com.yeison.joylauncher.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Graba unos segundos y devuelve el volumen máximo que llegó al micrófono (0 = silencio total). */
object MicTest {
    @SuppressLint("MissingPermission")
    suspend fun peakLevel(seconds: Int = 3): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val rate = 16000
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
            check(rec.state == AudioRecord.STATE_INITIALIZED) { "el micrófono no se pudo abrir (puede que otra app lo esté usando)" }
            val buf = ShortArray(min)
            var peak = 0
            rec.startRecording()
            val end = System.currentTimeMillis() + seconds * 1000L
            while (System.currentTimeMillis() < end) {
                val n = rec.read(buf, 0, buf.size)
                for (i in 0 until n) peak = maxOf(peak, abs(buf[i].toInt()))
            }
            rec.stop(); rec.release()
            peak
        }
    }
}
