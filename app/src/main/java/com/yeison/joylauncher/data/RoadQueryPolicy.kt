package com.yeison.joylauncher.data

import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Cuándo pedirle al mapa las calles de alrededor.
 *  - Sin calles en memoria: insiste cada 1,5 s hasta que el mapa las entregue (aunque estés parqueado).
 *  - Con ruta: solo para centrar la línea en la calle, así que se pide menos (cada 70 m).
 *  - Con calles: solo al avanzar 40 m, o cada 10 s por si el mapa terminó de cargar otras.
 */
class RoadQueryPolicy {
    private var at = Long.MIN_VALUE
    private var lat = 0.0
    private var lng = 0.0

    fun shouldQuery(now: Long, curLat: Double, curLng: Double, roadsInMemory: Int, onRoute: Boolean = false): Boolean {
        if (at == Long.MIN_VALUE) return true
        val since = now - at
        if (roadsInMemory == 0) return since >= 1500
        val dx = (curLng - lng) * 111_320.0 * cos(Math.toRadians(lat)); val dy = (curLat - lat) * 110_540.0
        val moved = sqrt(dx * dx + dy * dy)
        if (onRoute) return (since >= 2500 && moved > 70) || (since >= 10_000 && moved > 10)
        return (since >= 1000 && moved > 40) || since >= 10_000
    }

    fun queried(now: Long, curLat: Double, curLng: Double) { at = now; lat = curLat; lng = curLng }
}
