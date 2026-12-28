package com.yeison.joylauncher.data
import java.util.Random
import kotlin.math.*

/** Un centro como el de Armenia: cuadras de 70 a 95 m, calles medio torcidas, y el mapa entregado en pedazos. */
class City(seed: Long) {
    private val r = Random(seed)
    val rows = 26; val cols = 22
    private val nn = DoubleArray(rows).also { var a = -900.0; for (i in it.indices) { it[i] = a; a += 62 + r.nextDouble() * 28 } }
    private val ee = DoubleArray(cols).also { var a = -900.0; for (i in it.indices) { it[i] = a; a += 70 + r.nextDouble() * 30 } }
    private val dx = Array(rows) { DoubleArray(cols) { r.nextGaussian() * 4 } }
    private val dy = Array(rows) { DoubleArray(cols) { r.nextGaussian() * 4 } }
    fun at(i: Int, j: Int) = (nn[i] + dy[i][j]) to (ee[j] + dx[i][j])
    /** Pedazos de 2 a 5 cuadras, algunos repetidos y corridos 1 m (así salen de las teselas). */
    val lines: List<List<Pair<Double, Double>>> = buildList {
        fun cut(p: List<Pair<Double, Double>>) { var i = 0
            while (i < p.size - 1) { val k = minOf(p.size - 1, i + 2 + r.nextInt(4)); val part = p.subList(i, k + 1); add(part)
                if (r.nextInt(4) == 0) add(part.map { it.first + 1.0 to it.second - 0.8 }); i = k } }
        for (i in 0 until rows) cut((0 until cols).map { at(i, it) })
        for (j in 0 until cols) cut((0 until rows).map { at(it, j) })
    }
    fun around(n: Double, e: Double, rad: Double) = lines.filter { l -> l.any { hypot(it.first - n, it.second - e) < rad } }
        .map { l -> l.map { (a, b) -> Sim.ll(a, b).let { doubleArrayOf(it.latitude, it.longitude) } } }

    class Fix(val n: Double, val e: Double, val v: Double, val gn: Double, val ge: Double, val acc: Float, val dir: Float?)
    /** [secs] segundos manejando con vueltas y semáforos. El error del GPS se queda pegado a un lado un rato, como el real. */
    fun drive(secs: Int, sigma: Double, turns: Double = 0.3, speedOk: Boolean = true): List<Fix> {
        var i = 12; var j = 10; var di = 1; var dj = 0
        var a = at(i, j); var b = at(i + di, j + dj); var s = 0.0; var v = 8.0; var stop = 0
        var bn = r.nextGaussian() * sigma; var be = r.nextGaussian() * sigma; val k = exp(-1 / 25.0); val q = sqrt(1 - k * k)
        val out = ArrayList<Fix>()
        repeat(secs) {
            if (stop > 0) { stop--; v = 0.0 } else v = (if (v == 0.0) 4.0 else v + r.nextGaussian()).coerceIn(4.0, 13.0)
            var left = v
            while (left > 0) { val d = hypot(b.first - a.first, b.second - a.second)
                if (s + left < d) { s += left; left = 0.0 } else { left -= d - s; s = 0.0; i += di; j += dj
                    if (r.nextDouble() < turns || i + di !in 1 until rows - 1 || j + dj !in 1 until cols - 1) {
                        val opts = listOf(dj to di, -dj to -di).filter { (x, y) -> i + x in 1 until rows - 1 && j + y in 1 until cols - 1 }
                        val o = opts[r.nextInt(opts.size)]; di = o.first; dj = o.second }
                    a = at(i, j); b = at(i + di, j + dj); if (r.nextInt(7) == 0) { stop = 5 + r.nextInt(20); left = 0.0 } } }
            val d = hypot(b.first - a.first, b.second - a.second); val n = a.first + (b.first - a.first) * s / d; val e = a.second + (b.second - a.second) * s / d
            bn = bn * k + r.nextGaussian() * sigma * q; be = be * k + r.nextGaussian() * sigma * q
            val h = (Math.toDegrees(atan2(b.second - a.second, b.first - a.first)) + 360 + r.nextGaussian() * 10).mod(360.0)
            out += Fix(n, e, if (v == 0.0) 0.0 else (v + r.nextGaussian() * 0.7).coerceAtLeast(1.6), n + bn + r.nextGaussian() * 1.5, e + be + r.nextGaussian() * 1.5, (sigma * 1.4).toFloat().coerceAtLeast(4f), if (v > 1.5) h.toFloat() else null)
        }
        return out
    }
}
