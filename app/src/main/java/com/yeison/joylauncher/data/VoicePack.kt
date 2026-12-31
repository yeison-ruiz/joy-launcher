package com.yeison.joylauncher.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * La voz natural (Supertonic, funciona sin internet). Se baja una sola vez: si se va el internet o apagas el carro,
 * sigue donde iba. Está lista cuando existe la carpeta final, que solo aparece completa.
 */
object VoicePack {
    const val BYTES = 128_774_318L
    private const val SHA = "82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427"
    private const val SITE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2"
    val FILES = listOf("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx", "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin")

    data class State(val ready: Boolean = false, val text: String = "", val percent: Int = 0)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var running = false

    fun home(c: Context) = File(c.filesDir, "voz")
    fun model(c: Context) = File(home(c), "modelo")
    fun ready(c: Context) = File(model(c), FILES.last()).exists()

    /** Si falta, la va bajando de a poco. Llamarla varias veces no hace daño. */
    fun ensure(c: Context) {
        val app = c.applicationContext
        if (ready(app)) { _state.value = State(true); return }
        hurry = true
        if (running) return
        running = true; hurry = false
        _state.value = State(false, "Empezando a bajar…", (File(home(app), "voz.parte").length() * 100 / BYTES).toInt())
        scope.launch {
            var wait = 15_000L
            try {
                while (!ready(app)) {
                    val why = runCatching { step(app) }.fold({ null }, { it })
                    if (why == null) break
                    _state.value = State(false, when (why) {
                        is NoRoom -> "Falta espacio: libera unos 400 MB"
                        is Broken -> "Llegó dañada, se baja otra vez"
                        else -> "Esperando internet para seguir bajando"
                    }, if (why is Broken) 0 else _state.value.percent)
                    hurry = false; val until = System.currentTimeMillis() + wait      // si tocas «Bajar ahora», no espera
                    while (System.currentTimeMillis() < until && !hurry) delay(500)
                    wait = (wait * 2).coerceAtMost(120_000)
                }
                if (ready(app)) _state.value = State(true)
            } finally { running = false }
        }
    }
    private class NoRoom : Exception()
    private class Broken : Exception()
    @Volatile private var hurry = false
    val busy get() = running

    private fun step(app: Context) {
        val dir = home(app).apply { mkdirs() }; val f = File(dir, "voz.parte")
        if (f.length() < BYTES) {
            if (dir.usableSpace < 420_000_000L - f.length()) throw NoRoom()
            fetch(SITE, f, BYTES) { p -> _state.value = State(false, "Bajando: $p %", p) }
        }
        _state.value = State(false, "Ya bajó. Preparándola, un minutico…", 100)
        if (f.length() != BYTES || sha(f) != SHA) { f.delete(); throw Broken() }
        val tmp = File(dir, "nuevo").apply { deleteRecursively(); mkdirs() }
        f.inputStream().buffered(1 shl 16).use { unpack(it, tmp) }
        if (FILES.any { File(tmp, it).length() == 0L }) { f.delete(); throw Broken() }
        model(app).deleteRecursively()
        if (!tmp.renameTo(model(app))) error("no se pudo guardar")
        f.delete()
    }

    /** Baja [url] siguiendo desde lo que ya haya en [f]. */
    internal fun fetch(url: String, f: File, total: Long, onPercent: (Int) -> Unit) {
        val have = f.length()
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 20_000
        if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
        try {
            val code = c.responseCode
            if (code == 416) { f.delete(); error("reinicia") }
            if (code != 200 && code != 206) error("http $code")
            var n = if (code == 206) have else 0L; var shown = -1
            c.inputStream.use { i -> java.io.FileOutputStream(f, code == 206).use { o ->
                val b = ByteArray(1 shl 16)
                while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); n += k; val p = (n * 100 / total).toInt(); if (p != shown) { shown = p; onPercent(p) } }
            } }
            if (n < total) error("se cortó")
        } finally { c.disconnect() }
    }

    internal fun unpack(src: InputStream, to: File) {
        org.apache.commons.compress.archivers.tar.TarArchiveInputStream(org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(src)).use { t ->
            while (true) {
                val e = t.nextEntry ?: break
                val name = e.name.substringAfterLast('/')       // solo los que se usan, y nunca por fuera de la carpeta
                if (!e.isDirectory && name in FILES) File(to, name).outputStream().use { t.copyTo(it, 1 shl 16) }
            }
        }
    }

    internal fun sha(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; d.update(b, 0, k) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
}

/** La voz natural ocupa unos 350 MB mientras trabaja. En una pantalla de 2 GB, primero están el mapa y la música. */
object VoiceRoom {
    private const val MB = 1024 * 1024L
    /** ¿Cabe sin que Android tenga que cerrar otra app? [floor]: donde Android empieza a cerrarlas. */
    fun fits(free: Long, floor: Long) = free > floor + 380 * MB
    /** Ya cargada y quieta: ¿la suelto? */
    fun letGo(idleMs: Long, free: Long, floor: Long) = idleMs > 12 * 60_000L || (idleMs > 30_000L && free < floor + 150 * MB)
}

