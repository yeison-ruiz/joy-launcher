package com.yeison.joylauncher.data

/**
 * Lee la velocidad que calcula el propio chip GPS (efecto Doppler, muy precisa aunque vayas
 * despacio) de los datos crudos NMEA. Muchas pantallas de carro no se la pasan a las apps en la
 * ubicación normal (llega en 0), pero sí viene en estas frases.
 */
object Nmea {
    /** Velocidad en m/s de una frase $..RMC o $..VTG; null si la frase no trae velocidad válida. */
    fun speedMs(sentence: String): Float? {
        val s = sentence.trim().substringBefore('*')
        if (s.length < 6 || s[0] != '$') return null
        val f = s.split(',')
        val type = f[0].takeLast(3)
        return when (type) {
            "RMC" -> {
                if (f.getOrNull(2) != "A") return null           // A = dato válido, V = sin señal
                val knots = f.getOrNull(7)?.toFloatOrNull() ?: return null
                knots * 0.514444f
            }
            "VTG" -> {
                // Modo N = dato no válido (NMEA 2.3+)
                if (f.getOrNull(9)?.startsWith("N") == true) return null
                f.getOrNull(7)?.toFloatOrNull()?.let { it / 3.6f }
                    ?: f.getOrNull(5)?.toFloatOrNull()?.let { it * 0.514444f }
            }
            else -> null
        }?.takeIf { it in 0f..70f }
    }

    /** Latitud y longitud de una frase $..RMC válida; null si no trae posición. */
    fun position(sentence: String): Pair<Double, Double>? {
        val f = sentence.trim().substringBefore('*').split(',')
        if (!f[0].startsWith("$") || !f[0].endsWith("RMC") || f.getOrNull(2) != "A") return null
        val lat = degrees(f.getOrNull(3), f.getOrNull(4) == "S") ?: return null
        val lng = degrees(f.getOrNull(5), f.getOrNull(6) == "W") ?: return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0 || (lat == 0.0 && lng == 0.0)) return null
        return lat to lng
    }

    /** "0432.0340" (grados y minutos) → 4.5339 */
    private fun degrees(v: String?, negative: Boolean): Double? {
        val n = v?.toDoubleOrNull() ?: return null
        val deg = (n / 100).toInt()
        val r = deg + (n - deg * 100) / 60.0
        return if (negative) -r else r
    }
}
