package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng

/** Qué ruta se muestra y cuándo se cambia. Regla: tu ruta NO cambia sola; solo si te sales o si tú lo pides. */
object RoutePlan {
    /**
     * ¿[fresh] va por el mismo camino que [current]? Casi todos sus puntos deben estar sobre la actual.
     * (Antes bastaba el 85 %: un desvío pequeño pasaba por "la misma" y el dibujo de la ruta cambiaba solo.)
     */
    fun samePath(fresh: RouteInfo, current: RouteInfo): Boolean {
        if (fresh.points.size < 2 || current.points.size < 2) return false
        val step = maxOf(1, fresh.points.size / 80)
        var near = 0; var total = 0
        var i = 0
        while (i < fresh.points.size) {
            val p = fresh.points[i]
            var best = Double.MAX_VALUE
            for (k in 0 until current.points.size - 1) {
                val d = RouteGeometry.segDist(p, current.points[k], current.points[k + 1]).first
                if (d < best) best = d
                if (best < 30.0) break
            }
            if (best > 60.0) return false   // ni una cuadra distinta: eso ya es otro camino
            if (best < 30.0) near++
            total++; i += step
        }
        return near.toDouble() / total >= 0.97
    }

    /**
     * [mustReplace]: primera vez o te saliste. Si no, solo se acepta la misma ruta con el tráfico al día.
     * Si te saliste y traías ruta, entre las que se demoran casi lo mismo (1 min) gana la que más vuelve a la tuya.
     */
    fun choose(options: List<RouteInfo>, current: RouteInfo?, mustReplace: Boolean): RouteInfo? = when {
        current == null -> options.firstOrNull()
        !mustReplace -> options.firstOrNull { samePath(it, current) } ?: current
        else -> {
            val best = options.firstOrNull()?.seconds ?: 0
            options.filter { it.seconds <= best + 60 }.maxByOrNull { overlap(it, current) }
        }
    }

    /** Qué parte de [fresh] va por encima de [current] (0 a 1). */
    private fun overlap(fresh: RouteInfo, current: RouteInfo): Double {
        if (fresh.points.isEmpty() || current.points.size < 2) return 0.0
        val step = maxOf(1, fresh.points.size / 60)
        val sample = fresh.points.indices step step
        return sample.count { i ->
            (0 until current.points.size - 1).any { k -> RouteGeometry.segDist(fresh.points[i], current.points[k], current.points[k + 1]).first < 30.0 }
        }.toDouble() / sample.count()
    }

    /** Nombre fijo de una maniobra: no cambia al refrescar el tráfico, así no se repite el aviso por voz. */
    fun stepKey(s: Step): String = "%.4f,%.4f,%s".format(java.util.Locale.US, s.start.latitude, s.start.longitude, s.maneuver)
}

/**
 * Sigue el avance por la ruta y decide cuándo de verdad te saliste.
 *  - GPS bueno sobre la ruta: manda el GPS.
 *  - GPS dudoso o que brinca: la flecha sigue por la ruta a la velocidad que traías, y eso NO cuenta como salirse.
 *  - GPS impreciso pero que insiste en que vas MUY lejos de la ruta (más que su propio error): también cuenta, más despacio.
 *    (Antes no contaba nunca, y la flecha seguía sola por la ruta mientras tú ibas por otra calle.)
 *  - Te saliste solo si varias lecturas buenas y seguidas lo dicen Y el carro avanzó de verdad por otro lado.
 */
class RouteTracker(private val geo: RouteGeometry) {
    private var along = 0.0
    private var joined = false        // ¿ya estuviste sobre la ruta?
    private var pace = 0.0            // m/s por la ruta, si el GPS no reporta velocidad
    private var lastAt = 0L
    private var goodAt = 0L
    private var grace = 0             // lecturas buenas que aún no cuentan, justo después de un hueco
    private var elsewhere = 0
    private var leaps = 0
    private var off = 0
    private var vague = 0             // lecturas imprecisas que te ponen lejísimos de la ruta
    private var skips = 0
    private var shiftN = 0.0          // qué tan corrido estaba la primera vez que apareció lejos, en metros
    private var shiftE = 0.0
    private var loose = 0             // lecturas imprecisas sobre la ruta, antes de la primera buena
    private var away = 0              // lecturas lejos de la ruta y además yendo para otro lado
    private var offFrom: LatLng? = null
    private var offAt = 0L

    data class Result(val progress: Progress, val leftRoute: Boolean)

    private var gone = false          // ya se confirmó que te saliste, y no has vuelto

