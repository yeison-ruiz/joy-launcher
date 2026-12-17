package com.yeison.joylauncher.data

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Baja el volumen de la música mientras le hablas al asistente y lo devuelve solo después.
 */
object MusicDuck {
    private val main = Handler(Looper.getMainLooper())
    private var saved: Int? = null
    private var am: AudioManager? = null
    private val restoreTask = Runnable { release() }

    /** Baja la música (a ~20 %) durante [ms] milisegundos; si ya estaba bajada, alarga el tiempo. */
    fun duck(context: Context, ms: Long) {
        val a = am ?: (context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager).also { am = it }
        if (saved == null) {
            val cur = a.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (cur <= 1) return
            saved = cur
            val low = maxOf(1, (cur * 0.2f).toInt())
            runCatching { a.setStreamVolume(AudioManager.STREAM_MUSIC, low, 0) }
        }
        main.removeCallbacks(restoreTask)
        main.postDelayed(restoreTask, ms)
    }

    /** Devuelve el volumen como estaba. */
    fun release() {
        main.removeCallbacks(restoreTask)
        val v = saved ?: return
        saved = null
        runCatching { am?.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
    }

    fun releaseIn(ms: Long) {
        if (saved == null) return
        main.removeCallbacks(restoreTask)
        main.postDelayed(restoreTask, ms)
    }
}
