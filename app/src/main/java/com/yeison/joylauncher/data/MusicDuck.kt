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
            runCatching { context.applicationContext.getSharedPreferences("duck", Context.MODE_PRIVATE).edit().putInt("v", cur).apply() }
            ctx = context.applicationContext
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
        runCatching { ctx?.getSharedPreferences("duck", Context.MODE_PRIVATE)?.edit()?.remove("v")?.apply() }
    }

    private var ctx: Context? = null

    /** Al abrir la app: si se cerró con la música bajada, devuelve el volumen que tenía. */
    fun restoreAfterCrash(context: Context) {
        val sp = context.applicationContext.getSharedPreferences("duck", Context.MODE_PRIVATE)
        val v = sp.getInt("v", -1)
        if (v <= 0 || saved != null) return
        val a = (context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
        runCatching { if (a.getStreamVolume(AudioManager.STREAM_MUSIC) < v) a.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
        sp.edit().remove("v").apply()
    }

    fun releaseIn(ms: Long) {
        if (saved == null) return
        main.removeCallbacks(restoreTask)
        main.postDelayed(restoreTask, ms)
    }
}
