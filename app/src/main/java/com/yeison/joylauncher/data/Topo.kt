package com.yeison.joylauncher.data

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Las curvas de nivel del fondo, como en un mapa de montaña. Se calculan una vez por tamaño y siempre salen iguales. */
object Topo {
    /** Un cerro: dónde queda (de 0 a 1), qué tan ancho y qué tan alto. */
    data class Peak(val x: Float, val y: Float, val wide: Float, val high: Float)

    /**
     * Los trazos de una tarjeta de [w] x [h] dp: x1, y1, x2, y2 y el nivel de cada uno, uno tras otro.
     * [gap]: cuánta altura hay de una curva a la siguiente.
     */
    fun lines(w: Float, h: Float, seed: Int, peaks: List<Peak>, gap: Float = .13f, cell: Float = 5f): FloatArray {
        val nx = (w / cell).toInt() + 2; val ny = (h / cell).toInt() + 2; val r = java.util.Random(seed.toLong())
        val waves = List(6) { floatArrayOf(22 + r.nextFloat() * 34, r.nextFloat() * 6, 22 + r.nextFloat() * 34, r.nextFloat() * 6) }
        val z = Array(ny) { j -> FloatArray(nx) { i ->
            val x = i * cell; val y = j * cell
            var v = 0f
            for (p in peaks) { val a = (x - p.x * w) / p.wide; val b = (y - p.y * h) / (p.wide * .8f); v += p.high * exp(-(a * a + b * b)) }
            for (q in waves) v += .085f * sin(x / q[0] + q[1]) * cos(y / q[2] + q[3])
            v
        } }
        val out = ArrayList<Float>()
        for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
            val a = z[j][i]; val b = z[j][i + 1]; val c = z[j + 1][i + 1]; val d = z[j + 1][i]
            val lo = kotlin.math.ceil(minOf(a, b, c, d) / gap).toInt(); val hi = kotlin.math.floor(maxOf(a, b, c, d) / gap).toInt()
            for (n in lo..hi) {
                val l = n * gap; val pts = ArrayList<Float>(8)
                fun cut(p: Float, q: Float, x1: Float, y1: Float, x2: Float, y2: Float) { if ((p < l) != (q < l)) { val t = (l - p) / (q - p); pts += (i + x1 + (x2 - x1) * t) * cell; pts += (j + y1 + (y2 - y1) * t) * cell } }
                cut(a, b, 0f, 0f, 1f, 0f); cut(b, c, 1f, 0f, 1f, 1f); cut(c, d, 1f, 1f, 0f, 1f); cut(d, a, 0f, 1f, 0f, 0f)
                var k = 0; while (k + 3 < pts.size) { out += pts[k]; out += pts[k + 1]; out += pts[k + 2]; out += pts[k + 3]; out += n.toFloat(); k += 4 }
            }
        }
        return out.toFloatArray()
    }
}
