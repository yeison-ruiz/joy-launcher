package com.yeison.joylauncher.data

/** Qué hacer con el video de la intro si no arranca. Regla pura: la pantalla puede venir despertando y no tener listo el reproductor. */
object IntroVideo {
    enum class Do { WAIT, RETRY, POSTER }

    const val TRIES = 2
    const val PATIENCE_MS = 1700L      // sin un solo cuadro en este tiempo, no va a salir

    /** @param waited ms desde que se intentó  @param seen ya se vio un cuadro  @param failed el reproductor dio error  @param tries intentos hechos */
    fun next(waited: Long, seen: Boolean, failed: Boolean, tries: Int): Do = when {
        seen && !failed -> Do.WAIT
        !failed && waited < PATIENCE_MS -> Do.WAIT
        tries < TRIES && !seen -> Do.RETRY
        else -> Do.POSTER       // la foto final del carro: nunca un fondo negro
    }
}
