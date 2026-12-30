package com.yeison.joylauncher.data

import android.content.Context
import android.location.Location
import android.os.SystemClock
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * La "caja negra": graba lo que dijo el GPS y dónde se dibujó el carro, para repetir el recorrido exacto en el computador.
 * Solo graba si lo prendes, se apaga sola, y el archivo no sale de la pantalla hasta que tú lo mandes.
 */
object TripLog {
    private const val MAX_MS = 40 * 60_000L
    private const val MAX_BYTES = 8_000_000L
    const val HIDE = 300.0          // metros que se borran al principio y al final

    @Volatile var on = false; private set
    private val _recording = kotlinx.coroutines.flow.MutableStateFlow(false)
    val recording: kotlinx.coroutines.flow.StateFlow<Boolean> = _recording
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "caja-negra").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private var out: java.io.Writer? = null       // solo se toca en [io]
    private var file: File? = null
    private var bytes = 0L
    private var flushed = 0L
    private var endsAt = 0L
    private val seen = HashSet<String>()          // calles ya grabadas (solo en [io])

    private fun raw(c: Context) = File(c.filesDir, "viaje.txt")
    private fun prefs(c: Context) = c.getSharedPreferences("joy_caja", Context.MODE_PRIVATE)
    fun has(c: Context) = raw(c).length() > 0

    fun start(c: Context) { raw(c).delete(); prefs(c).edit().putLong("hasta", System.currentTimeMillis() + MAX_MS).apply(); open(c.applicationContext, MAX_MS) }

    /** Si la pantalla se apagó o la app se reinició a mitad del recorrido, sigue grabando en el mismo archivo. */
    fun resume(c: Context) {
        if (on) return
        val left = prefs(c).getLong("hasta", 0L) - System.currentTimeMillis()
        if (left in 1..MAX_MS && has(c)) open(c.applicationContext, left)
    }

    private fun open(c: Context, left: Long) {
        endsAt = SystemClock.elapsedRealtime() + left
        io.execute { runCatching { file = raw(c); bytes = raw(c).length(); seen.clear(); out = java.io.FileWriter(raw(c), true).buffered() } }
        on = true; _recording.value = true
        add("H", com.yeison.joylauncher.BuildConfig.VERSION_NAME, System.currentTimeMillis())
    }

    fun stop(c: Context) {
        on = false; _recording.value = false
        prefs(c).edit().remove("hasta").apply()
        io.execute { runCatching { out?.close() }; out = null }
    }

    /** Una línea: tipo, hora y datos. Nunca frena a quien la llama ni puede cerrar la app. */
    fun add(kind: String, vararg v: Any?) {
        if (!on) return
        val now = SystemClock.elapsedRealtime()
        if (now > endsAt) { on = false; _recording.value = false; io.execute { runCatching { out?.close() }; out = null }; return }
        io.execute { write(line(kind, now, v)) }
    }
    private fun write(s: String) { runCatching {
        val w = out ?: return
        if (bytes > MAX_BYTES) return
        w.write(s); w.write("\n"); bytes += s.length + 1
        val now = SystemClock.elapsedRealtime(); if (now - flushed > 3000) { flushed = now; w.flush() }     // si se apaga el carro no se pierde
    } }

    fun fix(kind: String, l: Location) {
        if (on) add(kind, l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else null, if (l.hasSpeed()) l.speed else null, if (l.hasBearing()) l.bearing else null, l.provider, l.elapsedRealtimeNanos / 1_000_000L)
    }
    fun route(pts: List<com.google.android.gms.maps.model.LatLng>) { if (on) { val now = SystemClock.elapsedRealtime(); io.execute { write(line("R", now, arrayOf(pack(pts.map { doubleArrayOf(it.latitude, it.longitude) })))) } } }
    /** Las calles que el mapa entregó; cada una se graba una sola vez. */
    fun street(key: String, pts: List<DoubleArray>, oneWay: Boolean) { if (on) { val now = SystemClock.elapsedRealtime(); io.execute { if (seen.add(key)) write(line("S", now, arrayOf(if (oneWay) 1 else 0, pack(pts)))) } } }

    internal fun num(v: Any?): String = when (v) {
        null -> ""
        is Double -> if (v.isFinite()) String.format(Locale.US, "%.6f", v) else "nan"
        is Float -> if (v.isFinite()) String.format(Locale.US, "%.2f", v) else "nan"
        is Boolean -> if (v) "1" else "0"
        else -> v.toString().replace(',', ' ').replace('\n', ' ')
    }
    internal fun line(kind: String, now: Long, v: Array<out Any?>) = buildString { append(kind).append(',').append(now); for (x in v) append(',').append(num(x)) }
    internal fun pack(p: List<DoubleArray>) = p.joinToString(" ") { String.format(Locale.US, "%.6f;%.6f", it[0], it[1]) }

    /** El archivo para mandar, ya sin los primeros ni los últimos [HIDE] metros. null: el recorrido fue muy corto. */
    fun export(c: Context): File? {
        val all = io.submit<List<String>> { runCatching { out?.flush() }; runCatching { raw(c).readLines() }.getOrDefault(emptyList()) }.get()
        val cut = TripTrim.trim(all) ?: return null
        val dir = File(c.cacheDir, "viajes").apply { mkdirs() }
        return File(dir, "viaje-joy.txt").apply { writeText(cut.joinToString("\n") + "\n") }
    }
}

