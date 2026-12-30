package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

/** Deja la línea de la ruta pulida: sin picos y con las esquinas redondeadas, como la dibuja un navegador de verdad. */
object RouteShape {
    /** [index]: en qué punto de la línea nueva quedó cada punto de la original (para el tráfico). */
    class Result(val points: List<LatLng>, val index: IntArray)

    private const val SAME = 0.8       // puntos encimados
    private const val SPIKE = 15.0     // una ida y vuelta más corta que esto es un error del dibujo, no una calle
    private const val CORNER = 15.0    // la curva de una esquina empieza a estos metros

    fun polish(raw: List<LatLng>): Result {
        if (raw.size < 3) return Result(raw, IntArray(raw.size) { it })
        val lat0 = raw[0].latitude; val lng0 = raw[0].longitude; val kx = 111_320.0 * cos(Math.toRadians(lat0)); val ky = 110_540.0
        val x = DoubleArray(raw.size) { (raw[it].longitude - lng0) * kx }; val y = DoubleArray(raw.size) { (raw[it].latitude - lat0) * ky }
        fun turn(a: Int, b: Int, c: Int): Double =
            abs(((Math.toDegrees(atan2(x[c] - x[b], y[c] - y[b]) - atan2(x[b] - x[a], y[b] - y[a])) + 540) % 360 + 360) % 360 - 180)
        fun len(a: Int, b: Int) = hypot(x[a] - x[b], y[a] - y[b])

        // 1) Fuera lo encimado y los picos (sale y se devuelve en unos metros)
        val keep = ArrayList<Int>(raw.size)
        val last = raw.size - 1
        for (i in raw.indices) {
            if (keep.isNotEmpty() && len(keep.last(), i) < SAME) { if (i == last && keep.size > 1) keep[keep.size - 1] = i; continue }
            keep += i
            while (keep.size >= 3) {
                val (a, b, c) = keep.takeLast(3)
                if (turn(a, b, c) > 140 && minOf(len(a, b), len(b, c)) < SPIKE) keep.removeAt(keep.size - 2) else break
            }
        }

        // 2) Cada esquina se vuelve una curva
        val out = ArrayList<LatLng>(keep.size * 2); val where = IntArray(raw.size) { -1 }
        fun put(px: Double, py: Double) { out += LatLng(lat0 + py / ky, lng0 + px / kx) }
        for (k in keep.indices) {
            val b = keep[k]
            if (k == 0 || k == keep.size - 1) { where[b] = out.size; out += raw[b]; continue }
            val a = keep[k - 1]; val c = keep[k + 1]; val t = turn(a, b, c)
            if (t < 6 || t > 150) { where[b] = out.size; out += raw[b]; continue }
            val la = len(a, b); val lc = len(b, c)
            val cut = minOf(CORNER, la * 0.48, lc * 0.48)
            val sx = x[b] + (x[a] - x[b]) * cut / la; val sy = y[b] + (y[a] - y[b]) * cut / la
            val ex = x[b] + (x[c] - x[b]) * cut / lc; val ey = y[b] + (y[c] - y[b]) * cut / lc
            val n = (t / 9).toInt().coerceIn(2, 12)
            for (j in 0..n) {
                val u = j.toDouble() / n; val v = 1 - u
                if (j == n / 2) where[b] = out.size
                put(v * v * sx + 2 * u * v * x[b] + u * u * ex, v * v * sy + 2 * u * v * y[b] + u * u * ey)
            }
        }
        for (i in 1 until where.size) if (where[i] < 0) where[i] = where[i - 1]
        return Result(out, where)
    }
}

/**
 * La ruta viene de Google y las calles las dibuja OpenStreetMap: entre las dos hay unos metros de diferencia, y la ruta
 * se veía por la orilla, sobre el andén o con ondas. Aquí se busca por cuál calle dibujada va cada pedazo de la ruta
 * (mirando todo el tramo, no punto por punto) y la línea se calca sobre esa calle, con sus mismas curvas.
 */
