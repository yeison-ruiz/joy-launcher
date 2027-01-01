package com.yeison.joylauncher.data

import android.location.Location
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Límite de velocidad de la calle por donde vas, sacado de OpenStreetMap (gratis).
 * Si la calle no tiene el dato, devuelve null (no inventamos límites).
 */
object SpeedLimit {
    private data class Way(val limit: Int, val pts: List<DoubleArray>)

    private var current: Way? = null
    private var lastQueryAt = 0L
    private var lastQueryLat = 0.0
    private var lastQueryLng = 0.0
    private var nearby: List<Way> = emptyList()

    /** Quindío y Risaralda vienen dentro de la app: salen al instante y sin internet. Se agrupan por cuadros de ~1 km. */
    private var saved: Map<Long, List<Way>> = emptyMap()
    private fun cell(lat: Double, lng: Double) = Math.floor(lat * 100).toLong() * 100_000 + Math.floor(lng * 100).toLong()
    fun load(lines: Sequence<String>) {
        val m = HashMap<Long, ArrayList<Way>>()
        for (l in lines) {
            val p = l.trim().split(' '); if (p.size < 3) continue
            var a = 0; var b = 0
            val pts = (1 until p.size).map { i -> val k = p[i].indexOf(','); a += p[i].substring(0, k).toInt(); b += p[i].substring(k + 1).toInt(); doubleArrayOf(a / 1e5, b / 1e5) }
            val w = Way(p[0].toInt(), pts); val at = HashSet<Long>()
            // Cada tramo queda en todos los cuadros que toca, con 30 m de margen
            for (i in 0 until pts.size - 1) {
                val n = maxOf(1, (maxOf(abs(pts[i + 1][0] - pts[i][0]), abs(pts[i + 1][1] - pts[i][1])) / 0.002).toInt() + 1)
                for (s in 0..n) { val y = pts[i][0] + (pts[i + 1][0] - pts[i][0]) * s / n; val x = pts[i][1] + (pts[i + 1][1] - pts[i][1]) * s / n
                    for (dy in -1..1) for (dx in -1..1) at += cell(y + dy * 3e-4, x + dx * 3e-4) }
            }
            for (k in at) m.getOrPut(k) { ArrayList() } += w
        }
        saved = m
    }
    /** El límite guardado de la calle por donde vas, o null. */
    internal fun savedAt(lat: Double, lng: Double, bearing: Float?): Int? = bestOf(saved[cell(lat, lng)].orEmpty(), lat, lng, bearing)?.limit

    /** Límite en km/h para esta posición y rumbo, o null si no se sabe. */
    suspend fun at(lat: Double, lng: Double, bearing: Float?): Int? = withContext(Dispatchers.IO) {
        // 0) Lo que ya viene guardado
        savedAt(lat, lng, bearing)?.let { current = null; return@withContext it }
        // 1) ¿Seguimos sobre la misma calle? Entonces no hace falta preguntar a internet.
        current?.let { w -> if (distTo(w, lat, lng) < 18.0) return@withContext w.limit }
        // 2) Elegimos entre las calles ya descargadas
        bestOf(nearby, lat, lng, bearing)?.let { current = it; return@withContext it.limit }
        // 3) Pedimos las calles de alrededor (como mucho cada 12 s o si te moviste 300 m)
        val now = System.currentTimeMillis()
        val moved = FloatArray(1).also { Location.distanceBetween(lat, lng, lastQueryLat, lastQueryLng, it) }[0]
        if (moved < 200 && now - lastQueryAt < 90_000) return@withContext null
        lastQueryAt = now; lastQueryLat = lat; lastQueryLng = lng
        nearby = runCatching { fetch(lat, lng) }.getOrDefault(emptyList())
        val best = bestOf(nearby, lat, lng, bearing)
        current = best
        best?.limit
    }

    fun reset() { current = null }

    private fun fetch(lat: Double, lng: Double): List<Way> {
        val q = "[out:json][timeout:8];way(around:120,$lat,$lng)[highway][maxspeed];out tags geom;"
        val body = "data=" + URLEncoder.encode(q, "UTF-8")
        for (host in listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")) {
            val r = runCatching {
                val c = URL(host).openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 6000; c.readTimeout = 9000
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.setRequestProperty("User-Agent", "JoyLauncher/1.0")
                c.outputStream.use { it.write(body.toByteArray()) }
                if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText()
            }.getOrNull() ?: continue
            val els = JSONObject(r).optJSONArray("elements") ?: return emptyList()
            val out = ArrayList<Way>()
            for (i in 0 until els.length()) {
                val e = els.getJSONObject(i)
                val limit = parse(e.optJSONObject("tags")?.optString("maxspeed").orEmpty()) ?: continue
                val g = e.optJSONArray("geometry") ?: continue
                val pts = (0 until g.length()).map { val p = g.getJSONObject(it); doubleArrayOf(p.getDouble("lat"), p.getDouble("lon")) }
                if (pts.size >= 2) out += Way(limit, pts)
            }
            return out
        }
        return emptyList()
    }

    /** "60", "60 km/h", "30 mph", "CO:urban"… → km/h */
    private fun parse(s: String): Int? {
        val t = s.trim().lowercase()
        Regex("^(\\d{1,3})\\s*(km/h|kmh)?$").find(t)?.let { return it.groupValues[1].toInt().takeIf { v -> v in 5..150 } }
        Regex("^(\\d{1,3})\\s*mph$").find(t)?.let { return (it.groupValues[1].toInt() * 1.609).toInt() }
        if (t == "co:urban") return 50
        if (t == "co:school" || t == "co:living_street") return 30
        return null
    }

    private fun bestOf(ways: List<Way>, lat: Double, lng: Double, bearing: Float?): Way? {
        var best: Way? = null
        var bestScore = Double.MAX_VALUE
        for (w in ways) {
            val (d, segBearing) = nearest(w, lat, lng)
            if (d > 22.0) continue
            var score = d
            if (bearing != null && segBearing != null) {
                var diff = abs(((bearing - segBearing) % 180 + 180) % 180)
                if (diff > 90) diff = 180 - diff
                if (diff > 40) score += 40.0 // calle que cruza: casi nunca es la tuya
            }
            if (score < bestScore) { bestScore = score; best = w }
        }
        return best
    }

    private fun distTo(w: Way, lat: Double, lng: Double) = nearest(w, lat, lng).first

    /** Distancia (m) al tramo más cercano de la calle y el rumbo de ese tramo. */
    private fun nearest(w: Way, lat: Double, lng: Double): Pair<Double, Double?> {
        val kx = 111_320.0 * cos(Math.toRadians(lat)); val ky = 110_540.0
        var best = Double.MAX_VALUE; var bearing: Double? = null
        for (i in 0 until w.pts.size - 1) {
            val ax = (w.pts[i][1] - lng) * kx; val ay = (w.pts[i][0] - lat) * ky
            val bx = (w.pts[i + 1][1] - lng) * kx; val by = (w.pts[i + 1][0] - lat) * ky
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            val d = sqrt(px * px + py * py)
            if (d < best) { best = d; bearing = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360 }
        }
        return best to bearing
    }
}
