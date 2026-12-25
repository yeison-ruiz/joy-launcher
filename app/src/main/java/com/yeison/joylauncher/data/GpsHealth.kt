package com.yeison.joylauncher.data

/** Por qué no llega posición del GPS y qué hacer. Sin Android de por medio, para poder probarlo. */
object GpsHealth {
    enum class State { OK, WEAK, STUCK, SILENT }
    enum class Action { NONE, ASSIST, RESTART }

    /** Satélite con señal útil para ubicarse (dB-Hz). */
    const val GOOD_SIGNAL = 22f

    /**
     * @param noFixMs hace cuánto no hay posición
     * @param noSignMs hace cuánto el chip no dice NADA (ni frases ni satélites)
     * @param strong satélites con buena señal
     */
    fun state(noFixMs: Long, noSignMs: Long, strong: Int): State = when {
        noFixMs < 5_000 -> State.OK
        noSignMs > 10_000 -> State.SILENT       // el chip está mudo: trabado o apagado
        strong >= 5 -> State.STUCK              // ve satélites de sobra y no da posición: trabado
        else -> State.WEAK                      // está buscando: no hay señal suficiente
    }

    /** Trabado o mudo: se reinicia. Con poca señal NO: reiniciar le borra lo que lleva buscando; se le ayuda. */
    fun action(state: State, noFixMs: Long, sinceLastMs: Long): Action = when (state) {
        State.OK -> Action.NONE
        State.SILENT -> if (noFixMs > 15_000 && sinceLastMs > 45_000) Action.RESTART else Action.NONE
        State.STUCK -> if (noFixMs > 30_000 && sinceLastMs > 60_000) Action.RESTART else Action.NONE
        State.WEAK -> if (noFixMs > 15_000 && sinceLastMs > 120_000) Action.ASSIST else Action.NONE
    }

    fun text(state: State, seen: Int, strong: Int): String = when (state) {
        State.OK -> "satélites con buena señal: $strong de $seen"
        State.WEAK -> "poca señal: $strong satélites buenos de $seen"
        State.STUCK -> "ve $strong satélites buenos pero no da posición (trabado)"
        State.SILENT -> "el chip no responde"
    }

    /** Aviso sobre el mapa; null = todo bien. */
    fun notice(state: State, noFixMs: Long): String? = when {
        state == State.OK || noFixMs < 8_000 -> null
        state == State.WEAK -> "Sin señal GPS · buscando satélites"
        else -> "GPS trabado · reiniciándolo"
    }
}
