package com.yeison.joylauncher.data

/** Tamaño del carrito según la vista. */
object CarSize {
    /** En 2D las calles se ven unas 6 veces más pequeñas que en 3D: con el mismo tamaño el carro tapaba la cuadra. */
    const val FLAT = 0.45f
    fun of(chosen: Float, is3D: Boolean): Float = if (is3D) chosen else chosen * FLAT
}

/** La ondita que sale del carro: nace debajo de él, se abre rápido, frena y se desvanece. */
object Wave {
    data class Frame(val radiusDp: Double, val alpha: Double)
    const val PERIOD = 2600L
    const val START = 24.0          // escondida debajo del carro (mide unos 76 dp de largo)
    const val END = 92.0
    private const val REST = 0.88   // el final del ciclo es una pausa: así no se corta en seco

    fun at(ms: Long): Frame {
        val t = Math.floorMod(ms, PERIOD).toDouble() / PERIOD / REST
        if (t >= 1.0) return Frame(START, 0.0)
        val open = 1 - Math.pow(1 - t, 2.4)
        return Frame(START + (END - START) * open, 0.50 * Math.pow(1 - t, 1.3))
    }
}
