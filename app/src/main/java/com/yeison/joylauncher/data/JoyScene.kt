package com.yeison.joylauncher.data

import kotlin.math.PI
import kotlin.math.sin

/** Las cuentas del paisaje de la barra de Joy: qué hora pinta, cómo van las montañas y cuándo se queda quieto. */
object JoyScene {
    /** Los colores de un momento del día. [star] es qué tan prendidas van las estrellas. */
    data class Palette(val sky: Int, val b1: Int, val b2: Int, val b3: Int, val b4: Int, val b5: Int, val far: Int, val snow: Int, val mid: Int, val near: Int,
                       val road: Int, val disc: Int, val stripe: Int, val ring: Int, val mic: Int, val accent: Int, val star: Float) {
        fun toward(o: Palette, t: Float) = Palette(mix(sky, o.sky, t), mix(b1, o.b1, t), mix(b2, o.b2, t), mix(b3, o.b3, t), mix(b4, o.b4, t), mix(b5, o.b5, t), mix(far, o.far, t),
            mix(snow, o.snow, t), mix(mid, o.mid, t), mix(near, o.near, t), mix(road, o.road, t), mix(disc, o.disc, t), mix(stripe, o.stripe, t), mix(ring, o.ring, t),
            mix(mic, o.mic, t), mix(accent, o.accent, t), star + (o.star - star) * t)
    }
    private fun p(star: Float, vararg c: Long) = c.map { (0xFF000000 or it).toInt() }.let { Palette(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7], it[8], it[9], it[10], it[11], it[12], it[13], it[14], it[15], star) }

    val SUNSET = p(.9f, 0x2B0F22, 0x3C1428, 0x5A1D2E, 0x8C3030, 0xC64E33, 0xE8793F, 0x5C2438, 0xF2B58A, 0x6E2632, 0x431628, 0x1F0A18, 0xF9BE55, 0xE8793F, 0xFFE3A3, 0x2B0F22, 0xF9BE55)
    val NIGHT = p(1f, 0x08131F, 0x0B1B2B, 0x10283B, 0x17394E, 0x205066, 0x2C6A7E, 0x132F42, 0xA9C6CF, 0x0F2A35, 0x0A1D26, 0x050E14, 0xF2EBD6, 0xD9CDAE, 0xFFFBEA, 0x0B1B2B, 0xF2D58A)
    val DAWN = p(.25f, 0x1F3A4D, 0x2A4A5C, 0x4C5F6C, 0x8F7A78, 0xD29A7E, 0xF0BE8E, 0x4B6273, 0xFBE3CF, 0x35594F, 0x1F4038, 0x12262A, 0xFFD98A, 0xF5A86A, 0xFFF2CF, 0x23303C, 0xFFD98A)
    val DAY = p(0f, 0x0E5468, 0x12637A, 0x1B7C92, 0x3A9DAE, 0x6FBDC2, 0xA6D9D2, 0x3E8C93, 0xFFFFFF, 0x2F7A4E, 0x1D5A3A, 0x22333A, 0xFFD23F, 0xF7A928, 0xFFF1B8, 0x0E3B49, 0xFFD23F)

    /** Los cambios de luz: a qué minuto empieza cada uno, y duran [FADE] minutos. */
    private val turns = listOf(4 * 60 + 45 to DAWN, 6 * 60 + 30 to DAY, 16 * 60 + 45 to SUNSET, 18 * 60 + 30 to NIGHT)
    const val FADE = 45

    /** Los colores para el minuto [m] del día. Cambian por pasos de 5 minutos: no se repinta a cada rato. */
    fun at(m: Int): Palette {
        val now = (((m % 1440) + 1440) % 1440) / 5 * 5
        val i = turns.indexOfLast { it.first <= now }
        val to = if (i < 0) NIGHT else turns[i].second
        val t = if (i < 0) 1f else ((now - turns[i].first).toFloat() / FADE).coerceIn(0f, 1f)
        return if (t >= 1f) to else (if (i == 0) NIGHT else turns[i - 1].second).toward(to, t)
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        fun c(s: Int) = ((a ushr s and 255) + ((b ushr s and 255) - (a ushr s and 255)) * t + .5f).toInt().coerceIn(0, 255)
        return (c(24) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    /** Cada cuánto se repite el paisaje. Las montañas empatan justo ahí: pasa sin que se note el corte. */
    const val LOOP = 1200f
    fun hill(x: Float): Float { val a = 2 * PI * x / LOOP; return (158 + 13 * sin(a * 2) + 7 * sin(a * 5 + 1)).toFloat() }
    fun edge(x: Float): Float { val a = 2 * PI * x / LOOP; return (190 + 5 * sin(a * 3 + 2) + 3 * sin(a * 6)).toFloat() }

    /** Qué botón se ilumina con lo que dijiste: 0 casa, 1 gasolina, 2 comer; -1 ninguno. */
    fun chip(heard: String): Int {
        val s = " " + java.text.Normalizer.normalize(heard.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^a-z ]"), "") + " "
        return when {
            listOf("gasolin", "tanquear", " bomba ", "estacion de servicio").any { it in s } -> 1
            listOf("comer ", "restaurante", "almorzar", "almuerzo", "desayun", "comida").any { it in s } -> 2
            listOf(" a casa ", " a la casa ", " para la casa ", " a mi casa ", " para mi casa ", " para casa ").any { it in s } -> 0
            else -> -1
        }
    }

    /** Dónde arranca la barra: donde acaba la tarjeta del clima, y sin tapar el carro, que va en la mitad del mapa. */
    fun start(boardW: Float, mapW: Float) = maxOf(boardW + 28f, minOf(mapW / 2 + CAR, mapW - 14f - MIN_BAR))
    const val CAR = 46f
    const val MIN_BAR = 300f
}

/** Si la pantalla no da para mover el paisaje sin frenar el mapa, el paisaje se queda quieto. */
class SceneLoad {
    var tired = false
        private set
    private var slow = 0
    private var n = 0
    /** Un cuadro más, que tardó [dt] segundos. Los primeros no cuentan: ahí se arma el dibujo. */
    fun frame(dt: Float): Boolean {
        if (tired || ++n <= 4) return tired
        slow = if (dt > SLOW) slow + 2 else maxOf(0, slow - 1)
        if (slow >= 16) tired = true
        return tired
    }
    companion object { const val STEP = .031f; const val SLOW = .075f }
}
