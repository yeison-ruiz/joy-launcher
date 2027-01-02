package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng

/** La ruta pintada como una carretera: el asfalto completo y, encima, el carril con su color. */
object RoadRibbon {
    const val JAM = "#F23B52"
    const val SLOW = "#FFA51F"
    /** De un color al otro se pasa de a poquitos, en estos metros. */
    private const val FADE = 32.0
    private const val STEPS = 4
    /** Más lejos que esto el paso de un color a otro ni se alcanza a ver. */
    private const val NEAR = 3000.0

    /** El azul de la ruta, o el que escogiste en Ajustes. Oscuros para que se lean las flechas blancas. */
    fun color(key: String): String = when (key) {
        "pearl" -> "#8C9CC4"
        "mint" -> "#1FA47A"
        "lavender" -> "#7C63E6"
        else -> "#2F80FF"
    }

    data class Lane(val from: Double, val to: Double, val color: String)
    data class Busy(val from: Double, val to: Double, val jam: Boolean)

    /** El carril en pedazos seguidos, sin huecos ni montados: cada uno con su color. */
    fun lanes(from: Double, total: Double, busy: List<Busy>, free: String): List<Lane> {
        if (total - from < 1) return emptyList()
        val raw = ArrayList<Lane>(); var at = from
        fun put(to: Double, c: String) { if (to - at < 1) return; val l = raw.lastOrNull(); if (l != null && l.color == c) raw[raw.size - 1] = l.copy(to = to) else raw += Lane(at, to, c); at = to }
        for (b in busy.sortedBy { it.from }) { if (b.from > at) put(minOf(b.from, total), free); put(minOf(b.to, total), if (b.jam) JAM else SLOW) }
        put(total, free)
        if (raw.isEmpty()) return listOf(Lane(from, total, free))
        raw[raw.size - 1] = raw.last().copy(to = total)
        // Las uniones de cerca, degradadas
        val out = ArrayList<Lane>(); var start = from
        for (i in raw.indices) {
            val a = raw[i]; val b = raw.getOrNull(i + 1)
            val half = if (b == null || a.to - from > NEAR) 0.0 else minOf(FADE / 2, (a.to - start) * 0.45, (b.to - b.from) * 0.45)
            if (b == null || half < 2) { out += Lane(start, a.to, a.color); start = a.to; continue }
            out += Lane(start, a.to - half, a.color)
            val cell = half * 2 / STEPS
            for (k in 0 until STEPS) out += Lane(a.to - half + cell * k, a.to - half + cell * (k + 1), mix(a.color, b.color, (k + 1.0) / (STEPS + 1)))
            start = a.to + half
        }
        return out
    }

    private const val GAP = 48.0
    private const val AHEAD = 700.0

    /**
     * Las flechas del piso, cada tantos metros contando desde la llegada: así quedan clavadas en su puesto aunque el carro avance
     * o la ruta se refresque. En plena curva no va ninguna.
     */
    fun arrows(align: RouteAlign, from: Double): List<CarPose> {
        val lo = maxOf(8.0, from - 45); val hi = minOf(align.total - 25, from + AHEAD); val out = ArrayList<CarPose>()
        var m = align.total - kotlin.math.floor((align.total - lo) / GAP) * GAP
        while (m < hi) { if (kotlin.math.abs(Angle.diff(align.at(m - 9).heading, align.at(m + 9).heading)) < 14) out += align.at(m); m += GAP }
        return out
    }

    internal fun mix(a: String, b: String, t: Double): String {
        fun part(c: String, i: Int) = c.substring(i, i + 2).toInt(16)
        return "#" + listOf(1, 3, 5).joinToString("") { i -> "%02X".format((part(a, i) + (part(b, i) - part(a, i)) * t).toInt().coerceIn(0, 255)) }
    }
}

/**
 * El asfalto que va quedando detrás del carro. Empieza siempre en el mismo punto: si el comienzo se corriera con el carro,
 * las rayas pintadas en el piso se irían resbalando con él.
 */
class RoadTrail {
    private var road: RouteAlign? = null
    private var pts = ArrayList<LatLng>()
    private var end = 0.0

    /** El carro va en [from] metros de [align]. @return desde dónde sigue la vía, y los puntos de lo que quedó atrás. */
    @Synchronized fun advance(align: RouteAlign, from: Double): Pair<Double, List<LatLng>> {
        val same = road === align
        when {
            same && from >= end && from - end < JUMP -> add(align.behind(end, from))
            same && end - from in 0.0..BACK -> return end to pts.toList()      // el GPS se devolvió un pelo
            else -> {
                val tail = align.behind(maxOf(0.0, from - START), from)
                // La ruta se refrescó pero vas por la misma calle: la vía de atrás se queda como estaba
                val meets = !same && pts.isNotEmpty() && RouteGeometry.dist(pts.last(), align.at(from).let { LatLng(it.lat, it.lng) }) < 3
                if (!meets) { pts = ArrayList(); add(tail) }
            }
        }
        road = align; end = from
        trim()
        return end to pts.toList()
    }

    @Synchronized fun clear() { road = null; pts = ArrayList(); end = 0.0 }

    private fun add(l: List<LatLng>) { for (p in l) if (pts.isEmpty() || RouteGeometry.dist(pts.last(), p) > 0.3) pts += p }

    /** Se corta de a tramos y bien atrás, donde ya no se ve. */
    private fun trim() {
        var all = 0.0; for (i in 1 until pts.size) all += RouteGeometry.dist(pts[i - 1], pts[i])
        if (all < LONG) return
        var left = 0.0; var i = pts.size - 1
        while (i > 0 && left < KEEP) { left += RouteGeometry.dist(pts[i], pts[i - 1]); i-- }
        pts = ArrayList(pts.subList(i, pts.size))
    }

    private companion object {
        const val START = 55.0
        const val JUMP = 250.0
        const val BACK = 15.0
        const val LONG = 380.0
        const val KEEP = 200.0
    }
}
