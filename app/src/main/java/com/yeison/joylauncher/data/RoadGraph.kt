package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Las calles de alrededor unidas en sus esquinas: por dónde se puede pasar de una a otra.
 * El mapa las entrega en pedazos sueltos, a veces repetidos; aquí se vuelven una sola red.
 * Todo en metros alrededor de ([lat0], [lng0]).
 */
class RoadGraph(lines: List<List<DoubleArray>>, val lat0: Double, val lng0: Double, private val oneWay: Set<Int> = emptySet()) {
    private val kx = 111_320.0 * cos(Math.toRadians(lat0))
    private val nx = ArrayList<Double>()
    private val ny = ArrayList<Double>()
    private val out = ArrayList<ArrayList<Edge>>()
    private val hash = HashMap<Long, ArrayList<Int>>()

    /** Un tramo en un sentido. El mismo tramo al revés es [back]. */
    class Edge(val a: Int, val b: Int, val ax: Double, val ay: Double, val bx: Double, val by: Double) {
        val len = hypot(bx - ax, by - ay)
        val heading = (Math.toDegrees(atan2(bx - ax, by - ay)) + 360) % 360
        lateinit var back: Edge
        /** Por aquí se iría en contravía. */
        var against = false
        fun x(s: Double) = ax + (bx - ax) * s / len
        fun y(s: Double) = ay + (by - ay) * s / len
        /** Metros desde el inicio del tramo hasta el punto más cercano a (px, py). */
        fun project(px: Double, py: Double) = (((px - ax) * (bx - ax) + (py - ay) * (by - ay)) / len).coerceIn(0.0, len)
    }

    fun x(lng: Double) = (lng - lng0) * kx
    fun y(lat: Double) = (lat - lat0) * KY
    fun at(x: Double, y: Double) = LatLng(lat0 + y / KY, lng0 + x / kx)
    fun from(e: Edge): List<Edge> = out[e.b]
    val size get() = nx.size

    private fun cell(x: Double, y: Double, c: Double) = (floor(x / c).toLong() shl 32) xor (floor(y / c).toLong() and 0xffffffffL)

    private fun node(x: Double, y: Double): Int {
        for (i in -1..1) for (j in -1..1) hash[cell(x + i * JOIN, y + j * JOIN, JOIN)]?.forEach { if (hypot(nx[it] - x, ny[it] - y) <= JOIN) return it }
        nx += x; ny += y; out += ArrayList<Edge>(4)
        hash.getOrPut(cell(x, y, JOIN)) { ArrayList(2) } += nx.size - 1
        return nx.size - 1
    }

    private fun link(a: Int, b: Int, single: Boolean = false) {
        if (a == b || out[a].any { it.b == b }) return
        val e = Edge(a, b, nx[a], ny[a], nx[b], ny[b]); val r = Edge(b, a, nx[b], ny[b], nx[a], ny[a])
        e.back = r; r.back = e; r.against = single
        out[a] += e; out[b] += r
        // Para buscar tramos por zona
        val steps = (e.len / (GRID / 2)).toInt() + 1
        for (k in 0..steps) { val s = e.len * k / steps; val l = grid.getOrPut(cell(e.x(s), e.y(s), GRID)) { ArrayList(8) }; if (l.lastOrNull() !== e) l += e }
    }
    private val grid = HashMap<Long, ArrayList<Edge>>()

    /** Tramos (en un solo sentido; el otro es [Edge.back]) que pasan a menos de [r] metros, r ≤ [GRID]. */
    fun near(x: Double, y: Double, r: Double): List<Edge> {
        val res = LinkedHashSet<Edge>()
        for (i in -1..1) for (j in -1..1) grid[cell(x + i * GRID, y + j * GRID, GRID)]?.let { res += it }
        return res.filter { val s = it.project(x, y); hypot(it.x(s) - x, it.y(s) - y) <= r }
    }

