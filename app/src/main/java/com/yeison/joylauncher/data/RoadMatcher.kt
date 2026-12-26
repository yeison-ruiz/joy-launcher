package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pega la flecha a la calle como lo hacen los navegadores de verdad (sin ruta trazada):
 *  1. Guarda en memoria las calles que el mapa ya dibujó alrededor (no depende de internet ni de
 *     que la consulta de ese segundo traiga algo).
 *  2. Para cada lectura del GPS escoge la calle que mejor explica DÓNDE dice el GPS que estás
 *     y DÓNDE deberías estar según tu velocidad y dirección (continuidad: no salta a la paralela).
 *  3. Si un dato del GPS es un brinco, la flecha sigue por la calle según tu velocidad
 *     (unos segundos) en vez de saltar a las casas.
 *  4. Quieto, la flecha no se mueve.
 */
object RoadMatcher {
    private class Line(val pts: List<DoubleArray>, val key: String)

    private val cache = LinkedHashMap<String, Line>()
    private var snapLat = 0.0
    private var snapLng = 0.0
    private var snapHeading: Double? = null
    private var snapAt = 0L
    private var hasSnap = false
    private var rawLat = 0.0
    private var rawLng = 0.0
    private var badCount = 0
    private var snapLine: Line? = null

    /** Cuántas calles hay en memoria. */
    val roadCount: Int @Synchronized get() = cache.size

    @Volatile var status: String = "Flecha: esperando GPS"

    /** Agrega calles del mapa a la memoria (se olvidan las lejanas). */
    @Synchronized fun addLines(lines: List<List<DoubleArray>>, lat: Double, lng: Double) {
        for (pts in lines) {
            if (pts.size < 2) continue
            val a = pts.first(); val b = pts.last()
            val key = "%.5f,%.5f|%.5f,%.5f|%d".format(a[0], a[1], b[0], b[1], pts.size)
            if (!cache.containsKey(key)) cache[key] = Line(pts, key)
        }
        if (cache.size > 600) {
            val it = cache.entries.iterator()
            while (it.hasNext() && cache.size > 400) {
                val p = it.next().value.pts[0]
                if (meters(lat, lng, p[0], p[1]) > 700) it.remove()
            }
        }
    }

    /**
     * @param speed m/s (0 si estás quieto)  @param bearing rumbo del GPS si vas andando
     * @return posición en la calle y rumbo de la calle, o null para usar el GPS tal cual
     */
    @Synchronized fun match(lat: Double, lng: Double, accuracy: Float, speed: Float, bearing: Float?, now: Long): Pair<LatLng, Double>? {
        val dt = if (hasSnap) ((now - snapAt) / 1000.0).coerceIn(0.2, 10.0) else 1.0
        val moving = speed > 1.5f

        // Quieto: la flecha se queda donde estaba (salvo que el GPS se haya ido muy lejos)
        if (hasSnap && !moving && meters(lat, lng, rawLat, rawLng) < 12) {
            snapAt = now
            status = "Flecha quieta sobre la calle ✔"
            return LatLng(snapLat, snapLng) to (snapHeading ?: 0.0)
        }

        // Dónde deberías estar ahora según la velocidad y la dirección que traías
        val pred: DoubleArray? = if (hasSnap && moving && snapHeading != null) {
            val d = speed * dt
            val h = Math.toRadians(snapHeading!!)
            val kx = 111_320.0 * cos(Math.toRadians(snapLat))
            doubleArrayOf(snapLat + d * cos(h) / 110_540.0, snapLng + d * sin(h) / kx)
        } else null

        var best: DoubleArray? = null
        var bestLine: Line? = null
        var bestHeading = 0.0
        var bestScore = Double.MAX_VALUE
        val maxDist = (accuracy.toDouble() * 1.5).coerceIn(25.0, 50.0)
        for (line in cache.values) {
            val n = nearest(line.pts, lat, lng) ?: continue
            if (n.dist > maxDist) continue
            var score = n.dist
            // Dirección: andando, la calle debe ir para donde vas
            val dir = bearing?.toDouble() ?: snapHeading?.takeIf { moving }
            if (dir != null && moving) {
                var diff = abs(((dir - n.heading) % 360 + 360) % 360); if (diff > 180) diff = 360 - diff
                val axis = if (diff > 90) 180 - diff else diff   // la calle sirve en los dos sentidos
                score += when { axis < 25 -> 0.0; axis < 50 -> 10.0; else -> 35.0 }
            }
            // Continuidad: cerca de donde deberías estar
            if (pred != null) score += 0.7 * meters(n.lat, n.lng, pred[0], pred[1])
            else if (hasSnap) score += 0.4 * meters(n.lat, n.lng, snapLat, snapLng)
            if (score < bestScore) {
                bestScore = score; best = doubleArrayOf(n.lat, n.lng); bestLine = line
                // Sentido de la calle según para dónde vas
                val h = n.heading
                val ref = bearing?.toDouble() ?: snapHeading ?: h
                var d2 = abs(((ref - h) % 360 + 360) % 360); if (d2 > 180) d2 = 360 - d2
                bestHeading = if (d2 > 90) (h + 180) % 360 else h
            }
        }

        val b = best
        if (b != null) {
            // ¿Brinco imposible desde la última posición? (más de lo que alcanzas a andar)
            if (hasSnap) {
                val jump = meters(b[0], b[1], snapLat, snapLng)
                val allowed = speed * dt * 2.0 + 20.0
                if (jump > allowed && badCount < (if (moving) 3 else 1)) { badCount++; return keepGoing(pred, now, "Flecha: ignoré un brinco del GPS") }
            }
            badCount = 0
            snapLat = b[0]; snapLng = b[1]; snapHeading = bestHeading; snapAt = now; hasSnap = true; snapLine = bestLine
            rawLat = lat; rawLng = lng
            status = "Flecha pegada a la calle ✔ (${cache.size} calles en memoria)"
            return LatLng(b[0], b[1]) to bestHeading
        }
        // No hay calle cerca del GPS: unos segundos sigue por la calle según tu velocidad
        if (hasSnap && now - snapAt < 4000 && badCount < 4) { badCount++; return keepGoing(pred, now, "Flecha: GPS dudoso, sigo por la calle") }
        hasSnap = false; badCount = 0
        status = if (cache.isEmpty()) "Flecha: el mapa aún no cargó las calles" else "Flecha: no hay calle a menos de ${maxDist.toInt()} m (GPS con ${accuracy.toInt()} m de error)"
        return null
    }

