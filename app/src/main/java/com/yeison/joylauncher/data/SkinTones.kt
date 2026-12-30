package com.yeison.joylauncher.data

/** De la luz del paisaje salen los colores de las tarjetas. Cuentas puras: se prueban a toda hora. */
data class SkinTones(val panel: Int, val hill: Int, val low: Int, val line: Int, val dim: Int) {
    data class Sky(val cloud: Boolean, val wet: Boolean, val storm: Boolean, val fog: Boolean)
    companion object {
        const val CREAM = 0xFFF7EFDC.toInt()
        fun of(p: JoyScene.Palette): SkinTones {
            val panel = JoyScene.mix(p.sky, p.b1, .6f); val hill = JoyScene.mix(p.b1, p.b2, .7f)
            return SkinTones(panel, hill, JoyScene.mix(panel, hill, .45f), JoyScene.mix(p.b3, p.b4, .35f), JoyScene.mix(CREAM, hill, .26f))
        }
        /** Los grados de la aguja: 0 abajo a la izquierda, 120 abajo a la derecha. */
        fun needle(speed: Int) = -135f + 270f * (speed / 120f).coerceIn(0f, 1f)
        fun sky(code: Int) = Sky(cloud = code != 0, wet = code in 51..82 || code in 95..99, storm = code in 95..99, fog = code == 45 || code == 48)
    }
}