    private class Seg(val line: Int, val ax: Double, val ay: Double, val bx: Double, val by: Double, val firstEnd: Boolean, val lastEnd: Boolean) {
        val len = hypot(bx - ax, by - ay)
        val cuts = ArrayList<Double>(4)
        fun proj(px: Double, py: Double) = ((px - ax) * (bx - ax) + (py - ay) * (by - ay)) / (len * len)
    }

    init {
        val segs = ArrayList<Seg>()
        lines.forEachIndexed { li, l ->
            for (i in 0 until l.size - 1) {
                val s = Seg(li, x(l[i][1]), y(l[i][0]), x(l[i + 1][1]), y(l[i + 1][0]), i == 0, i == l.size - 2)
                if (s.len > 0.3) segs += s
            }
        }
        val cells = HashMap<Long, ArrayList<Int>>()
        segs.forEachIndexed { i, s ->
            val steps = (s.len / (GRID / 2)).toInt() + 1; val seen = HashSet<Long>()
            for (k in 0..steps) { val t = k.toDouble() / steps; val cx = s.ax + (s.bx - s.ax) * t; val cy = s.ay + (s.by - s.ay) * t
                // Con margen, para que dos calles que se tocan en el borde de una celda se encuentren
                for (ox in OFF) for (oy in OFF) cell(cx + ox, cy + oy, GRID).let { if (seen.add(it)) cells.getOrPut(it) { ArrayList(8) } += i } }
        }
        val bridges = ArrayList<DoubleArray>()
        val done = HashSet<Long>()
        for (c in cells.values) for (p in c.indices) for (q in p + 1 until c.size) {
            val i = c[p]; val j = c[q]; val a = segs[i]; val b = segs[j]
            if (a.line == b.line && abs(i - j) <= 1 || !done.add(i.toLong() * segs.size + j)) continue
            cross(a, b); touch(a, b, bridges); touch(b, a, bridges)
        }
        for (s in segs) {
            s.cuts += 0.0; s.cuts += 1.0; s.cuts.sort()
            var prev = -1
            for (t in s.cuts) { val n = node(s.ax + (s.bx - s.ax) * t, s.ay + (s.by - s.ay) * t); if (prev >= 0) link(prev, n, s.line in oneWay); prev = n }
        }
        for (b in bridges) link(node(b[0], b[1]), node(b[2], b[3]))
    }

    /** Se cruzan: hay esquina. */
    private fun cross(a: Seg, b: Seg) {
        val rx = a.bx - a.ax; val ry = a.by - a.ay; val sx = b.bx - b.ax; val sy = b.by - b.ay
        val den = rx * sy - ry * sx
        if (abs(den) < 1e-6) return
        val t = ((b.ax - a.ax) * sy - (b.ay - a.ay) * sx) / den; val u = ((b.ax - a.ax) * ry - (b.ay - a.ay) * rx) / den
        if (t in 0.0..1.0 && u in 0.0..1.0) { a.cuts += t; b.cuts += u }
    }

    /** Una punta de [a] llega a [b]: también es esquina (o el mismo camino en otro pedazo). */
    private fun touch(a: Seg, b: Seg, bridges: ArrayList<DoubleArray>) {
        fun end(px: Double, py: Double, tip: Boolean) {
            val t = b.proj(px, py).coerceIn(0.0, 1.0); val qx = b.ax + (b.bx - b.ax) * t; val qy = b.ay + (b.by - b.ay) * t
            val d = hypot(qx - px, qy - py)
            if (d <= JOIN) b.cuts += t
            else if (tip && d <= REACH) { b.cuts += t; bridges += doubleArrayOf(px, py, qx, qy) }
        }
        end(a.ax, a.ay, a.firstEnd); end(a.bx, a.by, a.lastEnd)
    }

    companion object {
        private const val KY = 110_540.0
        private const val JOIN = 3.0       // puntos a menos de esto son la misma esquina
        private const val REACH = 8.0      // una calle que termina casi tocando otra, la toca
        const val GRID = 80.0
        private val OFF = doubleArrayOf(-REACH, REACH)
        fun turn(a: Double, b: Double) = abs(((a - b + 540) % 360 + 360) % 360 - 180)
    }
}
