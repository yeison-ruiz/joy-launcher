package com.yeison.joylauncher.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Cámaras de fotomultas. La lista sale de la Agencia Nacional de Seguridad Vial (las autorizadas que están operando);
 * las que tú marcas con la voz se guardan en la tablet.
 * [sides]: desde dónde se llega (rumbo de la cámara hacia las señales que la anuncian). Vacío = cualquier sentido.
 */
data class Camera(val lat: Double, val lng: Double, val limit: Int?, val sides: List<Int>, val own: Boolean = false) {
    val key get() = String.format(Locale.US, "%.5f,%.5f", lat, lng)
}
/** Un tramo vigilado del que no se sabe el punto exacto. */
class CameraZone(val path: List<LatLng>, val limit: Int?)

class CameraWatch(private val cams: List<Camera>, private val zones: List<CameraZone> = emptyList()) {
    /** [meters] null = estás dentro de un tramo vigilado. */
    data class Ahead(val meters: Int?, val limit: Int?)
    data class Say(val voice: String?, val ahead: Ahead?)

    private val said = HashMap<String, Camera>()
    private var zoneIn: CameraZone? = null
    private var zoneMiss = 0
    private var last: Ahead? = null

    /** @param route los puntos de la ruta que vienen (cada ~20 m), o null si vas sin ruta. */
    fun update(lat: Double, lng: Double, bearing: Float?, kmh: Int, route: List<LatLng>? = null): Say {
        if (bearing == null || kmh < 8) return Say(null, last)       // quieto: se queda lo que había
        said.entries.removeAll { meters(lat, lng, it.value.lat, it.value.lng) > 1200 }
        val reach = (kmh / 3.6 * 14).coerceIn(200.0, 500.0)
        var best: Camera? = null; var bestD = Double.MAX_VALUE
        for (c in cams) {
            if (abs(c.lat - lat) > 0.006 || abs(c.lng - lng) > 0.006) continue
            val d = distanceTo(c, lat, lng, bearing, route) ?: continue
            if (d <= reach && d < bestD) { best = c; bestD = d }
        }
        if (best != null) {
            val m = ((bestD / 50).roundToInt() * 50).coerceAtLeast(50)
            last = Ahead(if (bestD < 75) (bestD / 10).roundToInt() * 10 else m, best.limit)
            if (best.key in said) return Say(null, last)
            // En un mismo cruce suele haber varias: se avisa una vez
            val again = said.values.any { meters(it.lat, it.lng, best.lat, best.lng) < 180 }
            said[best.key] = best
            return Say(if (again) null else phrase(if (bestD < 90) null else m, best.limit), last)
        }
        last = null
        return zone(lat, lng, bearing)
    }

    private fun zone(lat: Double, lng: Double, bearing: Float): Say {
        val z = zones.firstOrNull { near(it, lat, lng, bearing) }
        if (z == null) { if (zoneIn != null && ++zoneMiss >= 4) zoneIn = null; if (zoneIn != null) last = Ahead(null, zoneIn!!.limit); return Say(null, last) }
        zoneMiss = 0
        // Ya sabes dónde está (la marcaste): el tramo sobra
        if (cams.any { c -> c.own && z.path.any { meters(c.lat, c.lng, it.latitude, it.longitude) < 300 } }) { zoneIn = null; return Say(null, null) }
        last = Ahead(null, z.limit)
        if (zoneIn === z) return Say(null, last)
        zoneIn = z
        return Say("Ojo, zona de fotomultas." + limitPhrase(z.limit), last)
    }
    private fun near(z: CameraZone, lat: Double, lng: Double, bearing: Float): Boolean {
        for (i in 0 until z.path.size - 1) {
            val a = z.path[i]; val b = z.path[i + 1]; val kx = 111_320.0 * cos(Math.toRadians(lat))
            val ax = (a.longitude - lng) * kx; val ay = (a.latitude - lat) * 110_540; val dx = (b.longitude - a.longitude) * kx; val dy = (b.latitude - a.latitude) * 110_540
            val l = dx * dx + dy * dy; val t = if (l == 0.0) 0.0 else (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0)
            if (hypot(ax + t * dx, ay + t * dy) > 35) continue
            val turn = gap(bearing.toDouble(), Math.toDegrees(Math.atan2(dx, dy)))
            if (turn < 45 || turn > 135) return true                 // vas por la vía, no cruzándola
        }
        return false
    }

