package com.yeison.joylauncher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Calendar

/** ¿Acabas de prender el carro? Regla pura, sin Android. */
object StartRule {
    const val MIN_OFF_MS = 2 * 60_000L           // menos de dos minutos es un parpadeo, no una prendida
    private const val AGAIN_MS = 90_000L         // al dar arranque algunas pantallas se reinician dos veces

    /**
     * Última señal de vida de la pantalla.
     * @param wall hora del reloj  @param elapsed ms desde que arrancó Android (cuenta dormida)
     * @param uptime ms despierta  @param screenOff si lo último fue apagarse la pantalla
     * @param boot número de arranque de Android (0 = no se sabe)  @param version versión de Joy instalada
     */
    data class Mark(val wall: Long, val elapsed: Long, val uptime: Long, val screenOff: Boolean, val boot: Int = 0, val version: Int = 0)

    /** @param greetedAt hora del reloj del último saludo (0 = nunca) */
    fun shouldGreet(last: Mark?, now: Mark, greetedAt: Long = 0L): Boolean {
        if (last == null) return true                        // primera vez que abres Joy
        if (last.version != now.version) return true         // recién instalada o actualizada
        val restarted = if (last.boot > 0 && now.boot > 0) last.boot != now.boot else now.elapsed < last.elapsed
        if (restarted) return greetedAt == 0L || now.wall - greetedAt !in 0 until AGAIN_MS
        // No se ha reiniciado: manda el reloj interno, que no cambia cuando el internet corrige la hora
        val gap = now.elapsed - last.elapsed
        if (gap < MIN_OFF_MS) return false
        // Se apagó la pantalla o se durmió. Si siguió despierta era que usabas otra app (Waze): ahí no se saluda
        return last.screenOff || gap - (now.uptime - last.uptime) >= MIN_OFF_MS
    }

    /** Recién prendida, algunas pantallas todavía no tienen la hora buena. */
    fun clockOk(wall: Long): Boolean = wall > 1_766_000_000_000L   // diciembre de 2025
}

/** Está pendiente de cuándo se prende la pantalla del carro (arranque de cero o despertar). */
class PowerWatch(context: Context, private val version: Int = com.yeison.joylauncher.BuildConfig.VERSION_CODE) {
    private val app = context.applicationContext
    private val sp = app.getSharedPreferences("joy_power", Context.MODE_PRIVATE)
    private val h = Handler(Looper.getMainLooper())
    private var on = false

    /** Momento (elapsedRealtime) en que se prendió el carro; 0 = nada por saludar. */
    val started = MutableStateFlow(0L)

    private val boot = runCatching { android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }.getOrDefault(0)
    private fun now(off: Boolean) = StartRule.Mark(System.currentTimeMillis(), SystemClock.elapsedRealtime(), SystemClock.uptimeMillis(), off, boot, version)
    private fun last(): StartRule.Mark? =
        if (!sp.contains("wall")) null
        else StartRule.Mark(sp.getLong("wall", 0), sp.getLong("elapsed", 0), sp.getLong("uptime", 0), sp.getBoolean("off", false), sp.getInt("boot", 0), sp.getInt("version", 0))
    private fun save(m: StartRule.Mark) =
        sp.edit().putLong("wall", m.wall).putLong("elapsed", m.elapsed).putLong("uptime", m.uptime).putBoolean("off", m.screenOff)
            .putInt("boot", m.boot).putInt("version", m.version).commit()   // ya mismo: el carro puede cortar la corriente

    /** Se llama al prender, al volver a la app y cada minuto. Primero mira cuánto pasó y después marca. */
    fun touch() {
        val m = now(false)
        if (StartRule.shouldGreet(last(), m, sp.getLong("greeted", 0))) started.value = m.elapsed
        save(m)
    }

    /** Al abrir Joy, antes de dibujar nada: ¿va la intro de primera? [fresh]: se abrió de cero. */
    fun opening(fresh: Boolean): Boolean {
        touch()
        if (fresh && started.value == 0L) started.value = SystemClock.elapsedRealtime()
        return started.value != 0L
    }

    /** Ya se atendió. [greeted]: sí salió el saludo; si no, [why] dice por qué (se ve en Ajustes). */
    fun consume(greeted: Boolean = true, why: String = "") {
        started.value = 0L
        val e = sp.edit().putString("note", if (greeted) "saludó" else "no saludó: $why").putLong("noteAt", System.currentTimeMillis())
        if (greeted) e.putLong("greeted", System.currentTimeMillis())
        e.apply()
    }

