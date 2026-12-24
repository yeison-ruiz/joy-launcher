package com.yeison.joylauncher.media

import android.media.session.PlaybackState

/** Reglas de la barra de música. Sin pantalla ni Android de por medio, para poder probarlas. */
object MusicBar {
    enum class Mode { HIDDEN, ASK_ACCESS, IDLE, FULL, COMPACT }

    /** En ruta manda el mapa: solo sale si hay canción, y en versión compacta. */
    fun mode(hasAccess: Boolean, title: String, navigating: Boolean): Mode = when {
        navigating && (!hasAccess || title.isBlank()) -> Mode.HIDDEN
        !hasAccess -> Mode.ASK_ACCESS
        title.isBlank() -> Mode.IDLE
        navigating -> Mode.COMPACT
        else -> Mode.FULL
    }

    /** Cargando o cambiando de canción también cuenta como sonando: así el botón no parpadea. */
    fun isSounding(state: Int?): Boolean = when (state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
        PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
        else -> false
    }

    /** Qué app mostrar: la que suena; si ninguna suena, la que ya se estaba mostrando; si no, la primera. */
    fun pick(playing: List<Boolean>, current: Int): Int = when {
        playing.isEmpty() -> -1
        current in playing.indices && playing[current] -> current
        playing.any { it } -> playing.indexOf(true)
        current in playing.indices -> current
        else -> 0
    }

    /** Dónde va la canción ahora, sin preguntarle a la otra app. */
    fun position(base: Long, updatedAt: Long, speed: Float, playing: Boolean, now: Long, duration: Long): Long {
        val p = if (playing) base + ((now - updatedAt).coerceAtLeast(0) * speed).toLong() else base
        return if (duration > 0) p.coerceIn(0, duration) else p.coerceAtLeast(0)
    }

    /** Tamaño de la carátula: máximo [max] px por lado, sin deformarla ni agrandarla. */
    fun artSize(w: Int, h: Int, max: Int = 128): Pair<Int, Int> {
        val big = maxOf(w, h)
        if (big <= max || w <= 0 || h <= 0) return w to h
        return (w * max / big).coerceAtLeast(1) to (h * max / big).coerceAtLeast(1)
    }

    // ---- Espacio en pantalla (dp) ----
    const val MARGIN = 14f
    const val GAP = 10f
    const val WIDTH = 340f
    const val MIN_WIDTH = 200f
    const val HEIGHT = 58f
    const val COMPACT_HEIGHT = 50f
    const val BUTTONS = 3 * 52f + 3 * 10f        // buscar, 2D/3D y ajustes
    const val TRIP_WIDTH = 330f
    const val TRIP_HEIGHT = 262f
    const val BANNER_HEIGHT = 104f               // aviso del giro con dos renglones
    private const val STREET_MAX = 240f
    private const val STREET_MIN = 90f

    /** [bar] y [street] en 0 = no se muestran porque no caben. */
    data class Space(val bar: Float, val street: Float)

    /** Reparte el ancho para que la barra no tape los botones, la calle ni la tarjeta del viaje. */
    fun space(mapW: Float, mapH: Float, navigating: Boolean, streetShown: Boolean, musicShown: Boolean): Space {
        if (navigating) {
            if (!musicShown) return Space(0f, 0f)
            val bottom = MARGIN + BANNER_HEIGHT + GAP + COMPACT_HEIGHT
            val tripTop = mapH - MARGIN - TRIP_HEIGHT
            val free = if (bottom + GAP > tripTop) mapW - 2 * MARGIN - TRIP_WIDTH - GAP else mapW - 2 * MARGIN
            val bar = minOf(WIDTH, free)
            return Space(if (bar >= MIN_WIDTH) bar else 0f, 0f)
        }
        val free = mapW - 2 * MARGIN - BUTTONS
        if (!musicShown) return Space(0f, if (streetShown && free >= STREET_MIN) minOf(STREET_MAX, free) else 0f)
        var bar = minOf(WIDTH, free)
        if (bar < MIN_WIDTH) return Space(0f, if (streetShown && free >= STREET_MIN) minOf(STREET_MAX, free) else 0f)
        if (!streetShown) return Space(bar, 0f)
        // La barra cede un poco para que quepa la calle
        val street = minOf(STREET_MAX, maxOf(free - bar - GAP, minOf(120f, free - MIN_WIDTH - 40f - GAP)))
        if (street < STREET_MIN) return Space(bar, 0f)
        bar = minOf(bar, free - street - GAP)
        return Space(bar, street)
    }
}
