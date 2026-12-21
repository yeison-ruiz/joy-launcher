package com.yeison.joylauncher.data

import android.app.ActivityManager
import android.content.Context

/** Modo liviano: equipos con poca memoria (como la pantalla del carro, 2 GB). */
object Perf {
    private var cached: Boolean? = null

    /**
     * Modo optimizado SIEMPRE (celular y pantalla del carro por igual), para que funcione
     * igual en todos lados y no haya sorpresas: sin edificios 3D, 24 fps, voces locales, sin "Oye Joy".
     */
    fun lowRam(c: Context): Boolean = true

    @Suppress("unused")
    private fun realLowRam(c: Context): Boolean = cached ?: run {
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
        // Usas el botón del micrófono: "Oye Joy" escuchando todo el tiempo era lo que más pegaba al asistente
        val sp = c.getSharedPreferences("joy", Context.MODE_PRIVATE)
        if (lowRam(c) && !sp.getBoolean("lite2_applied", false)) {
            p.wakeOn = false
            sp.edit().putBoolean("lite2_applied", true).commit()
        }
        // Siempre en la pantalla del carro: modo rápido, sin edificios 3D y sin "Oye Joy"
        if (lowRam(c)) { p.fastMode = true; p.buildingsMb = false; p.buildings3D = false; p.wakeOn = false }
        // Modo rápido: en la pantalla del carro arranca prendido y sin edificios 3D (una sola vez)
        if (!p.fastApplied) {
            p.fastMode = lowRam(c)
            if (lowRam(c)) { p.buildingsMb = false; p.buildings3D = false }
            p.fastApplied = true
        }
    }
}
