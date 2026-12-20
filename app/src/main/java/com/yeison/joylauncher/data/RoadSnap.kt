package com.yeison.joylauncher.data

import android.location.Location
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Sin ruta, el GPS de la pantalla tiene 10–30 m de error y el carro quedaba encima de las casas.
 * Esto "pega" el carro a la calle más cercana (calles de OpenStreetMap, gratis).
 * Solo descarga calles cuando te alejas ~150 m de la última zona: casi no gasta datos.
 */
object RoadSnap {
    private class Road(val pts: List<DoubleArray>)

    private var roads: List<Road> = emptyList()
    private var centerLat = 0.0
    private var centerLng = 0.0
    private var lastFetch = 0L
    private var current: Road? = null

    /** Posición pegada a la calle, o null si no hay calle cerca (p. ej. dentro de un parqueadero). */
    suspend fun snap(lat: Double, lng: Double, bearing: Float?): LatLng? = withContext(Dispatchers.IO) {
        val d = FloatArray(1)
        Location.distanceBetween(lat, lng, centerLat, centerLng, d)
        val now = System.currentTimeMillis()
        if ((roads.isEmpty() || d[0] > 150f) && now - lastFetch > 8_000) {
            lastFetch = now
            runCatching { fetch(lat, lng) }.getOrNull()?.let { roads = it; centerLat = lat; centerLng = lng; current = null }
        }
        if (roads.isEmpty()) return@withContext null
        // Nos quedamos en la misma calle mientras siga cerca (evita saltar a la paralela)
        current?.let { r -> nearest(r, lat, lng)?.let { (p, dist, _) -> if (dist < 20.0) return@withContext p } }
        var best: Triple<LatLng, Double, Double?>? = null
        var bestScore = Double.MAX_VALUE
        var bestRoad: Road? = null
        for (r in roads) {
            val n = nearest(r, lat, lng) ?: continue
            if (n.second > 28.0) continue
            var score = n.second
            val segB = n.third
            if (bearing != null && segB != null) {
                var diff = abs(((bearing - segB) % 180 + 180) % 180)
                if (diff > 90) diff = 180 - diff
                if (diff > 40) score += 25.0
            }
            if (score < bestScore) { bestScore = score; best = n; bestRoad = r }
        }
        current = bestRoad
        best?.first
    }

    private fun fetch(lat: Double, lng: Double): List<Road> {
        val types = "motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link"
        val q = "[out:json][timeout:8];way(around:250,$lat,$lng)[highway~\"^($types)$\"];out geom;"
        val body = "data=" + URLEncoder.encode(q, "UTF-8")
        for (host in listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")) {
            val text = runCatching {
                val c = URL(host).openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 6000; c.readTimeout = 9000
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.setRequestProperty("User-Agent", "JoyLauncher/1.0")
                c.outputStream.use { it.write(body.toByteArray()) }
                if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText()
            }.getOrNull() ?: continue
            val els = JSONObject(text).optJSONArray("elements") ?: return emptyList()
            val out = ArrayList<Road>()
            for (i in 0 until els.length()) {
                val g = els.getJSONObject(i).optJSONArray("geometry") ?: continue
                val pts = (0 until g.length()).map { val p = g.getJSONObject(it); doubleArrayOf(p.getDouble("lat"), p.getDouble("lon")) }
                if (pts.size >= 2) out += Road(pts)
            }
            return out
        }
        return emptyList()
    }

    @Volatile var status: String = "Flecha: esperando GPS"
    private var prevLat = 0.0
    private var prevLng = 0.0

    /**
     * Pega la posición a una de las calles que ya están dibujadas en el mapa (sin internet, al instante).
     * [lines]: calles como listas de [lat, lng]. Se queda en la misma calle mientras sigas en ella.
     */
    fun snapLines(lines: List<List<DoubleArray>>, lat: Double, lng: Double, bearing: Float?): LatLng? {
        var best: LatLng? = null
        var bestScore = Double.MAX_VALUE
        for (pts in lines) {
            if (pts.size < 2) continue
            val r = Road(pts)
            val n = nearest(r, lat, lng) ?: continue
            if (n.second > 45.0) continue
            var score = n.second
            val segB = n.third
            if (bearing != null && segB != null) {
                var diff = abs(((bearing - segB) % 180 + 180) % 180)
                if (diff > 90) diff = 180 - diff
                if (diff > 40) score += 25.0
            }
            // Misma calle de hace un momento: se prefiere (no salta a la paralela ni a la esquina)
            if (prevLat != 0.0) nearest(r, prevLat, prevLng)?.let { if (it.second < 6.0) score -= 8.0 }
            if (score < bestScore) { bestScore = score; best = n.first }
        }
        best?.let { prevLat = it.latitude; prevLng = it.longitude }
        status = if (best != null) "Flecha pegada a la calle ✔ (${lines.size} tramos cerca)"
                 else if (lines.isEmpty()) "Flecha: el mapa no dio calles cerca" else "Flecha: la calle más cercana está a más de 45 m"
        return best
    }

    /** Punto más cercano sobre la calle, distancia en metros y rumbo del tramo. */
    private fun nearest(r: Road, lat: Double, lng: Double): Triple<LatLng, Double, Double?>? {
        val kx = 111_320.0 * cos(Math.toRadians(lat)); val ky = 110_540.0
        var best = Double.MAX_VALUE; var bx0 = 0.0; var by0 = 0.0; var bearing: Double? = null
        for (i in 0 until r.pts.size - 1) {
            val ax = (r.pts[i][1] - lng) * kx; val ay = (r.pts[i][0] - lat) * ky
            val bx = (r.pts[i + 1][1] - lng) * kx; val by = (r.pts[i + 1][0] - lat) * ky
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            val d = sqrt(px * px + py * py)
            if (d < best) { best = d; bx0 = px; by0 = py; bearing = (Math.toDegrees(atan2(dx, dy)) + 360) % 360 }
        }
        if (best == Double.MAX_VALUE) return null
        return Triple(LatLng(lat + by0 / ky, lng + bx0 / kx), best, bearing)
    }
}