    fun update(p: LatLng, heading: Float?, accuracy: Float?, now: Long = lastAt + 1000, speed: Float? = null, blind: Boolean = false, street: Boolean = false): Result? {
        val r = (if (street) onStreet(p, heading, now, speed) else read(p, heading, accuracy, now, speed, blind)) ?: return null
        if (r.leftRoute) gone = true
        return if (gone) r.copy(progress = r.progress.copy(left = true)) else r
    }

    private var other = 0
    private var otherFrom: LatLng? = null

    /**
     * [p] ya viene del seguidor de calles ([RoadMatcher]), no del GPS crudo: si está sobre la ruta, vas en la ruta; si está en otra calle,
     * vas en otra calle. No hay que adivinar: tres lecturas y 15 m por la otra calle bastan para saber que te saliste.
     */
    private fun onStreet(p: LatLng, heading: Float?, now: Long, speed: Float?): Result? {
        val dt = ((now - lastAt) / 1000.0).coerceIn(0.0, 30.0); lastAt = now; goodAt = now
        val v = speed?.toDouble() ?: pace
        var m = if (!joined) begin(p, heading) ?: return null else geo.near(p, along - 60, along + 80 + v * dt * 1.6, along + v * dt, heading) ?: geo.at(along, RouteGeometry.dist(p, geo.at(along, 0.0).snapped))
        // Más adelante o más atrás por la misma ruta (un hueco, una vuelta): se le cree
        if (joined && m.offRouteMeters > STREET) geo.progress(p, 0, heading)?.let { if (it.offRouteMeters < STREET * .7) m = it }
        if (m.offRouteMeters <= STREET) {
            if (joined && dt > .2) pace = .7 * pace + .3 * ((m.along - along) / dt).coerceIn(0.0, 45.0)
            joined = true; gone = false; other = 0; otherFrom = null; clearOff(); along = m.along
            return Result(geo.at(along, m.offRouteMeters), false)
        }
        // En otra calle: el carro va por esa calle y la ruta lo espera donde la dejaste
        if (!joined) along = m.along
        val from = otherFrom ?: p.also { otherFrom = p }
        if (speed == null || speed >= STILL) other++
        // Ruta recién calculada que arranca unos metros más adelante: se espera a que llegues a ella
        if (!joined && other < 10 && RouteGeometry.dist(p, geo.points.first()) < 90) return Result(geo.at(along, m.offRouteMeters).copy(apart = true, doubtful = true), false)
        // Por una paralela a la ruta puede ser el GPS corrido una cuadra: se espera más antes de cambiarte la ruta
        val side = heading != null && geo.near(p, along - 150, along + 250, along, null)?.let { angle(heading, it.bearing) < 30f && it.offRouteMeters < 110 } == true
        return Result(geo.at(along, m.offRouteMeters).copy(apart = true, doubtful = other < 3), other >= 3 && RouteGeometry.dist(from, p) >= (if (side) 60 else 15))
    }

