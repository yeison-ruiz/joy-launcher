package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng

/** Qué ruta se muestra y cuándo se cambia. Regla: tu ruta NO cambia sola; solo si te sales o si tú lo pides. */
object RoutePlan {
    /**
     * ¿[fresh] va por el mismo camino que [current]? Casi todos sus puntos deben estar sobre la actual.
     * (Antes bastaba el 85 %: un desvío pequeño pasaba por "la misma" y el dibujo de la ruta cambiaba solo.)
     */
    fun samePath(fresh: RouteInfo, current: RouteInfo): Boolean {
        if (fresh.points.size < 2 || current.points.size < 2) return false
        val step = maxOf(1, fresh.points.size / 80)
        var near = 0; var total = 0
        var i = 0
        while (i < fresh.points.size) {
            val p = fresh.points[i]
            var best = Double.MAX_VALUE
            for (k in 0 until current.points.size - 1) {
                val d = RouteGeometry.segDist(p, current.points[k], current.points[k + 1]).first
                if (d < best) best = d
                if (best < 30.0) break
            }
            if (best < 30.0) near++
            total++; i += step
        }
        return near.toDouble() / total >= 0.97
    }

    /** [mustReplace]: primera vez o te saliste. Si no, solo se acepta la misma ruta con el tráfico al día. */
    fun choose(options: List<RouteInfo>, current: RouteInfo?, mustReplace: Boolean): RouteInfo? =
        if (mustReplace || current == null) options.firstOrNull()
        else options.firstOrNull { samePath(it, current) } ?: current

    /** Nombre fijo de una maniobra: no cambia al refrescar el tráfico, así no se repite el aviso por voz. */
    fun stepKey(s: Step): String = "%.4f,%.4f,%s".format(java.util.Locale.US, s.start.latitude, s.start.longitude, s.maneuver)
}

/** Sigue el avance por la ruta y decide cuándo de verdad te saliste. */
class RouteTracker(private val geo: RouteGeometry) {
    private var lastSeg = 0
    private var off = 0

    data class Result(val progress: Progress, val leftRoute: Boolean)

    fun update(p: LatLng, heading: Float?, accuracy: Float?): Result? {
        var pr = geo.progress(p, lastSeg, heading) ?: return null
        // ¿Lejos del tramo esperado? Tras un corte del GPS puedes ir más adelante EN la misma ruta:
        // se busca en toda antes de decir que te saliste.
        if (pr.offRouteMeters > 55 && lastSeg > 0) {
            val all = geo.progress(p, 0, heading)
            if (all != null && all.offRouteMeters < 30 && all.segIndex >= lastSeg) pr = all
        }
        lastSeg = pr.segIndex
        // Solo cuentan lecturas buenas y seguidas: un salto del GPS no cambia la ruta
        val good = accuracy == null || accuracy <= 30f
        if (good && pr.offRouteMeters > 55) off += if (pr.offRouteMeters > 120) 2 else 1
        else if (pr.offRouteMeters < 35) off = 0
        return Result(pr, off >= 4)
    }

    fun rerouted() { off = 0 }
}
