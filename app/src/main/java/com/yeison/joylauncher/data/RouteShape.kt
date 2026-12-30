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
                // Sin el pico quedan juntos el punto de ida y el de vuelta: si son el mismo sobra uno. Dejar los dos dividía por cero
                if (len(a, c) < SAME) { if (i != last) keep.removeAt(keep.size - 1) else if (keep.size > 2) keep.removeAt(keep.size - 2); break }
            }
        }

        if (keep.size < 2) return Result(raw, IntArray(raw.size) { it })

        // 2) Cada esquina se vuelve una curva
        val out = ArrayList<LatLng>(keep.size * 2); val where = IntArray(raw.size) { -1 }
        fun put(px: Double, py: Double) { out += LatLng(lat0 + py / ky, lng0 + px / kx) }
        for (k in keep.indices) {
            val b = keep[k]
            if (k == 0 || k == keep.size - 1) { where[b] = out.size; out += raw[b]; continue }
            val a = keep[k - 1]; val c = keep[k + 1]; val t = turn(a, b, c)
            if (t < 6 || t > 150 || minOf(len(a, b), len(b, c)) < 0.01) { where[b] = out.size; out += raw[b]; continue }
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
 * El pedazo de la ruta que tienes adelante, en una sola curva suave. Google manda los puntos redondeados al metro y el mapa trae
 * las calles en pedacitos rectos: con el mapa inclinado y de cerca, eso se veía a puros quiebres.
 * La línea y el carro salen de aquí: van exactamente por el mismo lado.
 */
class Track private constructor(private val lat0: Double, private val lng0: Double, private val x: DoubleArray, private val y: DoubleArray, private val along: DoubleArray, private val arc: DoubleArray) {
    private val kx = 111_320.0 * cos(Math.toRadians(lat0))
    val from get() = along.first()
    val to get() = along.last()

    private fun arcAt(m: Double): Double {
        var i = java.util.Arrays.binarySearch(along, m).let { if (it >= 0) it else -it - 2 }.coerceIn(0, along.size - 2)
        while (i < along.size - 2 && along[i + 1] <= along[i]) i++
        val d = along[i + 1] - along[i]
        return if (d <= 0) arc[i] else arc[i] + (arc[i + 1] - arc[i]) * ((m - along[i]) / d).coerceIn(0.0, 1.0)
    }
    private fun spot(s: Double): LatLng {
        val f = (s / CELL).coerceIn(0.0, (x.size - 1).toDouble()); val i = floor(f).toInt().coerceAtMost(x.size - 2); val t = f - i
        return LatLng(lat0 + (y[i] * (1 - t) + y[i + 1] * t) / KY, lng0 + (x[i] * (1 - t) + x[i + 1] * t) / kx)
    }
    /** El punto de la curva que corresponde a [m] metros de la ruta. */
    fun at(m: Double) = spot(arcAt(m))
    /** Dónde va el carro y para dónde mira. */
    fun pose(m: Double): Pair<LatLng, Double> { val s = arcAt(m); val end = (x.size - 1) * CELL; return spot(s) to RouteGeometry.bearing(spot((s - 3).coerceAtLeast(0.0)), spot((s + 4).coerceAtMost(end))).toDouble() }
    fun line(a: Double, b: Double): List<LatLng> {
        val p = arcAt(a); val q = arcAt(b); val out = arrayListOf(spot(p)); var i = floor(p / CELL).toInt() + 1
        while (i * CELL < q - 0.3) { if (i * CELL > p + 0.3) out += spot(i * CELL); i++ }
        if (q > p) out += spot(q)
        return out
    }

    companion object {
        private const val KY = 110_540.0
        private const val CELL = 2.5       // un punto cada tantos metros
        private const val BEND = 1.2       // lo más que se puede correr de la calle por suavizarse
        private val SOFT = doubleArrayOf(20.0, 15.0, 11.0, 8.0, 6.0, 4.5, 3.0, 2.0, 0.0)

        /** [raw]: los puntos en orden, y [at] los metros de ruta de cada uno. */
        fun of(raw: List<LatLng>, at: DoubleArray): Track? {
            if (raw.size < 3 || at.last() - at.first() < 12) return null
            val base = RouteShape.polish(thin(raw, 0.5)).points
            val lat0 = base[0].latitude; val lng0 = base[0].longitude; val kx = 111_320.0 * cos(Math.toRadians(lat0))
            // Puntos parejos a lo largo de la línea
            val bx = DoubleArray(base.size) { (base[it].longitude - lng0) * kx }; val by = DoubleArray(base.size) { (base[it].latitude - lat0) * KY }
            val cum = DoubleArray(base.size); for (i in 1 until base.size) cum[i] = cum[i - 1] + hypot(bx[i] - bx[i - 1], by[i] - by[i - 1])
            if (!cum.last().isFinite() || cum.last() < 8) return null
            val n = (cum.last() / CELL).toInt() + 2
            val px = DoubleArray(n); val py = DoubleArray(n); var j = 0
            for (i in 0 until n) { val s = minOf(i * CELL, cum.last()); while (j < base.size - 2 && cum[j + 1] < s) j++
                val d = cum[j + 1] - cum[j]; val t = if (d > 0) (s - cum[j]) / d else 0.0; px[i] = bx[j] + (bx[j + 1] - bx[j]) * t; py[i] = by[j] + (by[j + 1] - by[j]) * t }
            // Cada punto se suaviza lo más que se pueda sin salirse de la calle: mucho en las rectas, poquito en las esquinas
            fun soft(v: DoubleArray, i: Int, sigma: Double): Double {
                if (sigma <= 0) return v[i]
                val w = (sigma * 2.6 / CELL).toInt(); var sum = v[i]; var all = 1.0
                for (k in 1..w) { val g = Math.exp(-(k * CELL) * (k * CELL) / (2 * sigma * sigma))
                    val a = if (i - k >= 0) v[i - k] else 2 * v[0] - v[minOf(k - i, n - 1)]; val b = if (i + k < n) v[i + k] else 2 * v[n - 1] - v[maxOf(0, 2 * (n - 1) - i - k)]
                    sum += g * (a + b); all += 2 * g }
                return sum / all
            }
            val best = DoubleArray(n) { i -> SOFT.firstOrNull { s -> hypot(soft(px, i, s) - px[i], soft(py, i, s) - py[i]) <= BEND } ?: 0.0 }
            // El cambio de "mucho" a "poquito" también va de a poquitos
            val near = DoubleArray(n) { i -> var m = best[i]; for (k in 1..12) { val room = k * CELL * 0.35; if (i - k >= 0) m = minOf(m, best[i - k] + room); if (i + k < n) m = minOf(m, best[i + k] + room) }; m }
            val x1 = DoubleArray(n) { soft(px, it, near[it]) }; val y1 = DoubleArray(n) { soft(py, it, near[it]) }
            val x = DoubleArray(n) { soft(x1, it, 4.0) }; val y = DoubleArray(n) { soft(y1, it, 4.0) }      // la última lijada
            // A qué altura de la curva queda cada metro de la ruta, siempre hacia adelante
            val arc = DoubleArray(raw.size); var c = 0
            for (i in raw.indices) { val rx = (raw[i].longitude - lng0) * kx; val ry = (raw[i].latitude - lat0) * KY; var bestD = Double.MAX_VALUE; var bestS = c * CELL
                for (k in c until minOf(n - 1, c + 16)) { val vx = x[k + 1] - x[k]; val vy = y[k + 1] - y[k]; val l = vx * vx + vy * vy; val t = if (l > 0) (((rx - x[k]) * vx + (ry - y[k]) * vy) / l).coerceIn(0.0, 1.0) else 0.0
                    val d = hypot(x[k] + vx * t - rx, y[k] + vy * t - ry); if (d < bestD - 1e-6) { bestD = d; bestS = (k + t) * CELL } }
                arc[i] = if (i == 0) bestS else maxOf(arc[i - 1], bestS); c = (arc[i] / CELL).toInt().coerceAtMost(n - 2) }
            return Track(lat0, lng0, x, y, at, arc)
        }

        /** Quita los puntos que no cambian la forma: así una esquina se ve como una sola y no como muchos quiebres. */
        private fun thin(p: List<LatLng>, tol: Double): List<LatLng> {
            val keep = BooleanArray(p.size); keep[0] = true; keep[p.size - 1] = true
            val todo = ArrayDeque<Pair<Int, Int>>(); todo += 0 to p.size - 1
            while (todo.isNotEmpty()) { val (a, b) = todo.removeLast(); var far = tol; var at = -1
                for (i in a + 1 until b) { val d = RouteGeometry.segDist(p[i], p[a], p[b]).first; if (d > far) { far = d; at = i } }
                if (at > 0) { keep[at] = true; todo += a to at; todo += at to b } }
            return p.filterIndexed { i, _ -> keep[i] }
        }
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

    /** La curva de lo que tienes adelante. Se cambia entera: el carro la lee en cada cuadro sin esperar. */
    @Volatile private var track: Track? = null
    // Si no hay curva, se dibuja la calle tal cual
    private fun draw(along: Double) { trace(maxOf(0.0, along - 60), minOf(geo.total, along + AHEAD + 60)).let { (p, m) -> track = runCatching { Track.of(p, m) }.getOrNull() } }
    private fun trackAt(m: Double) = track?.takeIf { m >= it.from && m <= it.to }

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
            if (changed || trackAt((along + AHEAD * .6).coerceAtMost(geo.total)) == null) draw(along)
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
        along.coerceIn(0.0, geo.total).let { m -> trackAt(m)?.let { return it.pose(m) } }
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

    /** Los puntos de la ruta entre [from] y [to], calcados de la calle donde ya se conoce, con los metros de cada uno. */
    private fun trace(from: Double, to: Double): Pair<List<LatLng>, DoubleArray> {
        val out = ArrayList<LatLng>(); val at = ArrayList<Double>(); val pts = geo.points
        fun put(p: LatLng, m: Double) { out += p; at += m }
        val first = geo.at(from, 0.0); put(place(first.snapped, from), from)
        var i = first.segIndex + 1; var k = floor(from / STEP).toInt() + 1
        while (k < n && k * STEP < to) {
            val m = k * STEP
            while (i < pts.size && geo.alongAt(i) <= m) { val q = geo.alongAt(i); if (q > from && (!on[k] || !on[k - 1])) put(place(pts[i], q), q); i++ }
            corner[k - 1]?.let { if (on[k] && m - STEP >= from) put(it, m - STEP / 2) }
            put(place(geo.at(m, 0.0).snapped, m), m); k++
        }
        put(place(geo.at(to, 0.0).snapped, to), to)
        for (q in 1 until at.size) if (at[q] < at[q - 1]) at[q] = at[q - 1]
        return out to at.toDoubleArray()
    }

    /** Lo que se pinta desde [from] metros: la curva suave adelante; más lejos, con menos puntos para no recargar la pantalla. */
    @Synchronized fun line(from: Double, to: Double = geo.total): List<LatLng> {
        // Solo si no hay nada trazado aquí. Un trancón que empieza lejos no mueve la curva que tienes al frente
        if (track == null || from < track!!.from) draw(from)
        val out = ArrayList<LatLng>(); val pts = geo.points; var at0 = from
        val t = track
        if (t != null && from >= t.from && from < t.to) { at0 = minOf(to, t.to); out += t.line(from, at0) } else out += place(geo.at(from, 0.0).snapped, from)
        var i = geo.at(at0, 0.0).segIndex + 1; var lastAt = -1e9
        while (i < pts.size) {
            val at = geo.alongAt(i)
            if (at > to) break
            if (at <= at0 || (at - from > DETAIL && at - lastAt < 35 && i < pts.size - 1)) { i++; continue }
            out += place(pts[i], at); lastAt = at; i++
        }
        if (to < geo.total && to > at0) out += place(geo.at(to, 0.0).snapped, to)
        return out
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