    private fun keepGoing(pred: DoubleArray?, now: Long, why: String): Pair<LatLng, Double> {
        if (pred != null) { snapLat = pred[0]; snapLng = pred[1] }
        snapAt = now
        status = why
        return LatLng(snapLat, snapLng) to (snapHeading ?: 0.0)
    }

    fun reset() { hasSnap = false; badCount = 0; snapLine = null }

    /** Dónde estarás [meters] más adelante, sin salirte de la calle en la que vas. */
    @Synchronized fun ahead(meters: Double): Pair<LatLng, Double>? {
        val h = snapHeading ?: return null
        if (!hasSnap) return null
        val from = LatLng(snapLat, snapLng)
        val pts = snapLine?.pts?.map { LatLng(it[0], it[1]) } ?: return from to h
        var seg = 0; var bd = Double.MAX_VALUE
        for (i in 0 until pts.size - 1) {
            val d = RouteGeometry.segDist(from, pts[i], pts[i + 1]).first
            if (d < bd) { bd = d; seg = i }
        }
        if (bd > 8) return from to h
        var diff = abs(((RouteGeometry.bearing(pts[seg], pts[seg + 1]) - h) % 360 + 360) % 360); if (diff > 180) diff = 360 - diff
        return ArrowMotion.walk(pts, seg, from, meters, forward = diff < 90)
    }

    /** Solo para pruebas: olvida todas las calles. */
    @Synchronized internal fun clearAll() { cache.clear(); reset() }

    private class Near(val lat: Double, val lng: Double, val dist: Double, val heading: Double)

    private fun nearest(pts: List<DoubleArray>, lat: Double, lng: Double): Near? {
        val kx = 111_320.0 * cos(Math.toRadians(lat)); val ky = 110_540.0
        var best = Double.MAX_VALUE; var bx = 0.0; var by = 0.0; var hd = 0.0
        for (i in 0 until pts.size - 1) {
            val ax = (pts[i][1] - lng) * kx; val ay = (pts[i][0] - lat) * ky
            val cx = (pts[i + 1][1] - lng) * kx; val cy = (pts[i + 1][0] - lat) * ky
            val dx = cx - ax; val dy = cy - ay
            val len2 = dx * dx + dy * dy
            if (len2 < 0.01) continue
            val t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            val d = sqrt(px * px + py * py)
            if (d < best) { best = d; bx = px; by = py; hd = (Math.toDegrees(atan2(dx, dy)) + 360) % 360 }
        }
        if (best == Double.MAX_VALUE) return null
        return Near(lat + by / ky, lng + bx / kx, best, hd)
    }

    private fun meters(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val kx = 111_320.0 * cos(Math.toRadians(aLat))
        val dx = (bLng - aLng) * kx; val dy = (bLat - aLat) * 110_540.0
        return sqrt(dx * dx + dy * dy)
    }
}