/** Lo que la voz natural ya dijo o preparó, guardado como sonido. Lo comparten la app y el servicio de voz. */
class VoiceCache(dir: File, private val max: Long = 90_000_000L) {
    constructor(c: Context) : this(File(VoicePack.home(c), "dicho"))
    private val home = dir.apply { mkdirs() }
    companion object { const val PAUSE = 44_100 * 140 / 1000 * 2 }      // un respiro entre frases
    private val pace = File(home.parentFile, "ritmo")

    private fun file(piece: String) = File(home, MessageDigest.getInstance("SHA-1").digest(("v7-latina|" + piece.lowercase()).toByteArray()).joinToString("") { "%02x".format(it) })
    fun has(piece: String) = file(piece).length() > 0
    fun get(piece: String): ByteArray? = file(piece).let { f -> if (f.length() == 0L) null else runCatching { f.readBytes() }.getOrNull()?.also { f.setLastModified(System.currentTimeMillis()) } }
    /** Todo el texto seguido, si ya está guardado completo. null = falta algo. */
    fun whole(pieces: List<String>): ByteArray? {
        if (pieces.isEmpty() || !pieces.all(::has)) return null
        val out = java.io.ByteArrayOutputStream()
        for ((i, p) in pieces.withIndex()) { if (i > 0) out.write(ByteArray(PAUSE)); out.write(get(p) ?: return null) }
        return out.toByteArray()
    }
    fun put(piece: String, pcm: ByteArray) {
        val f = file(piece); val t = File(home, f.name + ".t")
        runCatching { t.writeBytes(pcm); t.renameTo(f) }
        val all = home.listFiles().orEmpty(); var sum = all.sumOf { it.length() }
        if (sum > max) for (o in all.sortedBy { it.lastModified() }) { if (sum <= max * 3 / 4) break; sum -= o.length(); o.delete() }
    }

    /** Segundos que tarda por cada segundo de sonido en ESTE aparato. null = todavía no se sabe. */
    var rhythm: Float?
        get() = runCatching { pace.readText().toFloat() }.getOrNull()?.takeIf { it > 0f }
        set(v) { runCatching { pace.writeText(v.toString()) } }

    /** Por qué no está hablando la voz natural, para verlo en Ajustes. */
    var note: String
        get() = runCatching { File(home.parentFile, "nota").readText() }.getOrDefault("")
        set(v) { if (v != note) runCatching { File(home.parentFile, "nota").writeText(v) } }

    /** Una respuesta tuya la espera casi siempre: solo se rinde si para arrancar tarda más de [patience] o quedaría un hueco enorme. */
    fun worthWaiting(pieces: List<String>, patience: Long) = startsIn(pieces.take(1)) <= patience && startsIn(pieces) <= patience + 6_000

    /** El silencio más largo que quedaría (al empezar o en la mitad), en ms. 0 = sale de corrido. */
    fun startsIn(pieces: List<String>): Long {
        val r = rhythm; var made = 0f; var played = 0f; var gap = 0f
        for (p in pieces) {
            val s = 0.9f + p.length * 0.066f
            if (!has(p)) made += if (r == null) 1.5f else r * s
            gap = maxOf(gap, made - played); played += s
        }
        return (gap * 1000).toLong()
    }
}

/** Qué se le muestra a Yeison sobre la voz natural en Ajustes. */
enum class NaturalVoice(val button: String?) { GET("Bajar ahora"), COMING(null), WAITING("Intentar ya"), OFF("Usar esta voz"), OPENING(null), ON("Probar"), FAILED("Intentar otra vez");
    companion object {
        fun of(ready: Boolean, busy: Boolean, text: String, chosen: Boolean, connected: Boolean, tried: Boolean) = when {
            !ready && !busy -> GET
            !ready -> if (text.startsWith("Esperando") || text.startsWith("Falta")) WAITING else COMING
            !chosen -> OFF
            connected -> ON
            tried -> FAILED
            else -> OPENING
        }
    }
    fun say(text: String, rhythm: Float?, note: String): String = when (this) {
        GET -> "Suena como una persona. Son 129 MB, una sola vez"
        COMING, WAITING -> text
        OFF -> "Ya está bajada, pero estás usando otra"
        OPENING -> "Ya bajó. Abriéndola…"
        ON -> "Puesta. Funciona sin internet" + (rhythm?.let { " · ritmo %.1f".format(java.util.Locale("es", "CO"), it) } ?: "") + (if (note.isBlank()) "" else " · $note")
        FAILED -> "Está bajada, pero este aparato no la pudo abrir" + (if (note.isBlank()) "" else ": $note")
    }
}
