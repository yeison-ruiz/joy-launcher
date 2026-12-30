package com.yeison.joylauncher.data

/** Las cuentas de la barra de Joy: qué botón pediste y dónde cabe. */
object JoyScene {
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

/** Si la pantalla no da para mover el micrófono sin frenar el mapa, se queda quieto. */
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