class RouteAlign(private val geo: RouteGeometry) : Rail {
    val total get() = geo.total
    private val n = (geo.total / STEP).toInt() + 2
    private val ox = FloatArray(n)     // corrimiento en metros, cada [STEP] metros de ruta
    private val oy = FloatArray(n)
    private val on = BooleanArray(n)   // ese punto ya está calcado sobre una calle
    private val corner = HashMap<Int, LatLng>()    // esquina exacta entre el punto i y el i+1

    private class Spot(val e: RoadGraph.Edge?, val dx: Double, val dy: Double, val cost: Double) { var sum = 0.0; var from = -1 }

    /** Calca el pedazo que viene con las calles que hay en memoria. @return si algo se movió y hay que redibujar. */
    fun update(along: Double, g: RoadGraph): Boolean {
        if (geo.points.size < 2) return false
        val a = ((along - 60) / STEP).toInt().coerceIn(0, n - 1); val b = ((along + AHEAD) / STEP).toInt().coerceIn(a, n - 1)
        val px = DoubleArray(b - a + 1); val py = DoubleArray(b - a + 1)
        // 1) Para cada punto, las calles por donde podría ir
        val options = (a..b).map { i ->
            val p = geo.at(i * STEP, 0.0); val x = g.x(p.snapped.longitude); val y = g.y(p.snapped.latitude); px[i - a] = x; py[i - a] = y
            val l = ArrayList<Spot>(8)
            for (e in g.near(x, y, REACH)) {
                val t = RoadGraph.turn(e.heading, p.bearing.toDouble()); val diff = minOf(t, 180 - t)
                if (diff > 50) continue        // va para otro lado: es una calle que cruza
                val s = e.project(x, y); val dx = e.x(s) - x; val dy = e.y(s) - y
                // Lo ya calcado se respeta: que la línea no brinque de una calle a otra mientras andas
                val moved = if (on[i]) 0.06 * hypot(dx - ox[i], dy - oy[i]) else 0.0
                // En una avenida de doble calzada, la que va en tu sentido
                val wrong = if ((if (t > 90) e.back else e).against) 1.3 else 0.0
                l += Spot(e, dx, dy, hypot(dx, dy) / 10 + diff / 40 + moved + wrong)
            }
            l.sortBy { it.cost }
            (if (l.size > 7) l.subList(0, 7).toMutableList() else l).also { it += Spot(null, 0.0, 0.0, NONE) }
        }
        // 2) El camino que mejor explica TODO el tramo: pasarse a una calle paralela cuesta
        options[0].forEach { it.sum = it.cost }
        for (k in 1 until options.size) for (c in options[k]) {
            c.sum = Double.MAX_VALUE
            options[k - 1].forEachIndexed { j, q ->
                val jump = when {
                    c.e == null && q.e == null -> 0.0
                    c.e == null || q.e == null -> 4.0
                    // En una esquina el corrimiento sí cambia de golpe: antes era de lado y ahora es a lo largo
                    else -> maxOf(0.0, hypot(c.dx - q.dx, c.dy - q.dy) - 1.0) * (if (RoadGraph.turn(c.e.heading, q.e.heading).let { minOf(it, 180 - it) } > 30) 0.15 else 1.2)
                }
                if (q.sum + jump < c.sum) { c.sum = q.sum + jump; c.from = j }
            }
            c.sum += c.cost
        }
        val best = arrayOfNulls<Spot>(options.size)
        var j = options.last().indices.minByOrNull { options.last()[it].sum }!!
        for (k in options.indices.reversed()) { best[k] = options[k][j]; j = options[k][j].from }

        // 3) Donde no hay calle dibujada, se pasa suave de un corrimiento al otro
        val u = DoubleArray(options.size); val v = DoubleArray(options.size)
        val known = options.indices.filter { best[it]!!.e != null }
        for (k in options.indices) {
            val c = best[k]!!
            if (c.e != null) { u[k] = c.dx; v[k] = c.dy; continue }
            val q = known.lastOrNull { it < k }; val r = known.firstOrNull { it > k }
            fun fade(i: Int) = maxOf(0.0, 1 - abs(i - k) / FADE)
            if (q != null && r != null && r - q <= 2 * FADE) { val t = (k - q).toDouble() / (r - q); u[k] = best[q]!!.dx * (1 - t) + best[r]!!.dx * t; v[k] = best[q]!!.dy * (1 - t) + best[r]!!.dy * t }
            else { q?.let { u[k] += best[it]!!.dx * fade(it); v[k] += best[it]!!.dy * fade(it) }; r?.let { u[k] += best[it]!!.dx * fade(it); v[k] += best[it]!!.dy * fade(it) } }
        }
        // Solo aquí se toca la línea: el carro la lee a cada cuadro y no puede quedarse esperando la cuenta
        return synchronized(this) {
            var changed = false
            for (k in options.indices) {
                val i = a + k; val road = best[k]!!.e != null
                if (hypot(u[k] - ox[i], v[k] - oy[i]) > 0.7 || road != on[i]) changed = true
                ox[i] = u[k].toFloat(); oy[i] = v[k].toFloat(); on[i] = road
                corner.remove(i)
                // Dobla por otra calle: la línea pasa justo por la esquina
                if (k + 1 < options.size) meet(best[k]!!.e, best[k + 1]!!.e, px[k] + u[k], py[k] + v[k], px[k + 1] + u[k + 1], py[k + 1] + v[k + 1])?.let { corner[i] = g.at(it.first, it.second) }
            }
            // Lo que sigue más adelante todavía no se conoce: se llega a él sin escalón
            for (k in 1..FADE.toInt()) { val i = b + k; if (i >= n || on[i]) break; val f = (1 - k / FADE).toFloat(); ox[i] = ox[b] * f; oy[i] = oy[b] * f }
            changed
        }
    }

