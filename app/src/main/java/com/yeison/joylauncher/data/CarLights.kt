package com.yeison.joylauncher.data

/**
 * ¿Vas frenando? Se deduce de cómo baja la velocidad del GPS (Joy no está conectado al pedal),
 * por eso puede prenderse más o menos un segundo después.
 */
class BrakeSense {
    private val hist = ArrayDeque<Pair<Long, Int>>()
    private var votes = 0
    private var onUntil = 0L
    private var stoppedAt = -1L
    private var moved = false

    /** @param kmh velocidad actual  @param sure false si la velocidad es calculada (hueco del GPS) */
    fun update(now: Long, kmh: Int, sure: Boolean = true): Boolean {
        if (!sure) { hist.clear(); votes = 0; onUntil = 0; stoppedAt = -1; moved = false; return false }
        hist.addLast(now to kmh)
        while (hist.size > 1 && now - hist.first().first > WINDOW + 200) hist.removeFirst()
        if (kmh >= 8) moved = true
        if (kmh <= 1) {
            // Quieto en un semáforo: el pie sigue en el freno. Si se demora mucho, ya parqueaste.
            if (stoppedAt < 0) stoppedAt = now
            if (moved && now - stoppedAt < HOLD_STOPPED) return true
            moved = false
            return false
        }
        stoppedAt = -1
        val old = hist.first()
        val secs = (now - old.first) / 1000.0
        val drop = old.second - kmh
        if (secs >= 1.4 && drop / secs >= RATE && drop >= 5) votes++ else votes = 0
        if (votes >= 2) onUntil = now + 900          // no parpadea entre lectura y lectura
        val before = hist.lastOrNull { now - it.first >= 900 }
        if (before != null && kmh > before.second + 2) onUntil = 0   // aceleraste: se apaga ya
        return now < onUntil
    }

    private companion object {
        const val WINDOW = 2000L
        const val RATE = 3.2            // km/h que pierde cada segundo; soltar el acelerador pierde menos
        const val HOLD_STOPPED = 45_000L
    }
}

/** ¿Ya se ocultó el sol donde estás? Sin internet. */
object Sun {
    /** Altura del sol en grados (negativa = de noche). */
    fun altitude(ms: Long, lat: Double, lng: Double): Double {
        val d = ms / 86_400_000.0 - 10_957.5                       // días desde el 1 de enero de 2000 al mediodía
        val g = Math.toRadians(357.529 + 0.98560028 * d)
        val q = 280.459 + 0.98564736 * d
        val l = Math.toRadians(q + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g))
        val e = Math.toRadians(23.439 - 0.00000036 * d)
        val ra = Math.atan2(Math.cos(e) * Math.sin(l), Math.cos(l))
        val dec = Math.asin(Math.sin(e) * Math.sin(l))
        val sidereal = Math.toRadians((280.46061837 + 360.98564736629 * d + lng) % 360)
        val hour = sidereal - ra
        val la = Math.toRadians(lat)
        return Math.toDegrees(Math.asin(Math.sin(la) * Math.sin(dec) + Math.cos(la) * Math.cos(dec) * Math.cos(hour)))
    }

    /** Las farolas se prenden un poquito antes de que se oculte del todo. */
    fun lampsOn(ms: Long, lat: Double, lng: Double): Boolean = StartRule.clockOk(ms) && altitude(ms, lat, lng) < 1.0
}