    /** Metros hasta la cámara si de verdad vas hacia ella; null si es de otra calle, del otro sentido o ya quedó atrás. */
    private fun distanceTo(c: Camera, lat: Double, lng: Double, bearing: Float, route: List<LatLng>?): Double? {
        if (c.sides.isNotEmpty() && meters(lat, lng, c.lat, c.lng) > 12 && c.sides.none { gap(it.toDouble(), toward(c.lat, c.lng, lat, lng)) <= 75 }) return null
        return ahead(c.lat, c.lng, lat, lng, bearing, route)
    }

    companion object {
        /** Metros hasta un punto de la vía que viene adelante: por la ruta si hay, o derecho. [side]: qué tan corrido puede estar. */
        fun ahead(pLat: Double, pLng: Double, lat: Double, lng: Double, bearing: Float, route: List<LatLng>?, side: Double = 45.0): Double? {
            val d = meters(lat, lng, pLat, pLng)
            if (route != null && route.size >= 2) {
                var along = 0.0; var hit: Double? = null; var close = minOf(side, 40.0)
                for (i in route.indices) {
                    if (i > 0) along += meters(route[i - 1].latitude, route[i - 1].longitude, route[i].latitude, route[i].longitude)
                    val off = meters(route[i].latitude, route[i].longitude, pLat, pLng); if (off < close) { close = off; hit = along }
                }
                return hit?.takeIf { it > 12 }
            }
            val turn = gap(bearing.toDouble(), toward(lat, lng, pLat, pLng))
            if (d < 12 || turn > 70 || d * kotlin.math.sin(Math.toRadians(turn)) > side) return null
            return d
        }
        fun phrase(m: Int?, limit: Int?) = "Ojo, cámara de fotomultas" + (if (m == null) "." else " en $m metros.") + limitPhrase(limit)
        private fun limitPhrase(l: Int?) = if (l == null) "" else " El límite es $l."
        fun meters(a: Double, b: Double, c: Double, d: Double) = hypot((c - a) * 110_540, (d - b) * 111_320 * cos(Math.toRadians(a)))
        fun toward(a: Double, b: Double, c: Double, d: Double) = (Math.toDegrees(Math.atan2((d - b) * cos(Math.toRadians(a)), c - a)) + 360) % 360
        fun gap(a: Double, b: Double) = abs(((a - b) % 360 + 540) % 360 - 180)

        fun parse(lines: Sequence<String>): Pair<List<Camera>, List<CameraZone>> {
            val cams = ArrayList<Camera>(); val zones = ArrayList<CameraZone>()
            for (l in lines) {
                val p = l.trim().split('|')
                if (p.size == 3 && p[0] == "zona") zones += CameraZone(p[2].split(' ').map { q -> q.split(',').let { LatLng(it[0].toDouble(), it[1].toDouble()) } }, p[1].toIntOrNull())
                else if (p.size >= 4) cams += Camera(p[0].toDouble(), p[1].toDouble(), p[2].toIntOrNull(), p[3].split(',').mapNotNull { it.toIntOrNull() }, p.getOrNull(4) == "mia")
            }
            return cams to zones
        }
        fun line(c: Camera) = String.format(Locale.US, "%.6f|%.6f|%s|%s|%s", c.lat, c.lng, c.limit ?: "", c.sides.joinToString(","), if (c.own) "mia" else "")
    }
}

