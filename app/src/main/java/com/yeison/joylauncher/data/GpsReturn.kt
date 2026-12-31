package com.yeison.joylauncher.data

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Cuando el GPS vuelve después de un rato perdido, sus primeras lecturas pueden caer a más de una cuadra aunque diga
 * "9 m de precisión" (viaje del 31 dic: 130 m, y la app recalculó la ruta por eso). Se le cree cuando lo que avanza la
 * posición cuadra con la velocidad que él mismo dice.
 */
class GpsReturn {
    private var trustedAt = 0L        // última lectura seguida y creíble
    private var last: DoubleArray? = null   // hora, latitud, longitud
    private var since = 0L            // desde cuándo está volviendo; 0 = normal
    private var good = 0

    /** Última lectura de satélite (las de WiFi llegan cada 6 s; el GPS, cada segundo). 0 = ninguna todavía. */
    var liveAt = 0L; private set

    /** @return true si la lectura se puede creer. */
    fun feed(t: Long, lat: Double, lng: Double, speed: Float?): Boolean {
        val p = last; last = doubleArrayOf(t.toDouble(), lat, lng)
        val dt = if (p == null) Double.MAX_VALUE else (t - p[0]) / 1000.0
        if (dt < 0.4) { last = p; return since == 0L }                  // repetida
        if (dt > LIVE_MS / 1000.0) { since = 0; good = 0; return true }  // suelta: es de WiFi, tiene su propio trato
        liveAt = t
        if (since == 0L) {
            if (trustedAt == 0L || t - trustedAt <= LOST_MS || speed == null) { trustedAt = t; return true }
            since = t; good = 0
        }
        if (speed != null) {
            val went = hypot((lat - p!![1]) * 110_540.0, (lng - p[2]) * 111_320.0 * cos(Math.toRadians(lat))) / dt
            good = if (abs(went - speed) <= maxOf(2.8, 0.35 * speed)) good + 1 else 0
        }
        if (good < 3 && t - since < MAX_MS) return false
        since = 0; good = 0; trustedAt = t
        return true
    }

    fun reset() { trustedAt = 0; last = null; since = 0; good = 0; liveAt = 0 }

    companion object {
        const val LIVE_MS = 2_500L
        const val LOST_MS = 20_000L
        const val MAX_MS = 15_000L     // si nunca cuadra, se le cree igual: peor es quedarse sin nada
    }
}