/** Borra del recorrido de dónde saliste y a dónde llegaste. */
object TripTrim {
    private val PLACES = setOf("g", "f", "n", "L", "C")
    private fun place(s: String): DoubleArray? {
        val p = s.split(',', limit = 5); if (p.size < 4 || p[0] !in PLACES) return null
        val la = p[2].toDoubleOrNull() ?: return null; val ln = p[3].toDoubleOrNull() ?: return null
        return doubleArrayOf(la, ln)
    }
    private fun far(a: DoubleArray, b: DoubleArray): Boolean {
        val dy = (a[0] - b[0]) * 110_540.0; val dx = (a[1] - b[1]) * 111_320.0 * Math.cos(Math.toRadians(a[0]))
        return dx * dx + dy * dy > TripLog.HIDE * TripLog.HIDE
    }
    private fun unpack(s: String) = s.split(' ').mapNotNull { q -> q.split(';').let { if (it.size == 2) doubleArrayOf(it[0].toDoubleOrNull() ?: return@mapNotNull null, it[1].toDoubleOrNull() ?: return@mapNotNull null) else null } }

    fun trim(lines: List<String>): List<String>? {
        val at = lines.map(::place)
        // De dónde sales y a dónde llegas lo dice el GPS crudo, no la posición guardada de la vez pasada
        val raw = lines.indices.filter { at[it] != null && lines[it][0] in "gfn" }.ifEmpty { return null }
        val a = at[raw.first()]!!; val b = at[raw.last()]!!
        val i0 = raw.firstOrNull { far(at[it]!!, a) } ?: return null
        val i1 = raw.lastOrNull { far(at[it]!!, b) } ?: return null
        if (i1 <= i0) return null
        fun shows(q: DoubleArray) = far(q, a) && far(q, b)
        return lines.filterIndexed { i, s -> when (s.substringBefore(',')) { "H", "R", "S" -> true; else -> i in i0..i1 && (at[i]?.let(::shows) ?: true) } }.mapNotNull { s ->
            when (s.substringBefore(',')) {
                "S" -> s.takeIf { l -> unpack(l.substringAfterLast(',')).let { q -> q.isNotEmpty() && q.all(::shows) } }
                "R" -> {
                    val q = unpack(s.substringAfterLast(',')); val end = q.lastOrNull() ?: return@mapNotNull null
                    val k = q.dropWhile { !shows(it) }.dropLastWhile { !shows(it) || !far(it, end) }
                    if (k.size < 2) null else s.substringBeforeLast(',') + "," + TripLog.pack(k)
                }
                else -> s
            }
        }
    }
}

/**
 * Pasa el archivo de la pantalla al celular sin cables: el celular comparte el internet, así que están en la misma red.
 * Solo responde a la dirección con el código, y se apaga al cerrar la ventana.
 */
class TripShare(private val file: File) {
    private val code = 1000 + java.security.SecureRandom().nextInt(9000)
    private var server: java.net.ServerSocket? = null
    var trouble = ""; private set

    /** @return la dirección para escribir en el celular, o null si la pantalla no está en ninguna red. */
    fun start(): String? = runCatching {
        val ip = java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.filter { !it.name.startsWith("rmnet") && !it.name.startsWith("dummy") }.sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && !it.isLinkLocalAddress } ?: return null
        // Si otra app ya usa ese puerto, se prueba con otro
        val s = listOf(8080, 8181, 0).firstNotNullOf { p -> runCatching { java.net.ServerSocket(p, 4, ip) }.getOrNull() }; server = s
        Thread({ while (!s.isClosed) runCatching { s.accept().use { serve(it) } } }, "mandar-viaje").apply { isDaemon = true }.start()
        "${ip.hostAddress}:${s.localPort}/$code"
    }.onFailure { trouble = it.toString() }.getOrNull()

    private fun serve(c: java.net.Socket) {
        c.soTimeout = 4000
        val ask = c.getInputStream().bufferedReader().readLine().orEmpty(); val o = c.getOutputStream()
        if (!ask.startsWith("GET /$code ")) { o.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
        o.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Disposition: attachment; filename=\"viaje-joy.txt\"\r\nContent-Length: ${file.length()}\r\nConnection: close\r\n\r\n".toByteArray())
        file.inputStream().use { it.copyTo(o) }; o.flush()
    }
    fun stop() { runCatching { server?.close() }; server = null }
}
