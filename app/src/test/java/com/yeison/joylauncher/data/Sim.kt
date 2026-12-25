package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.sqrt

/** Ayudas para simular recorridos en metros alrededor de un punto de Armenia. */
object Sim {
    const val LAT0 = 4.5339
    const val LNG0 = -75.6811
    private const val KY = 110_540.0
    private val KX = 111_320.0 * cos(Math.toRadians(LAT0))

    /** n = metros al norte, e = metros al oriente */
    fun ll(n: Double, e: Double) = LatLng(LAT0 + n / KY, LNG0 + e / KX)
    fun north(l: LatLng) = (l.latitude - LAT0) * KY
    fun east(l: LatLng) = (l.longitude - LNG0) * KX
    fun dist(a: LatLng, b: LatLng): Double {
        val dn = north(a) - north(b); val de = east(a) - east(b)
        return sqrt(dn * dn + de * de)
    }

    /** Frase cruda del chip GPS con esa posición y velocidad (m/s). */
    fun rmc(n: Double, e: Double, speed: Float): String {
        val p = ll(n, e)
        fun dm(v: Double): Double { val a = Math.abs(v); return a.toInt() * 100 + (a - a.toInt()) * 60 }
        return "\$GPRMC,000000,A,%010.5f,%s,%011.5f,%s,%.3f,,231226,,,A".format(java.util.Locale.US,
            dm(p.latitude), if (p.latitude < 0) "S" else "N", dm(p.longitude), if (p.longitude < 0) "W" else "E", speed / 0.514444f)
    }
}