    private val beat = object : Runnable {
        override fun run() {
            if (!on) return
            val awake = runCatching { (app.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive }.getOrDefault(true)
            if (awake) touch()
            h.postDelayed(this, 60_000)
        }
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            // Si ya estaba apagada, no se corre la hora en que se apagó
            if (i?.action in OFF) { if (last()?.screenOff != true) save(now(true)) } else touch()
        }
    }

    fun start() {
        if (on) return
        on = true
        runCatching { androidx.core.content.ContextCompat.registerReceiver(app, receiver, IntentFilter().apply { (ON + OFF).forEach { addAction(it) } }, androidx.core.content.ContextCompat.RECEIVER_EXPORTED) }
        touch()
        h.postDelayed(beat, 60_000)
    }

    fun stop() {
        if (!on) return
        on = false
        h.removeCallbacks(beat)
        runCatching { app.unregisterReceiver(receiver) }
    }

    companion object {
        // Además de la pantalla, los avisos de llave (ACC) que usan distintas marcas de radios Android. La que no los tenga, no los manda
        private val ON = listOf(Intent.ACTION_SCREEN_ON, "android.intent.action.ACC_ON", "com.microntek.acc.on", "com.fyt.boot.ACCON", "com.glsx.boot.ACCON",
            "autochips.intent.action.QB_POWERON", "android.intent.action.ACTION_MT_COMMAND_SLEEP_OUT", "com.ts.main.uiwake")
        private val OFF = listOf(Intent.ACTION_SCREEN_OFF, "android.intent.action.ACC_OFF", "com.microntek.acc.off", "com.fyt.boot.ACCOFF", "com.glsx.boot.ACCOFF",
            "autochips.intent.action.QB_POWEROFF", "android.intent.action.ACTION_MT_COMMAND_SLEEP_IN")

        /** "Ver el saludo" en Ajustes. */
        val preview = MutableStateFlow(0)

        /** Qué pasó la última vez que se prendió, para mostrarlo en Ajustes. */
        fun note(c: Context): String {
            val sp = c.getSharedPreferences("joy_power", Context.MODE_PRIVATE)
            val what = sp.getString("note", null) ?: return "Todavía no he notado una prendida"
            val video = sp.getString("video", null)?.let { " · Video: $it" }.orEmpty()
            return "Última prendida: " + java.text.SimpleDateFormat("EEE d, h:mm a", java.util.Locale("es", "CO")).format(java.util.Date(sp.getLong("noteAt", 0))) + ", $what" + video
        }

        /** Cómo le fue al video de la intro. */
        fun video(c: Context, how: String) = c.getSharedPreferences("joy_power", Context.MODE_PRIVATE).edit().putString("video", how).apply()
    }
}

/** Lo que dice Joy al prender el carro. */
object Greeting {
    enum class Moment(val hello: String) { MORNING("Buenos días"), AFTERNOON("Buenas tardes"), NIGHT("Buenas noches"), UNKNOWN("Hola") }

    fun moment(hour: Int): Moment = when (hour) { in 4..11 -> Moment.MORNING; in 12..17 -> Moment.AFTERNOON; else -> Moment.NIGHT }

    /** El saludo de este momento. Sin hora buena, un "Hola". */
    fun now(cal: Calendar = Calendar.getInstance()): Moment = if (StartRule.clockOk(cal.timeInMillis)) moment(cal.get(Calendar.HOUR_OF_DAY)) else Moment.UNKNOWN

    /** Cambia según el día para que no suene siempre igual. */
    fun hello(m: Moment, name: String, day: Int): String = when (Math.floorMod(day, 3)) {
        0 -> "${m.hello}, $name."
        1 -> if (m == Moment.UNKNOWN) "Hola, $name. Listo para salir." else "Hola, $name. ${m.hello}."
        else -> "${m.hello}, $name. Qué bueno verte."
    }

    fun ask(options: List<Departure.Option>, minutes: Int?): String {
        val first = options.firstOrNull() ?: return ""
        if (!first.home) return "¿Para dónde vamos?"
        return "¿Vamos a la casa?" + when { minutes == null -> ""; minutes <= 1 -> " Queda a un minuto."; else -> " Son $minutes minutos." }
    }

    /** De noche habla más pasito. */
    fun volume(hour: Int): Float = if (hour >= 21 || hour < 6) 0.55f else 1f
}

/** A dónde es más probable que vayas ahora. */
object Departure {
    data class Spot(val name: String, val address: String, val lat: Double, val lng: Double)
    data class Visit(val spot: Spot, val at: Long)
    data class Option(val spot: Spot, val home: Boolean)