/** Las cámaras guardadas: las oficiales, menos las que dijiste que ya no están, más las tuyas. */
object Cameras {
    private fun sp(c: Context) = c.getSharedPreferences("joy_cameras", Context.MODE_PRIVATE)
    private fun official(c: Context) = runCatching { c.assets.open("camaras.txt").bufferedReader().useLines { CameraWatch.parse(it) } }.getOrDefault(emptyList<Camera>() to emptyList())
    private fun mine(c: Context) = CameraWatch.parse(sp(c).getString("mias", "")!!.lineSequence()).first
    private fun gone(c: Context) = sp(c).getStringSet("quitadas", emptySet())!!

    fun list(c: Context): List<Camera> { val g = gone(c); return official(c).first.filter { it.key !in g } + mine(c) }
    fun watch(c: Context): CameraWatch = CameraWatch(list(c), official(c).second)

    /** "Aquí hay una cámara": avisa la próxima vez que pases por aquí en este mismo sentido. */
    fun add(c: Context, lat: Double, lng: Double, bearing: Float?, limit: Int?) {
        val new = Camera(lat, lng, limit, listOfNotNull(bearing?.let { ((it + 180) % 360).roundToInt() }), own = true)
        val keep = mine(c).filterNot { CameraWatch.meters(it.lat, it.lng, lat, lng) < 120 && (it.sides.isEmpty() || bearing == null || CameraWatch.gap(it.sides[0].toDouble(), new.sides[0].toDouble()) < 60) }
        sp(c).edit().putString("mias", (keep + new).joinToString("\n") { CameraWatch.line(it) }).apply()
    }
    /** "Ya no hay cámara": quita las que estén a menos de 400 m. @return cuántas quitó. */
    fun remove(c: Context, lat: Double, lng: Double): Int {
        fun near(x: Camera) = CameraWatch.meters(x.lat, x.lng, lat, lng) < 400
        val (out, keep) = mine(c).partition(::near); val g = gone(c); val off = official(c).first.filter { near(it) && it.key !in g }
        sp(c).edit().putString("mias", keep.joinToString("\n") { CameraWatch.line(it) }).putStringSet("quitadas", g + off.map { it.key }).apply()
        return out.size + off.size
    }
}

/** Decide cuándo mostrar que vas pasado. Espera un momento para no parpadear con los brincos del GPS. */
class OverSpeed {
    data class State(val show: Boolean, val speak: Boolean)
    private var over = 0; private var under = 0; private var far = 0; private var showing = false; private var spoke = false

    /** Se llama una vez por segundo. */
    fun tick(kmh: Int, limit: Int?): State {
        if (limit == null) { over = 0; under = 0; far = 0; showing = false; spoke = false; return State(false, false) }
        if (kmh >= limit + 3) { over++; under = 0 } else if (kmh <= limit) { under++; over = 0 } else { under = 0; if (!showing) over = 0 }
        if (kmh > limit + 5) far++ else far = 0
        if (over >= 2) showing = true
        if (under >= 2) { showing = false; spoke = false }
        val speak = showing && far >= 3 && !spoke
        if (speak) spoke = true
        return State(showing, speak)
    }
}

/** Lo que se lee en el aviso de la pantalla. */
data class RoadNotice(val limit: Int?, val title: String, val detail: String, val red: Boolean, val camera: Boolean, val hump: Boolean = false) {
    companion object {
        fun of(camera: CameraWatch.Ahead?, over: Boolean, kmh: Int, limit: Int?, hump: HumpWatch.Ahead? = null): RoadNotice? {
            if (camera != null) {
                val l = camera.limit ?: limit; val fast = l != null && kmh >= l + 3
                return RoadNotice(l, if (camera.meters == null) "Zona de fotomultas" else "Cámara a ${camera.meters} m",
                    if (fast) "Vas a $kmh. Bájale a $l" else if (l != null) "Vas bien, a $kmh" else "Fotomultas", fast, true)
            }
            if (over && limit != null && kmh > limit) return RoadNotice(limit, "Vas a $kmh", "El límite aquí es $limit. Bájale", true, false)
            if (hump != null) return RoadNotice(null, if (hump.dip) "Batea" else "Policía acostado", "A ${hump.meters} m", false, false, hump = true)
            return null
        }
    }
}
