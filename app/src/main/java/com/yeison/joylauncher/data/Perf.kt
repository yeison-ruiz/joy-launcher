package com.yeison.joylauncher.data

import android.app.ActivityManager
import android.content.Context

/** Modo liviano: equipos con poca memoria (como la pantalla del carro, 2 GB). */
object Perf {
    private var cached: Boolean? = null

    fun lowRam(c: Context): Boolean = cached ?: run {
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        (mi.totalMem < 3_200_000_000L || am.isLowRamDevice).also { cached = it }
    }

    /**
     * La primera vez en un equipo de poca memoria: "Oye Joy" queda apagado
     * (escuchar todo el tiempo ocupa el procesador y hace lento todo lo demás).
     * Se puede volver a prender en Ajustes y la app respeta lo que escojas.
     */
    fun applyDefaults(c: Context) {
        val p = Prefs(c)
        if (lowRam(c) && !p.liteApplied) { p.wakeOn = false; p.liteApplied = true }
        // Modo rápido: en la pantalla del carro arranca prendido y sin edificios 3D (una sola vez)
        if (!p.fastApplied) {
            p.fastMode = lowRam(c)
            if (lowRam(c)) { p.buildingsMb = false; p.buildings3D = false }
            p.fastApplied = true
        }
    }
}
