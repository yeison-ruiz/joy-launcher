package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Una curva cerrada de la ruta. */
data class Curve(val from: Double, val to: Double, val right: Boolean, val radius: Double, val degrees: Double, val at: LatLng) {
    /** Velocidad cómoda para tomarla (la que no te bota a un lado), en km/h. */
    val easyKmh: Int get() = (Math.sqrt(2.6 * radius) * 3.6).toInt()
    val key: String get() = String.format(Locale.US, "curva-%.4f,%.4f", at.latitude, at.longitude)
}

object Curves {
    private const val STEP = 5.0
    private const val WINDOW = 30.0
    private const val MIN_IN_WINDOW = 38.0     // grados en 30 m: radio de unos 45 m o menos
    private const val MIN_TOTAL = 50.0

    /** Busca las curvas en la forma de la ruta. Sin internet. Las esquinas con giro anunciado no cuentan. */
    fun find(geo: RouteGeometry): List<Curve> {
        val n = (geo.total / STEP).toInt()
        if (n < 12) return emptyList()
        // Rumbo de la vía cada 5 m
        val head = FloatArray(n); val pos = arrayOfNulls<LatLng>(n)
        var prev = geo.at(0.0, 0.0).snapped
        for (i in 0 until n) {
            val p = geo.at((i + 1) * STEP, 0.0).snapped
            head[i] = if (RouteGeometry.dist(prev, p) > 0.5) RouteGeometry.bearing(prev, p) else if (i > 0) head[i - 1] else 0f
            pos[i] = prev; prev = p
        }
        fun turn(a: Int, b: Int) = ((head[b] - head[a] + 540.0) % 360.0) - 180.0
        val w = (WINDOW / STEP).toInt()
        val out = ArrayList<Curve>()
        var i = 0
        while (i + w < n) {
            val t0 = turn(i, i + w)
            if (Math.abs(t0) < MIN_IN_WINDOW) { i++; continue }
            val right = t0 > 0
            var end = i; var max = Math.abs(t0)
            while (end + 1 + w < n) {
                val t = turn(end + 1, end + 1 + w)
                if (Math.abs(t) < MIN_IN_WINDOW * 0.6 || (t > 0) != right) break
                max = maxOf(max, Math.abs(t)); end++
            }
            var sum = 0.0; for (k in i until end + w) sum += turn(k, k + 1)
            val from = i * STEP; val to = (end + w) * STEP
            if (Math.abs(sum) >= MIN_TOTAL && geo.stepIdx.none { s -> geo.alongAt(s) in (from - 25)..(to + 25) })
                out += Curve(from + WINDOW / 3, to, right, maxOf(12.0, WINDOW / Math.toRadians(max)), Math.abs(sum), pos[i]!!)
            i = end + w
        }
        return out
    }
}

/**
 * Decide cuándo avisar de una curva. No es cansón: solo habla si vas más rápido de lo cómodo para ESA curva,
 * con tiempo de frenar, y en una vía llena de curvas lo dice una vez.
 */
class CurveCoach(private val curves: List<Curve>) {
    data class Say(val voice: String?, val banner: String?)
    private var quietUntil = -1.0

    /** @param nextTurn metros al próximo giro anunciado  @param busy Joy está hablando o te está oyendo. */
    fun update(along: Double, kmh: Int, nextTurn: Double, busy: Boolean, said: MutableSet<String>): Say {
        val v = kmh / 3.6
        val c = curves.firstOrNull { it.to > along && it.from > along - 15 } ?: return Say(null, null)
        val d = c.from - along
        val fast = kmh >= 30 && kmh >= c.easyKmh + 10
        val near = d <= maxOf(90.0, v * 8)
        val side = if (c.right) "a la derecha" else "a la izquierda"
        val banner = if (near && kmh >= 20 && (fast || c.key in said))
            (if (c.degrees >= 130) "Curva muy cerrada $side" else "Curva cerrada $side") + if (d > 15) " · ${(d / 10).toInt() * 10} m" else ""
        else null
        if (!fast || !near || d < v * 2.2 || busy || c.key in said) return Say(null, banner)
        if (nextTurn < d + 60 && nextTurn < 250) return Say(null, banner)     // primero el giro
        val many = curves.count { it.from >= c.from && it.from < c.from + 500 } >= 4
        // Ya avisó que venían muchas: solo vuelve a hablar si a esta le vas muy pasado
        if (along < quietUntil && kmh < c.easyKmh + 25) return Say(null, banner)
        said += c.key
        if (many && along >= quietUntil) { quietUntil = along + 1500; return Say("Vienen varias curvas cerradas. Bájale.", banner) }
        return Say((if (c.degrees >= 130) "Curva muy cerrada $side" else "Curva cerrada $side") + ". Bájale.", banner)
    }
}