    private fun meet(p: RoadGraph.Edge?, q: RoadGraph.Edge?, x1: Double, y1: Double, x2: Double, y2: Double): Pair<Double, Double>? {
        if (p == null || q == null || p === q || p === q.back) return null
        val t = RoadGraph.turn(p.heading, q.heading); if (minOf(t, 180 - t) < 12) return null
        val rx = p.bx - p.ax; val ry = p.by - p.ay; val sx = q.bx - q.ax; val sy = q.by - q.ay; val den = rx * sy - ry * sx
        if (abs(den) < 1e-6) return null
        val k = ((q.ax - p.ax) * sy - (q.ay - p.ay) * sx) / den; val x = p.ax + rx * k; val y = p.ay + ry * k
        return if (hypot(x - x1, y - y1) + hypot(x - x2, y - y2) < 3 * STEP) x to y else null
    }

    /** Los pedazos de la ruta sin trancón, desde [from]: cada color va en su tramo, sin quedar uno encima del otro. */
    fun free(from: Double, busy: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>(); var at = from
        for ((a, b) in busy.sortedBy { it.first }) { if (a > at + 1) out += at to a; at = maxOf(at, b) }
        if (geo.total > at + 1) out += at to geo.total
        return out
    }

    fun metersAt(idx: Int) = geo.alongAt(idx)

    /** El punto [p] de la ruta, que está a [along] metros del inicio, donde se debe dibujar. */
    fun place(p: LatLng, along: Double): LatLng {
        val f = (along / STEP).coerceIn(0.0, (n - 1).toDouble()); val i = floor(f).toInt().coerceAtMost(n - 2).coerceAtLeast(0); val t = f - i
        val dx = ox[i] * (1 - t) + ox[i + 1] * t; val dy = oy[i] * (1 - t) + oy[i + 1] * t
        if (dx == 0.0 && dy == 0.0) return p
        return LatLng(p.latitude + dy / 110_540.0, p.longitude + dx / (111_320.0 * cos(Math.toRadians(p.latitude))))
    }