    private fun read(p: LatLng, heading: Float?, accuracy: Float?, now: Long, speed: Float?, blind: Boolean): Result? {
        val good = accuracy == null || accuracy <= 30f
        val dt = ((now - lastAt) / 1000.0).coerceIn(0.0, 30.0)
        lastAt = now
        val m = if (!joined) begin(p, heading) ?: return null else locate(p, heading, dt, speed)
        val expected = (along + (speed?.toDouble() ?: pace) * dt).coerceAtMost(geo.total)

        // Un salto por la ruta que no alcanzarías a andar (brinco cerca de una esquina) debe repetirse para creerle.
        // Después de un hueco sí se acepta de una: ahí de verdad avanzaste sin que el GPS te viera.
        val gap = goodAt == 0L || now - goodAt > 2500
        if (joined && !gone && good && !gap && m.offRouteMeters <= LEFT && Math.abs(m.along - expected) > 60 && ++leaps < 3) {
            goodAt = now; along = expected
            return Result(geo.at(along, m.offRouteMeters).copy(doubtful = true), false)
        }
        if (good) leaps = 0

        if (good) { if (goodAt > 0L && now - goodAt > 3500) grace = 2; goodAt = now }

        if (m.offRouteMeters <= LEFT) {
            // Un GPS impreciso, o que te pone a media cuadra de la línea, no sabe en qué metro vas: manda tu velocidad y él solo corrige de a poquitos
            val sure = !joined || gone || (good && (gap || m.offRouteMeters < 30))
            val to = if (sure) m.along else expected + (0.3 * (m.along - expected)).coerceIn(-12.0, 12.0)
            if (joined && dt > 0.2 && good) pace = 0.7 * pace + 0.3 * ((to - along) / dt).coerceIn(0.0, 45.0)
            if (m.offRouteMeters < 35) { clearOff(); if (good) { joined = true; grace = 0; gone = false } else if (++loose >= 3) joined = true }
            along = to
            return Result(geo.at(along, m.offRouteMeters).copy(doubtful = !good), false)
        }
        // Lejos de la ruta: mientras no sea seguro que te saliste, la flecha sigue por la ruta
        along = if (joined) expected else m.along
        val here = geo.at(along, m.offRouteMeters)
        // Impreciso: solo dice algo si te pone más lejos que lo que él mismo puede fallar. A ciegas no dice nada.
        val clear = good || (!blind && accuracy != null && m.offRouteMeters > 40 + 1.3 * accuracy)
        if (!clear) return Result(here.copy(doubtful = true), false)
        if (good && grace > 0 && off + vague == 0) { grace--; return Result(here.copy(doubtful = true), false) }
        // Parado no te puedes estar saliendo: es el GPS que se pasea
        if (joined && speed != null && speed < STILL) return Result(here.copy(doubtful = true), false)
        val from = offFrom ?: p.also { offFrom = p; offAt = now; shiftN = north(here, p); shiftE = east(here, p) }
        if (good) off++ else vague++
        val moved = RouteGeometry.dist(from, p)
        // ¿Vas para otro lado que la ruta? Se nota pronto. Si vas paralelo puede ser el GPS corrido: se espera más.
        val dir = heading ?: if (moved > 25) RouteGeometry.bearing(from, p) else here.bearing
        val turned = (-40..40 step 20).all { angle(dir, geo.at(along + it, 0.0).bearing) > 35f }
        // En una esquina el rumbo no cuadra por un instante: tiene que insistir
        if (turned) away++
        // Si te saliste, cada vez quedas más lejos de donde irías por la ruta. Un GPS corrido te pone siempre igual de lejos, andando a la par
        val apart = Math.hypot(north(here, p) - shiftN, east(here, p) - shiftE) >= 25
        val left = moved >= 25 && now - offAt >= 2900 && off + vague / 2 >= (if (turned && away >= 4 && apart) 4 else 13) && (vague == 0 || moved >= 60)
        return Result(here.copy(doubtful = off == 0 && vague < 6), left)
    }

    /** La ruta siempre sale de donde estás: se arranca por el principio, aunque más adelante vuelva a pasar por aquí al lado. */
    private fun begin(p: LatLng, heading: Float?): Progress? =
        (if (geo.points.size < 2) null else geo.near(p, 0.0, 300.0, 0.0, heading))?.takeIf { it.offRouteMeters <= 45 } ?: geo.progress(p, 0, heading)

    /** Busca cerca de donde deberías ir; si ahí no estás, en toda la ruta (tras un hueco puedes ir más adelante). */
    private fun locate(p: LatLng, heading: Float?, dt: Double, speed: Float?): Progress {
        val v = speed?.toDouble() ?: pace
        val expected = along + v * dt
        val n = geo.near(p, along - 200, expected + 150 + v * dt, expected, heading)
        if (n != null && n.offRouteMeters <= 45) { elsewhere = 0; return n }
        val all = geo.progress(p, 0, heading)
        if (all != null && all.offRouteMeters < 30) {
            // Más adelante: puede ser. Más atrás: solo si insiste (una ruta que se cruza consigo misma engaña)
            // Más adelante sin que hubiera hueco: que lo diga dos veces
            if ((all.along >= along && (dt > 2.5 || ++skips >= 2)) || ++elsewhere >= 3) { elsewhere = 0; skips = 0; return all }
        } else { elsewhere = 0; skips = 0 }
        return n ?: all ?: geo.at(along, 0.0)
    }

    private fun north(h: Progress, p: LatLng) = (p.latitude - h.snapped.latitude) * 110_540.0
    private fun east(h: Progress, p: LatLng) = (p.longitude - h.snapped.longitude) * 111_320.0 * Math.cos(Math.toRadians(p.latitude))
    private fun angle(a: Float, b: Float) = Math.abs(((a - b + 540f) % 360f) - 180f)
    private fun clearOff() { off = 0; vague = 0; away = 0; offFrom = null }
    fun rerouted() { clearOff(); other = 0; otherFrom = null }

    private companion object { const val LEFT = 55.0; const val STILL = 1.5f; const val STREET = 22.0 }
}
