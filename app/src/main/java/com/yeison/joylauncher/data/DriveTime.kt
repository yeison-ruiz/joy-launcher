package com.yeison.joylauncher.data

import android.content.Context

/**
 * Cuánto llevas manejando sin descansar de verdad. Un trancón o un semáforo no son descanso;
 * parar 15 minutos (o tener el carro apagado ese rato) sí, y la cuenta vuelve a cero.
 */
class DriveTime(var state: State = State()) {
    /** [drivenMs] manejado · [lastMoveAt] última vez andando · [tickAt] última revisada · [told] avisos dados (horas del reloj, ms). */
    data class State(val drivenMs: Long = 0, val lastMoveAt: Long = 0, val tickAt: Long = 0, val told: Int = 0, val toldAtDriven: Long = 0)

    /** Se llama cada pocos segundos. @return true cuando toca proponer una parada. */
    fun tick(now: Long, kmh: Int, hour: Int): Boolean {
        var s = state
        val dt = now - s.tickAt
        // Reloj corregido por el internet (salto raro): no se suma ni se borra nada
        if (s.tickAt > 0 && (dt < 0 || dt > 24 * HOUR)) { state = if (dt < 0) s.copy(tickAt = now, lastMoveAt = minOf(s.lastMoveAt, now)) else State(tickAt = now); return false }
        val moving = kmh >= 5
        if (s.lastMoveAt > 0 && now - s.lastMoveAt >= REST) s = State()
        // Entre revisadas seguidas se suma todo (también los semáforos); si Joy estuvo cerrado un momento, solo hasta un minuto
        if (s.lastMoveAt > 0 || moving) s = s.copy(drivenMs = s.drivenMs + if (s.tickAt > 0 && s.lastMoveAt > 0) minOf(dt, 60_000L) else 0)
        if (moving) s = s.copy(lastMoveAt = now)
        s = s.copy(tickAt = now)
        val goal = if (s.told == 0) (if (hour >= 22 || hour < 5) NIGHT else DAY) else s.toldAtDriven + AGAIN
        val due = moving && s.drivenMs >= goal
        state = s
        return due
    }

    /** Ya se lo dijiste: el siguiente aviso es dentro de 45 minutos. */
    fun told() { state = state.copy(told = state.told + 1, toldAtDriven = state.drivenMs) }

    fun phrase(hour: Int): String {
        val m = (state.drivenMs / 60_000).toInt()
        val h = m / 60; val half = m % 60 in 20..44
        val time = when { h == 0 -> "un buen rato"; h == 1 -> if (half) "una hora y media" else "más de una hora"
            else -> "$h horas" + if (half) " y media" else "" }
        return "Llevas $time manejando" + (if (state.told > 0) " sin descansar" else "") + ". " +
            if (hour >= 19 || hour < 5) "¿Paramos a descansar un momento?" else "¿Paramos por un tinto?"
    }

    fun save(c: Context) = c.getSharedPreferences("joy_drive", Context.MODE_PRIVATE).edit().putLong("d", state.drivenMs).putLong("m", state.lastMoveAt)
        .putLong("t", state.tickAt).putInt("n", state.told).putLong("nd", state.toldAtDriven).apply()

    companion object {
        const val HOUR = 3_600_000L
        const val DAY = 2 * HOUR
        const val NIGHT = 90 * 60_000L       // de noche el cuerpo aguanta menos
        const val AGAIN = 45 * 60_000L
        const val REST = 15 * 60_000L

        fun load(c: Context): DriveTime = c.getSharedPreferences("joy_drive", Context.MODE_PRIVATE).let {
            DriveTime(State(it.getLong("d", 0), it.getLong("m", 0), it.getLong("t", 0), it.getInt("n", 0), it.getLong("nd", 0))) }
    }
}
