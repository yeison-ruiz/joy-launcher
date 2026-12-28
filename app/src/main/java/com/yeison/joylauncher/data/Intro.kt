package com.yeison.joylauncher.data

/** La intro al prender: cuándo se quita sola. Se revisa cada segundo. */
class IntroRule {
    enum class Why { DRIVING, IDLE }
    private var moving = 0
    private var idle = 0

    /** @param busy te está escuchando o estás escogiendo algo: no se quita por quieta */
    fun second(kmh: Int, busy: Boolean): Why? {
        moving = if (kmh >= 10) moving + 1 else 0
        idle = if (busy) 0 else idle + 1
        // Arrancaste sin tocar nada: manda el mapa
        if (moving >= 3) return Why.DRIVING
        return if (idle >= IDLE_S) Why.IDLE else null
    }

    companion object {
        const val IDLE_S = 60

        /** "Casa, Mis papás y 2 más": lo que dice debajo del botón. */
        fun places(names: List<String>): String = when {
            names.isEmpty() -> "Busca o dime a dónde"
            names.size <= 3 -> names.joinToString(", ")
            else -> names.take(2).joinToString(", ") + " y ${names.size - 2} más"
        }
    }
}
