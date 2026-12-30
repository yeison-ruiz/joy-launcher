package com.yeison.joylauncher.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Las ondas del reproductor. Son un adorno: no salen del sonido, sino del nombre de la canción,
 * así cada una tiene las suyas y siempre son las mismas.
 */
object SongWave {
    const val MIN = .16f

    /** El alto de cada rayita, de [MIN] a 1. */
    fun bars(song: String, count: Int): FloatArray {
        if (count <= 0) return FloatArray(0)
        val r = Random(song.hashCode()); val a = 2.2f + r.nextFloat() * 1.6f; val b = 5f + r.nextFloat() * 3f; val pa = r.nextFloat() * 6f; val pb = r.nextFloat() * 6f
        val raw = FloatArray(count) { i ->
            val x = i / count.toFloat() * 2 * PI.toFloat()
            val swell = .3f + .45f * abs(sin(x * a / 2 + pa)) + .25f * abs(sin(x * b / 2 + pb))   // sube y baja por partes, como una canción
            swell * (.55f + .45f * r.nextFloat())
        }
        val top = raw.max(); return FloatArray(count) { (raw[it] / top).coerceIn(MIN, 1f) }     // la más alta llega arriba
    }

    /** Cuántas rayitas van llenas. Apenas arranca ya se ve una, y solo se llenan todas al final. */
    fun filled(fraction: Float, count: Int): Int = when {
        count <= 0 || fraction.isNaN() || fraction <= 0f -> 0
        fraction >= 1f -> count
        else -> (fraction * count).toInt().coerceIn(1, maxOf(1, count - 1))
    }
}