/** Lluvia en el camino (Open-Meteo, gratis). Es un pronóstico, no un radar: por eso dice "puede". */
object RainAhead {
    data class Stop(val at: LatLng, val minutes: Int, val meters: Double = 0.0)
    /** [meters]: en qué punto de la ruta, desde el inicio. */
    data class Rain(val minutes: Int, val heavy: Boolean, val meters: Double = 0.0)
    const val WET = 0.25           // mm en 15 minutos
    const val HEAVY = 1.5

    /** Puntos de la ruta donde vas a estar en los próximos 75 minutos (el primero es donde estás). */
    fun stops(geo: RouteGeometry, along: Double, metersPerSec: Double): List<Stop> {
        val left = geo.total - along
        if (left < 6000 || metersPerSec <= 1) return emptyList()
        val reach = minOf(left, metersPerSec * 75 * 60)
        val n = (reach / 5000).toInt().coerceIn(2, 6)
        return (0..n).map { i -> val m = reach * i / n; Stop(geo.at(along + m, 0.0).snapped, (m / metersPerSec / 60).toInt(), along + m) }
    }

    fun url(stops: List<Stop>): String {
        fun list(f: (LatLng) -> Double) = stops.joinToString(",") { String.format(Locale.US, "%.3f", f(it.at)) }
        return "https://api.open-meteo.com/v1/forecast?latitude=${list { it.latitude }}&longitude=${list { it.longitude }}" +
            "&minutely_15=precipitation&forecast_minutely_15=8&timeformat=unixtime"
    }

    /** Primera lluvia más adelante; null si no hay o si ya te está lloviendo donde estás. */
    fun read(json: String, stops: List<Stop>, nowSec: Long): Rain? {
        val a = json.trim().let { if (it.startsWith("[")) JSONArray(it) else JSONArray().put(JSONObject(it)) }
        if (a.length() != stops.size) return null
        fun mm(i: Int, at: Long): Double {
            val m = a.getJSONObject(i).getJSONObject("minutely_15")
            val t = m.getJSONArray("time"); val p = m.getJSONArray("precipitation")
            // Cada dato es lo que cayó en los 15 minutos anteriores a su hora
            for (k in 0 until t.length()) if (t.getLong(k) >= at) return if (p.isNull(k)) 0.0 else p.getDouble(k)
            return 0.0
        }
        if (mm(0, nowSec) >= WET) return null
        for (i in 1 until stops.size) {
            val x = mm(i, nowSec + stops[i].minutes * 60L)
            if (x >= WET) return Rain(stops[i].minutes, x >= HEAVY, stops[i].meters)
        }
        return null
    }

    fun phrase(r: Rain): String {
        val mins = maxOf(5, (r.minutes + 2) / 5 * 5)
        return if (r.heavy) "Ojo, en unos $mins minutos puede haber un aguacero en el camino. Ve con calma."
        else "En unos $mins minutos puede estar lloviendo en el camino. Ve con cuidado."
    }

    suspend fun check(stops: List<Stop>): Rain? = withContext(Dispatchers.IO) {
        if (stops.isEmpty()) return@withContext null
        runCatching {
            val c = URL(url(stops)).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            val body = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            read(body, stops, System.currentTimeMillis() / 1000)
        }.getOrNull()
    }
}