    /** Dónde va y hacia dónde mira el carro a [along] metros: el rumbo sale de la calle dibujada, no de las ondas de Google. */
    fun pose(along: Double): Pair<LatLng, Double> {
        fun p(m: Double) = m.coerceIn(0.0, geo.total).let { place(geo.at(it, 0.0).snapped, it) }
        val a = p(along - 5); val b = p(along + 6)
        return p(along) to (if (RouteGeometry.dist(a, b) > 1) RouteGeometry.bearing(a, b).toDouble() else geo.at(along.coerceIn(0.0, geo.total), 0.0).bearing.toDouble())
    }

    override fun at(m: Double): CarPose = pose(m).let { (p, h) -> CarPose(p.latitude, p.longitude, h) }
    override fun find(p: CarPose, around: Double): Double? =
        geo.near(LatLng(p.lat, p.lng), around - 250, around + 60, around, p.heading.toFloat())?.takeIf { it.offRouteMeters < 40 }?.along

    /**
     * Los metros de ESTA ruta que corresponden al avance [p]. Al refrescarse la ruta, por un instante el avance todavía es el de la
     * anterior: leerlo con la nueva mandaba el carro a otra parte. null: ese avance no tiene que ver con esta ruta.
     */
    fun metersOf(p: Progress): Double? {
        if (geo.points.size < 2) return null
        if (p.along <= geo.total + 1 && RouteGeometry.dist(geo.at(p.along, 0.0).snapped, p.snapped) < 3) return p.along
        return (geo.near(p.snapped, 0.0, 300.0, 0.0, p.bearing)?.takeIf { it.offRouteMeters < 30 } ?: geo.progress(p.snapped, 0, p.bearing)?.takeIf { it.offRouteMeters < 30 })?.along
    }

    /** Puntos de la ruta que faltan por calcar, cada [every] metros, para pedirle al mapa las calles por donde pasa. */
    @Synchronized fun ahead(along: Double, every: Double = 60.0): List<LatLng> = (0..(AHEAD / every).toInt()).map { along + it * every }.filter { it <= geo.total && !on[(it / STEP).toInt().coerceIn(0, n - 1)] }.map { geo.at(it, 0.0).snapped }

    /** Lo que se pinta desde [from] metros: calcado de la calle donde ya se conoce; lejos, con menos puntos para no recargar la pantalla. */
    @Synchronized fun line(from: Double, to: Double = geo.total): List<LatLng> {
        val near = ArrayList<LatLng>(); val far = ArrayList<LatLng>(); val pts = geo.points
        near += place(geo.at(from, 0.0).snapped, from)
        var i = geo.at(from, 0.0).segIndex + 1; var lastAt = -1e9
        var k = floor(from / STEP).toInt() + 1
        val lastOn = (minOf(n - 1, (to / STEP).toInt()) downTo k).firstOrNull { on[it] } ?: -1
        // Cerca: el punto calcado manda; los de Google solo donde no hay calle dibujada
        while (k <= lastOn) {
            val at = k * STEP
            while (i < pts.size && geo.alongAt(i) <= at) { if (!on[k] || !on[k - 1]) near += place(pts[i], geo.alongAt(i)); i++ }
            corner[k - 1]?.let { if (on[k] && at - STEP >= from) near += it }
            near += place(geo.at(at, 0.0).snapped, at); k++
        }
        while (i < pts.size) {
            val at = geo.alongAt(i)
            if (at > to) break
            if (at - from > DETAIL && at - lastAt < 35 && i < pts.size - 1) { i++; continue }
            far += place(pts[i], at); lastAt = at; i++
        }
        if (to < geo.total) far += place(geo.at(to, 0.0).snapped, to)
        return (if (lastOn > 0) RouteShape.polish(near).points else near) + far
    }

    private companion object {
        const val STEP = 6.0
        const val AHEAD = 800.0
        const val REACH = 24.0
        const val NONE = 2.6           // seguir sin calle: solo si de verdad no hay ninguna que cuadre
        const val FADE = 10.0
        const val DETAIL = 4000.0
    }
}
