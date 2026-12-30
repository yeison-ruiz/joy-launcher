package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import java.util.PriorityQueue
import kotlin.math.hypot

/**
 * El camino por las calles entre donde está dibujado el carro y donde debe quedar. Sin ruta, el carro iba en línea recta de una
 * lectura a la otra y en las esquinas pasaba por encima de las casas; ahora va por aquí.
 */
object StreetWay {
    private class Node(val e: RoadGraph.Edge, val prev: Node?, val cost: Double, val len: Double)

    /** null: no hay camino corto por las calles (entonces no se puede ir andando hasta allá). */
    fun between(g: RoadGraph, from: LatLng, heading: Double, to: LatLng, toHeading: Double): List<LatLng>? {
        val x = g.x(from.longitude); val y = g.y(from.latitude); val tx = g.x(to.longitude); val ty = g.y(to.latitude)
        val max = hypot(tx - x, ty - y) * 1.6 + 25
        val goals = HashMap<RoadGraph.Edge, Pair<Double, Double>>()       // tramo → (metros hasta el destino, castigo)
        for (r in g.near(tx, ty, 4.0)) for (e in listOf(r, r.back)) { val s = e.project(tx, ty); goals[e] = s to hypot(e.x(s) - tx, e.y(s) - ty) * 3 + RoadGraph.turn(e.heading, toHeading) / 9 }
        if (goals.isEmpty()) return null
        val open = PriorityQueue<Node>(compareBy { it.cost }); val done = HashSet<RoadGraph.Edge>()
        var best: Node? = null; var bestCost = Double.MAX_VALUE; val enter = HashMap<RoadGraph.Edge, Double>()
        fun finish(n: Node, cost: Double, len: Double) { if (len <= max && cost < bestCost) { bestCost = cost; best = n } }
        for (r in g.near(x, y, 15.0)) for (e in listOf(r, r.back)) {
            val s = e.project(x, y); val c0 = hypot(e.x(s) - x, e.y(s) - y) * 3 + RoadGraph.turn(e.heading, heading) / 6
            goals[e]?.let { (t, c) -> if (t >= s) finish(Node(e, null, 0.0, 0.0), c0 + t - s + c, t - s) }
            enter[e] = s; open += Node(e, null, c0 + e.len - s, e.len - s)
        }
        while (open.isNotEmpty()) {
            val n = open.poll()!!
            if (n.cost >= bestCost || n.len > max) continue
            if (!done.add(n.e)) continue
            for (m in g.from(n.e)) {
                if (m === n.e.back) continue
                goals[m]?.let { (t, c) -> finish(Node(m, n, 0.0, 0.0), n.cost + t + c, n.len + t) }
                if (m !in done) open += Node(m, n, n.cost + m.len, n.len + m.len)
            }
        }
        val end = best ?: return null
        val out = ArrayList<LatLng>(); out += to
        var n: Node? = end.prev
        while (n != null) { out += g.at(n.e.bx, n.e.by); n = n.prev }
        out += from; out.reverse()
        return out
    }
}

/** Una línea corta por la que anda el carro entre dos lecturas del GPS. */
class WayRail(private val pts: List<LatLng>) {
    private val cum = DoubleArray(pts.size).also { for (i in 1 until pts.size) it[i] = it[i - 1] + RouteGeometry.dist(pts[i - 1], pts[i]) }
    val length get() = cum.last()
    private fun spot(m: Double): LatLng {
        val s = m.coerceIn(0.0, length); var i = 0; while (i < pts.size - 2 && cum[i + 1] < s) i++
        val d = cum[i + 1] - cum[i]; val t = if (d > 0) (s - cum[i]) / d else 0.0
        return LatLng(pts[i].latitude + (pts[i + 1].latitude - pts[i].latitude) * t, pts[i].longitude + (pts[i + 1].longitude - pts[i].longitude) * t)
    }
    /** Dónde va y para dónde mira; en la esquina voltea en unos metros y no de golpe. null: tan corto que no se sabe. */
    fun at(m: Double): Pair<LatLng, Double?> { val a = spot(m - 4); val b = spot(m + 4); return spot(m) to if (RouteGeometry.dist(a, b) > 1.0) RouteGeometry.bearing(a, b).toDouble() else null }
}
