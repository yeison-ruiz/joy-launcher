package com.yeison.joylauncher.data

/** La tarjeta de velocidad, hora y clima comparte la fila de abajo con Joy (o con el viaje): qué le cabe. */
object Board {
    data class Parts(val weather: Boolean, val label: Boolean)

    private const val EDGES = 38f       // márgenes y el aire entre las dos
    private const val OTHER = 335f      // lo que pide la tarjeta de la derecha
    private const val CLOCK = 208f      // velocidad y hora
    private const val WEATHER = 122f
    private const val LABEL = 70f       // "Parcial nublado"
    private const val TRIP = 96f

    /** @param map ancho del mapa en dp (0 = no se sabe todavía) */
    fun fit(map: Float, trip: Boolean): Parts {
        if (map <= 0f) return Parts(true, true)
        val free = map - EDGES - OTHER - CLOCK - (if (trip) TRIP else 0f)
        return Parts(free >= WEATHER, free >= WEATHER + LABEL)
    }
}
