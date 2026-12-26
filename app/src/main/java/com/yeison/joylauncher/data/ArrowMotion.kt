package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng

/**
 * Hace que la flecha vaya en tiempo real. Cada posición del GPS llega tarde y la flecha tarda en deslizarse
 * hasta ella: si se dibuja tal cual, siempre muestra dónde ESTABAS. Aquí se calcula dónde vas a estar cuando
 * la flecha termine de moverse, y se lleva hasta allá a velocidad pareja.
 */
class ArrowMotion {
    data class Plan(val meters: Double, val durationMs: Long)

    private var lastFix = 0L
    private var lastSpeed = 0f
    private var interval = 1000.0
    private var shown: LatLng? = null
    private var held = 0

    /** @param fixAt hora de la lectura  @param now hora actual (ms)  @param speed m/s */
    fun plan(fixAt: Long, now: Long, speed: Float): Plan {
        val dt = (fixAt - lastFix).toDouble()
        var accel = 0.0
        if (lastFix > 0L && dt in 200.0..6000.0) {
            interval = (interval * 0.6 + dt * 0.4).coerceIn(800.0, 2500.0)
            accel = ((speed - lastSpeed) / (dt / 1000.0)).coerceIn(-4.0, 2.0)
        }
        if (fixAt != lastFix) { lastFix = fixAt; lastSpeed = speed }
        val dur = interval * 1.05
        if (speed < 0.5f) return Plan(0.0, dur.toLong())
        // Edad del dato + lo que tarda el propio GPS en entregarlo + lo que dura el deslizamiento
        val t = ((now - fixAt).coerceIn(0L, 2000L) + GPS_DELAY_MS + dur) / 1000.0
        // Frenando se adelanta menos (y nunca más allá de donde alcanzaría a parar)
        val ta = if (accel < 0) minOf(t, speed / -accel) else minOf(t, 1.5)
        val m = speed * (if (accel < 0) ta else t) + 0.5 * accel * ta * ta
        return Plan(m.coerceIn(0.0, 90.0), dur.toLong())
    }

    /** Si el cálculo se pasó un poquito, la flecha espera en vez de echar reversa (máximo 4 lecturas). */
    fun noReverse(target: LatLng, heading: Double): LatLng {
        val s = shown
        if (s != null) {
            val d = RouteGeometry.dist(s, target)
            if (d in 0.5..25.0) {
                var diff = Math.abs(((RouteGeometry.bearing(s, target) - heading) % 360 + 360) % 360)
                if (diff > 180) diff = 360 - diff
                if (diff > 110 && held < 4) { held++; return s }
            }
        }
        held = 0; shown = target
        return target
    }

    companion object {
        private const val GPS_DELAY_MS = 300.0

        /** Avanza [meters] por la línea [pts] desde [from], que está en el tramo [seg]. Al llegar al final, se queda ahí. */
        fun walk(pts: List<LatLng>, seg: Int, from: LatLng, meters: Double, forward: Boolean = true): Pair<LatLng, Double> {
            var cur = from; var left = meters
            var i = if (forward) seg + 1 else seg
            var dir = if (forward) RouteGeometry.bearing(pts[seg], pts[seg + 1]) else RouteGeometry.bearing(pts[seg + 1], pts[seg])
            while (i in pts.indices) {
                val next = pts[i]
                val d = RouteGeometry.dist(cur, next)
                if (d > 0.3) {
                    dir = RouteGeometry.bearing(cur, next)
                    if (d >= left) {
                        val k = left / d
                        return LatLng(cur.latitude + (next.latitude - cur.latitude) * k, cur.longitude + (next.longitude - cur.longitude) * k) to dir.toDouble()
                    }
                    left -= d; cur = next
                }
                i += if (forward) 1 else -1
            }
            return cur to dir.toDouble()
        }

        /** Avanza derecho según el rumbo (cuando no hay calle ni ruta). */
        fun straight(from: LatLng, heading: Double, meters: Double): LatLng {
            val h = Math.toRadians(heading)
            return LatLng(from.latitude + meters * Math.cos(h) / 110_540.0,
                from.longitude + meters * Math.sin(h) / (111_320.0 * Math.cos(Math.toRadians(from.latitude))))
        }
    }
}
