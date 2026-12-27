package com.yeison.joylauncher.data

import android.content.Context

/**
 * Lo nuevo, todo prendido desde la v1.128. Seguro: si la app se cierra por un error,
 * vuelve a abrir sin esto (solo en esa versión), para que nunca te quedes sin mapa.
 */
object Features {
    @Volatile private var on = true
    /** Farolas de noche y luz roja al frenar. */
    val LIGHTS get() = on
    /** Avisos de curva cerrada y de lluvia en el camino. */
    val ROAD_ALERTS get() = on
    /** Propone parar cuando llevas mucho rato manejando. */
    val REST get() = on
    /** Cuenta algo corto de cada pueblo al ir llegando. */
    val TOWNS get() = on

    private fun sp(c: Context) = c.getSharedPreferences("joy_features", Context.MODE_PRIVATE)

    /** Al abrir, antes de dibujar nada. */
    fun start(c: Context, version: Int) { on = sp(c).getInt("off_for", 0) != version }

    /** La app se está cerrando por un error: se guarda ya mismo, no queda tiempo para después. */
    fun crashed(c: Context, version: Int) { sp(c).edit().putInt("off_for", version).commit() }
}
