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
 * se veía por la orilla o encima del andén. Aquí se corre suavemente hasta quedar en el centro de la calle dibujada.
 */
class RouteAlign(private val geo: RouteGeometry) {
    private val n = (geo.total / STEP).toInt() + 2
    private val ox = FloatArray(n)     // corrimiento en metros, cada [STEP] metros de ruta
    private val oy = FloatArray(n)

    /** Revisa el pedazo que viene con las calles que hay en memoria. @return si algo se movió y hay que redibujar. */
    @Synchronized fun update(along: Double, g: RoadGraph): Boolean {
        val a = ((along - 60) / STEP).toInt().coerceIn(0, n - 1); val b = ((along + AHEAD) / STEP).toInt().coerceIn(a, n - 1)
        val m = b - a + 1
        val nx = DoubleArray(m); val ny = DoubleArray(m); val d = DoubleArray(m); val w = DoubleArray(m)
        for (i in 0 until m) {
            val at = (a + i) * STEP
            if (at > geo.total) continue
            val p = geo.at(at, 0.0); val x = g.x(p.snapped.longitude); val y = g.y(p.snapped.latitude)
            var best = Double.MAX_VALUE
            for (e in g.near(x, y, REACH)) {
                val diff = RoadGraph.turn(e.heading, p.bearing.toDouble())
                if (minOf(diff, 180 - diff) > 22) continue        // va para otro lado: es una calle que cruza
                val s = e.project(x, y); val dx = e.x(s) - x; val dy = e.y(s) - y; val dist = hypot(dx, dy)
                // Entre dos calzadas, la más parecida a lo que ya se venía corriendo
                val score = dist + 0.5 * hypot(dx - ox[a + i], dy - oy[a + i])
                if (score < best) {
                    best = score
                    // Solo se corre de lado; a lo largo de la calle da lo mismo
                    val h = Math.toRadians(e.heading); nx[i] = cos(h); ny[i] = -Math.sin(h)
                    d[i] = dx * nx[i] + dy * ny[i]; w[i] = 1.0
                }
            }
        }
        // Que cada punto quede sobre su calle, y que el corrimiento cambie de a poquito (sin quiebres)
        val u = DoubleArray(m) { ox[a + it].toDouble() }; val v = DoubleArray(m) { oy[a + it].toDouble() }
        repeat(300) { r ->
            for (k in 0 until m) {
                val i = if (r % 2 == 0) k else m - 1 - k
                var c = PRIOR; var su = 0.0; var sv = 0.0
                if (i > 0) { c += SMOOTH; su += SMOOTH * u[i - 1]; sv += SMOOTH * v[i - 1] }
                if (i < m - 1) { c += SMOOTH; su += SMOOTH * u[i + 1]; sv += SMOOTH * v[i + 1] }
                // (c·I + w·n·nᵀ)·o = s + w·d·n
                val bu = su + w[i] * d[i] * nx[i]; val bv = sv + w[i] * d[i] * ny[i]
                val dot = (nx[i] * bu + ny[i] * bv) * w[i] / (c + w[i])
                u[i] = (bu - dot * nx[i]) / c; v[i] = (bv - dot * ny[i]) / c
            }
        }
        var moved = false
        for (i in 0 until m) {
            if (hypot(u[i] - ox[a + i], v[i] - oy[a + i]) > 0.7) moved = true
            ox[a + i] = u[i].toFloat(); oy[a + i] = v[i].toFloat()
        }
        return moved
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
    @Synchronized fun place(p: LatLng, along: Double): LatLng {
        val f = (along / STEP).coerceIn(0.0, (n - 1).toDouble()); val i = floor(f).toInt().coerceAtMost(n - 2).coerceAtLeast(0); val t = f - i
        val dx = ox[i] * (1 - t) + ox[i + 1] * t; val dy = oy[i] * (1 - t) + oy[i + 1] * t
        if (dx == 0.0 && dy == 0.0) return p
        return LatLng(p.latitude + dy / 110_540.0, p.longitude + dx / (111_320.0 * cos(Math.toRadians(p.latitude))))
    }

    /** Lo que se pinta desde [from] metros: detallado cerca; lejos, con menos puntos para no recargar la pantalla. */
    fun line(from: Double, to: Double = geo.total): List<LatLng> {
        val out = ArrayList<LatLng>(); val pts = geo.points
        var lastAt = -1e9
        val first = geo.at(from, 0.0); out += place(first.snapped, from)
        for (i in first.segIndex + 1 until pts.size) {
            val at = geo.alongAt(i)
            if (at > to) break
            if (at - from > DETAIL && at - lastAt < 35 && i < pts.size - 1) continue
            out += place(pts[i], at); lastAt = at
        }
        if (to < geo.total) out += place(geo.at(to, 0.0).snapped, to)
        return out
    }

    private companion object {
        const val STEP = 6.0
        const val AHEAD = 420.0
        const val REACH = 14.0
        const val SMOOTH = 2.0
        const val PRIOR = 0.004
        const val DETAIL = 4000.0
    }
}
