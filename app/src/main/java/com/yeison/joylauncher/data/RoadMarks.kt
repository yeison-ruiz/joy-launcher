package com.yeison.joylauncher.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng
import java.util.Locale

/** Lo que hay clavado en la vía: semáforos, policías acostados, bateas y cámaras. */
data class RoadMark(val kind: Kind, val lat: Double, val lng: Double) {
    enum class Kind(val code: String) { LIGHT("s"), HUMP("r"), DIP("b"), CAMERA("c") }
    val key get() = String.format(Locale.US, "%.5f,%.5f", lat, lng)
}

object RoadMarks {
    private fun sp(c: Context) = c.getSharedPreferences("joy_cameras", Context.MODE_PRIVATE)
    fun parse(lines: Sequence<String>): List<RoadMark> = lines.mapNotNull { l -> val p = l.split('|'); val k = RoadMark.Kind.values().firstOrNull { it.code == p[0] }; if (p.size < 3 || k == null) null else RoadMark(k, p[1].toDouble(), p[2].toDouble()) }.toList()
    private fun mine(c: Context) = parse(sp(c).getString("resaltos", "")!!.lineSequence())
    private fun gone(c: Context) = sp(c).getStringSet("resaltos_quitados", emptySet())!!
    private fun official(c: Context) = runCatching { c.assets.open("senales.txt").bufferedReader().useLines { parse(it) } }.getOrDefault(emptyList())

    /** No llamar en el hilo principal. */
    fun all(c: Context): List<RoadMark> { val g = gone(c); return official(c).filter { it.key !in g } + mine(c) + Cameras.list(c).map { RoadMark(RoadMark.Kind.CAMERA, it.lat, it.lng) } }

    fun addHump(c: Context, lat: Double, lng: Double) { val l = mine(c).filterNot { CameraWatch.meters(it.lat, it.lng, lat, lng) < 15 } + RoadMark(RoadMark.Kind.HUMP, lat, lng); save(c, l) }
    /** Quita el más cercano a menos de 120 m. */
    fun removeHump(c: Context, lat: Double, lng: Double): Boolean {
        val m = all(c).filter { it.kind == RoadMark.Kind.HUMP || it.kind == RoadMark.Kind.DIP }.minByOrNull { CameraWatch.meters(it.lat, it.lng, lat, lng) }?.takeIf { CameraWatch.meters(it.lat, it.lng, lat, lng) < 120 } ?: return false
        save(c, mine(c).filter { it.key != m.key }); sp(c).edit().putStringSet("resaltos_quitados", gone(c) + m.key).apply(); return true
    }
    private fun save(c: Context, l: List<RoadMark>) = sp(c).edit().putString("resaltos", l.joinToString("\n") { String.format(Locale.US, "%s|%.6f|%.6f", it.kind.code, it.lat, it.lng) }).apply()
}

/**
 * Policías acostados adelante. Se ven siempre que vengan; hablar, solo si vas rápido y no acaba de hablar:
 * en un barrio hay uno cada cuadra y se volvería insoportable.
 */
class HumpWatch(marks: List<RoadMark>) {
    data class Ahead(val meters: Int, val dip: Boolean)
    data class Say(val voice: String?, val ahead: Ahead?)
    private val humps = marks.filter { it.kind == RoadMark.Kind.HUMP || it.kind == RoadMark.Kind.DIP }
    private val said = HashMap<String, RoadMark>()
    private var quietUntil = 0L

    /** [lat],[lng],[bearing]: donde va el carro en la calle (no el GPS crudo). */
    fun update(lat: Double, lng: Double, bearing: Float?, kmh: Int, now: Long, route: List<LatLng>? = null): Say {
        if (bearing == null || kmh < 20) return Say(null, null)
        said.entries.removeAll { CameraWatch.meters(lat, lng, it.value.lat, it.value.lng) > 400 }
        val reach = (kmh / 3.6 * 7).coerceIn(60.0, 160.0); var best: RoadMark? = null; var d = Double.MAX_VALUE
        for (m in humps) {
            if (Math.abs(m.lat - lat) > 0.002 || Math.abs(m.lng - lng) > 0.002) continue
            val x = CameraWatch.ahead(m.lat, m.lng, lat, lng, bearing, route, side = 16.0) ?: continue
            if (x <= reach && x < d) { d = x; best = m }
        }
        val m = best ?: return Say(null, null); val dip = m.kind == RoadMark.Kind.DIP; val at = Ahead((Math.round(d / 10) * 10).toInt().coerceAtLeast(10), dip)
        if (kmh < 38 || now < quietUntil || m.key in said) return Say(null, at)
        said[m.key] = m; quietUntil = now + 40_000
        return Say(if (dip) "Ojo, batea adelante." else "Policía acostado adelante.", at)
    }
}
