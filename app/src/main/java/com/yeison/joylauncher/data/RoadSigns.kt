package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng

/** Letrero que se clava en el mapa, en el punto del camino donde pasa algo. [icon] es su dibujo en la hoja de iconos. */
data class RoadSign(val at: LatLng, val icon: String, val title: String, val detail: String) {
    val key get() = "$icon|$title|$detail"
}

object RoadSigns {
    private const val JOIN = 200.0      // dos pedazos lentos casi pegados son el mismo trancón
    private const val SHORT = 150.0     // una fila de semáforo no merece letrero
    private const val MOST = 3

    /** Los trancones que vienen en la ruta, con su largo. El que ya estás viviendo no necesita letrero. */
    fun traffic(geo: RouteGeometry, spans: List<TrafficSpan>, along: Double): List<RoadSign> {
        class Slow(val from: Double, var to: Double, var jam: Double)
        val all = ArrayList<Slow>()
        for (s in spans.sortedBy { it.startIdx }) {
            if (s.speed == "NORMAL") continue
            val a = geo.alongAt(s.startIdx); val b = geo.alongAt(s.endIdx); val jam = if (s.speed == "TRAFFIC_JAM") b - a else 0.0
            val last = all.lastOrNull()
            if (last != null && a - last.to < JOIN) { last.to = maxOf(last.to, b); last.jam += jam } else all += Slow(a, b, jam)
        }
        return all.filter { it.to - it.from >= SHORT && it.from > along + 30 }.take(MOST).map {
            val jam = it.jam * 2 >= it.to - it.from
            RoadSign(geo.at(it.from, 0.0).snapped, if (jam) "trancon" else "lento", if (jam) "Trancón" else "Tráfico lento", length(it.to - it.from))
        }
    }

    private fun length(m: Double) = if (m < 950) "${(m / 50).toInt() * 50} m" else "%.1f km".format(java.util.Locale("es", "CO"), m / 1000)

    /** Dónde puede empezar a llover. Desaparece al pasar por ahí. */
    fun rain(geo: RouteGeometry, rain: RainAhead.Rain?, along: Double): RoadSign? {
        if (rain == null || rain.meters <= along + 100) return null
        return RoadSign(geo.at(rain.meters, 0.0).snapped, if (rain.heavy) "aguacero" else "lluvia", if (rain.heavy) "Aguacero" else "Lluvia", "en unos ${maxOf(5, (rain.minutes + 2) / 5 * 5)} min")
    }
}
