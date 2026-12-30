package com.yeison.joylauncher.data

/** Los colores del tablero. Van con el mapa: azul noche con el mapa oscuro, y claros con el mapa de día. */
data class SkinTones(
    val top: Int, val mid: Int, val low: Int,          // la tarjeta, de arriba a abajo
    val shine: Int, val edge: Int, val line: Int,      // el brillo de arriba, el filo de afuera y las rayas
    val text: Int, val dim: Int, val accent: Int,      // letras, letras suaves y lo que resalta
    val fill: Int, val ink: Int,                       // botones dorados y lo que va escrito encima
    val well: Int, val topo: Int, val red: Int,        // huecos, curvas de nivel y alerta
    val railA: Int, val railB: Int, val keyA: Int, val keyB: Int,
) {
    data class Sky(val cloud: Boolean, val wet: Boolean, val storm: Boolean, val fog: Boolean)
    companion object {
        private fun c(v: Long) = (0xFF000000 or v).toInt()
        val NIGHT = SkinTones(c(0x2A3366), c(0x1B2149), c(0x141936), c(0x626EB0), c(0x0C1026), c(0x424D85), c(0xEEF0FB), c(0xA6AEDC), c(0xF2C14E),
            c(0xF2C14E), c(0x241703), c(0x0D112A), c(0x5563B4), c(0xFF8A6B), c(0x0B0E22), c(0x1C2350), c(0x36407C), c(0x1E2553))
        val DAY = SkinTones(c(0xFFFFFF), c(0xF3F5FD), c(0xE2E7F7), c(0xFFFFFF), c(0xA9B3DB), c(0xBAC3E6), c(0x1A2147), c(0x515C8E), c(0x8F5B00),
            c(0xF2C14E), c(0x241703), c(0xD3DAF1), c(0xA3AFDD), c(0xB8331A), c(0xCDD5EF), c(0xEBEEFA), c(0xF3F5FD), c(0xC6CFEC))

        /** Los grados de la aguja: 0 abajo a la izquierda, 120 abajo a la derecha. */
        fun needle(speed: Int) = -135f + 270f * (speed / 120f).coerceIn(0f, 1f)
        fun sky(code: Int) = Sky(cloud = code != 0, wet = code in 51..82 || code in 95..99, storm = code in 95..99, fog = code == 45 || code == 48)

        /** Por dónde va el sol a esta hora (0 sale, 1 se esconde); de noche, la luna. */
        fun arc(minute: Int): Pair<Float, Boolean> {
            val m = ((minute % 1440) + 1440) % 1440; val day = m in 360 until 1080
            return (if (day) (m - 360) / 720f else ((m - 1080 + 1440) % 1440) / 720f) to day
        }

        private val winds = listOf("el norte", "el nororiente", "el oriente", "el suroriente", "el sur", "el suroccidente", "el occidente", "el noroccidente")
        /** Para dónde vas, como se dice aquí. */
        fun toward(degrees: Float): String = "hacia " + winds[((((degrees % 360) + 360) % 360 + 22.5f) / 45f).toInt() % 8]
    }
}