    const val SAME_M = 200.0     // a menos de esto, es el mismo sitio

    fun dist(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val y = (bLat - aLat) * 110_540.0
        val x = (bLng - aLng) * 111_320.0 * Math.cos(Math.toRadians((aLat + bLat) / 2))
        return Math.hypot(x, y)
    }
    private fun Spot.near(o: Spot, m: Double = SAME_M) = dist(lat, lng, o.lat, o.lng) < m

    /**
     * Si estás por fuera, la casa va de primera. Lo demás se ordena por tu costumbre: lo que más visitas,
     * con más peso el mismo día de la semana y a esa hora. Un sitio sin guardar aparece desde la segunda visita.
     */
    fun options(home: Spot?, saved: List<Spot>, visits: List<Visit>, hereLat: Double?, hereLng: Double?, now: Calendar, max: Int = 3): List<Option> {
        val here = if (hereLat != null && hereLng != null) Spot("", "", hereLat, hereLng) else null
        fun score(s: Spot): Double {
            var sum = 0.0
            for (v in visits) {
                if (!v.spot.near(s)) continue
                val days = (now.timeInMillis - v.at) / 86_400_000.0
                if (days < 0) continue
                val c = (now.clone() as Calendar).apply { timeInMillis = v.at }
                var w = 1.0
                if (c.get(Calendar.DAY_OF_WEEK) == now.get(Calendar.DAY_OF_WEEK)) w += 2.0
                val dh = Math.abs(c.get(Calendar.HOUR_OF_DAY) - now.get(Calendar.HOUR_OF_DAY)).let { minOf(it, 24 - it) }
                if (dh <= 2) w += 1.0
                sum += w * Math.pow(0.5, days / 45)
            }
            return sum
        }
        val pool = ArrayList(saved.filter { home == null || !it.near(home) })
        visits.sortedByDescending { it.at }.forEach { v ->
            if (pool.none { it.near(v.spot) } && (home == null || !v.spot.near(home)) && visits.count { it.spot.near(v.spot) } >= 2) pool += v.spot
        }
        val rest = pool.filter { here == null || !it.near(here) }.sortedByDescending { score(it) }.map { Option(it, false) }
        val first = if (home != null && here != null && !home.near(here)) listOf(Option(home, true)) else emptyList()
        return (first + rest).take(max)
    }

    // ---- Memoria de tus salidas: queda solo en esta pantalla ----
    private const val KEY = "visits"
    private const val KEEP = 200
    private fun sp(c: Context) = c.getSharedPreferences("joy_visits", Context.MODE_PRIVATE)

    fun visits(c: Context): List<Visit> = runCatching {
        val a = org.json.JSONArray(sp(c).getString(KEY, "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Visit(Spot(o.getString("n"), o.optString("a"), o.getDouble("la"), o.getDouble("lo")), o.getLong("t")) }
    }.getOrDefault(emptyList())

    /** El mismo sitio dos veces en 3 horas (recalcular, cancelar y volver a poner) cuenta una sola. */
    fun add(list: List<Visit>, v: Visit): List<Visit> =
        if (list.any { it.spot.near(v.spot) && Math.abs(v.at - it.at) < 3 * 3_600_000L }) list else (list + v).takeLast(KEEP)

    fun record(c: Context, s: Spot, at: Long = System.currentTimeMillis()) {
        if (!StartRule.clockOk(at)) return
        val old = visits(c); val new = add(old, Visit(s, at))
        if (new.size == old.size && new.lastOrNull() == old.lastOrNull()) return
        val a = org.json.JSONArray()
        new.forEach { a.put(org.json.JSONObject().put("n", it.spot.name).put("a", it.spot.address).put("la", it.spot.lat).put("lo", it.spot.lng).put("t", it.at)) }
        sp(c).edit().putString(KEY, a.toString()).apply()
    }

    fun options(c: Context, lat: Double?, lng: Double?, now: Calendar = Calendar.getInstance()): List<Option> {
        fun Place.spot() = Spot(name, address, latLng.latitude, latLng.longitude)
        val saved = Favorites.customs(c).map { Spot(it.name, it.address, it.latLng.latitude, it.latLng.longitude) } +
            listOfNotNull(Favorites.get(c, Favorites.Kind.WORK)?.spot())
        return options(Favorites.get(c, Favorites.Kind.HOME)?.spot(), saved, visits(c), lat, lng, now)
    }
}
