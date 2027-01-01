package com.yeison.joylauncher.data

import android.content.Context
import android.speech.tts.TextToSpeech
import com.google.android.gms.maps.model.LatLng
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class Step(val instruction: String, val maneuver: String, val start: LatLng)
data class TrafficSpan(val startIdx: Int, val endIdx: Int, val speed: String)

/** Dónde vas dentro de la ruta. */
data class Progress(
    val segIndex: Int,          // segmento de la polilínea en el que vas
    val snapped: LatLng,        // tu posición pegada a la ruta
    val offRouteMeters: Double,
    val remainingMeters: Double,
    val nextStep: Int,          // índice del próximo paso (maniobra), -1 si no hay
    val metersToNext: Double,
    val bearing: Float,         // dirección de la ruta en tu posición
    val along: Double = 0.0,    // metros recorridos desde el inicio de la ruta
    val left: Boolean = false,  // ya es seguro que te saliste de la ruta
    val doubtful: Boolean = false, // GPS dudoso: posición calculada con tu velocidad, no sirve para decir que te saliste
    val apart: Boolean = false,    // el seguidor de calles te tiene ahora mismo en una calle que no es de la ruta
)

/** Cálculos sobre la polilínea (aproximación plana, precisa a escala de ciudad). */
class RouteGeometry(val points: List<LatLng>, steps: List<Step>) {
    private val cum = DoubleArray(points.size)
    val total: Double
    val stepIdx: IntArray

    init {
        for (i in 1 until points.size) cum[i] = cum[i - 1] + dist(points[i - 1], points[i])
        total = if (points.isEmpty()) 0.0 else cum[points.size - 1]
        // Las maniobras vienen en orden: cada una se busca de la anterior en adelante
        var from = 0
        stepIdx = IntArray(steps.size) { s -> nearestVertex(steps[s].start, from).also { from = it } }
    }

    private fun nearestVertex(p: LatLng, from: Int): Int {
        var best = from
        var bestD = Double.MAX_VALUE
        for (i in from until points.size) {
            // La ruta trae miles de puntos: apenas se encuentra y se pasa de largo, no se sigue buscando
            if (bestD < 15.0 && cum[i] - cum[best] > 150) break
            val d = dist(points[i], p)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** Metros desde el inicio de la ruta hasta el punto [idx]. */
    fun alongAt(idx: Int): Double = if (points.isEmpty()) 0.0 else cum[idx.coerceIn(0, points.size - 1)]

    fun progress(p: LatLng, lastSeg: Int, heading: Float? = null): Progress? {
        if (points.size < 2) return null
        var bestSeg = 0
        var bestD = Double.MAX_VALUE
        var bestT = 0.0
        var bestScore = Double.MAX_VALUE
        // Buscamos cerca del último segmento conocido para no "saltar" a otra parte de la ruta
        val from = (lastSeg - 3).coerceAtLeast(0)
        // Solo un tramo adelante: si la ruta pasa cerca de sí misma, no salta a la otra parte
        val to = if (lastSeg == 0) points.size - 1 else minOf(points.size - 1, lastSeg + 120)
        for (i in from until to) {
            val (d, t) = segDist(p, points[i], points[i + 1])
            // Tramo en sentido contrario a como vas (p. ej. la ruta vuelve por la calle de al lado): castigo
            var score = d
            if (heading != null) {
                val diff = Math.abs(((bearing(points[i], points[i + 1]) - heading + 540f) % 360f) - 180f)
                if (diff > 100f) score += 30.0
            }
            if (score < bestScore) { bestScore = score; bestD = d; bestSeg = i; bestT = t }
        }
        return build(bestSeg, bestT, bestD)
    }

    /**
     * Dónde vas, buscando solo entre los metros [lo] y [hi] de la ruta y prefiriendo lo cercano a [expected]
     * (donde deberías ir según tu velocidad). Así un cruce o una calle de regreso no se roban la flecha.
     */
    fun near(p: LatLng, lo: Double, hi: Double, expected: Double, heading: Float?): Progress? {
        var seg = -1; var bt = 0.0; var bd = 0.0; var bs = Double.MAX_VALUE
        for (i in segAt(lo) until points.size - 1) {
            if (cum[i] > hi) break
            val (d, t) = segDist(p, points[i], points[i + 1])
            var score = d + minOf(30.0, 0.15 * Math.abs(cum[i] + t * (cum[i + 1] - cum[i]) - expected))
            if (heading != null && Math.abs(((bearing(points[i], points[i + 1]) - heading + 540f) % 360f) - 180f) > 100f) score += 30.0
            if (score < bs) { bs = score; bd = d; seg = i; bt = t }
        }
        return if (seg < 0) null else build(seg, bt, bd)
    }

    /** El punto de la ruta que está a [meters] del inicio. */
    fun at(meters: Double, off: Double): Progress {
        val m = meters.coerceIn(0.0, total)
        val i = segAt(m)
        val len = cum[i + 1] - cum[i]
        return build(i, if (len > 0) ((m - cum[i]) / len).coerceIn(0.0, 1.0) else 0.0, off)
    }

    private fun segAt(m: Double): Int {
        var a = 0; var b = points.size - 2
        while (a < b) { val c = (a + b + 1) / 2; if (cum[c] <= m) a = c else b = c - 1 }
        return a
    }

    private fun build(bestSeg: Int, bestT: Double, bestD: Double): Progress {
        val a = points[bestSeg]
        val b = points[bestSeg + 1]
        val snapped = LatLng(a.latitude + (b.latitude - a.latitude) * bestT, a.longitude + (b.longitude - a.longitude) * bestT)
        val along = cum[bestSeg] + dist(a, snapped)
        var next = -1
        for (s in stepIdx.indices) if (stepIdx[s] > bestSeg) { next = s; break }
        val toNext = if (next >= 0) (cum[stepIdx[next]] - along).coerceAtLeast(0.0) else (total - along)
        return Progress(
            segIndex = bestSeg,
            snapped = snapped,
            offRouteMeters = bestD,
            remainingMeters = (total - along).coerceAtLeast(0.0),
            nextStep = next,
            metersToNext = toNext,
            bearing = bearing(a, b),
            along = along,
        )
    }

    companion object {
        private const val R = 6371000.0

        fun dist(a: LatLng, b: LatLng): Double {
            val lat = Math.toRadians((a.latitude + b.latitude) / 2)
            val dx = Math.toRadians(b.longitude - a.longitude) * cos(lat) * R
            val dy = Math.toRadians(b.latitude - a.latitude) * R
            return sqrt(dx * dx + dy * dy)
        }

        /** Distancia del punto al segmento y posición relativa (0..1) sobre él. */
        fun segDist(p: LatLng, a: LatLng, b: LatLng): Pair<Double, Double> {
            val lat = Math.toRadians(a.latitude)
            val ax = 0.0; val ay = 0.0
            val bx = Math.toRadians(b.longitude - a.longitude) * cos(lat) * R
            val by = Math.toRadians(b.latitude - a.latitude) * R
            val px = Math.toRadians(p.longitude - a.longitude) * cos(lat) * R
            val py = Math.toRadians(p.latitude - a.latitude) * R
            val len2 = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
            val t = if (len2 == 0.0) 0.0 else (((px - ax) * (bx - ax) + (py - ay) * (by - ay)) / len2).coerceIn(0.0, 1.0)
            val cx = ax + t * (bx - ax)
            val cy = ay + t * (by - ay)
            return sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy)) to t
        }

        fun bearing(a: LatLng, b: LatLng): Float {
            val lat = Math.toRadians(a.latitude)
            val dx = Math.toRadians(b.longitude - a.longitude) * cos(lat)
            val dy = Math.toRadians(b.latitude - a.latitude)
            return ((Math.toDegrees(atan2(dx, dy)) + 360) % 360).toFloat()
        }

        fun formatDistance(m: Double): String = when {
            m >= 1000 -> String.format(Locale("es", "CO"), "%.1f km", m / 1000)
            m >= 100 -> "${(m / 50).roundToInt() * 50} m"
            else -> "${(m / 10).roundToInt() * 10} m"
        }
    }
}

/** Voz en español para la guía: escoge la mejor voz instalada y deja cambiarla. */
class Voice(context: Context, private val prefs: Prefs) {
    private val app = context.applicationContext
    private var ready = false
    private var voices: List<android.speech.tts.Voice> = emptyList()
    private var pending: String? = null
    private var lastRestart = 0L
    private var tts: TextToSpeech = create()

    /**
     * Con poca memoria (2 GB) Android a veces mata el motor de voz por detrás y la app quedaba muda
     * para siempre. Ahora, si hablar falla, se vuelve a conectar sola y dice lo pendiente.
     */
    private var initTries = 0

    /** Motor de voz del sistema (el de antes, que en la pantalla del carro carga más rápido). */
    private fun create(): TextToSpeech {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                initTries = 0
                setup()
                // Calentar: una frase en silencio carga la voz en memoria, así la primera respuesta sale al instante
                if (pending == null) warm()
                keepAlive()
                // Si alguien habló antes de que la voz estuviera lista, lo dice ahora
                pending?.let { p -> pending = null; runCatching { tts.speak(p, TextToSpeech.QUEUE_FLUSH, null, "joy-pend") } }
            } else {
                ready = false
                // El motor no arrancó (pasa con poca memoria): se sigue intentando solo hasta que funcione
                val wait = minOf(3000L * (++initTries), 15000L)
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    runCatching { tts.shutdown() }; tts = create()
                }, wait)
            }
        }
        val t = TextToSpeech(app, listener)
        // Si el motor se queda colgado sin responder, se vuelve a arrancar
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!ready && tts === t) { runCatching { t.shutdown() }; tts = create() }
        }, 15000)
        return t
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Habla en silencio para dejar la voz cargada. */
    private fun warm() = runCatching {
        val b = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0f) }
        tts.speak("listo", TextToSpeech.QUEUE_ADD, b, "joy-warm")
    }

    /** Cada 3 minutos un toque silencioso: Android no le descarga la voz y responde al instante. */
    private var aliveOn = false
    private fun keepAlive() {
        if (aliveOn) return
        aliveOn = true
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (ready && !runCatching { tts.isSpeaking }.getOrDefault(true)) warm()
                handler.postDelayed(this, 180_000)
            }
        }, 180_000)
    }

    private fun restart(text: String?) {
        val now = System.currentTimeMillis()
        if (now - lastRestart < 4000) return
        lastRestart = now
        pending = text
        ready = false
        runCatching { tts.shutdown() }
        tts = create()
    }

    var enabled = true

    // Voz en inglés para cuando le hablas en inglés
    private var enReady = false
    private var enTts: TextToSpeech? = null
    /** La voz en inglés solo se carga la primera vez que le hablas en inglés (ahorra memoria al arrancar). */
    private fun enLoad() {
        if (enTts != null) return
        enTts = TextToSpeech(app) { st ->
            val enTts = enTts ?: return@TextToSpeech
            if (st == TextToSpeech.SUCCESS) runCatching {
                enTts.setAudioAttributes(attrs())
                val best = (enTts.voices ?: emptySet())
                    .filter { it.locale.language == "en" && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
                    .sortedWith(compareByDescending<android.speech.tts.Voice> { it.quality }.thenBy { if (it.locale.country == "US") 0 else 1 })
                    .firstOrNull()
                if (best != null) enTts.voice = best else enTts.setLanguage(Locale.US)
                enReady = true
            }
        }
    }

    /** Canal por el que sale la voz. Multimedia suena en todas las pantallas de carro. */
    var navChannel: Boolean = prefs.voiceNavChannel
        set(v) { field = v; prefs.voiceNavChannel = v; applyAttrs() }

    private fun attrs() = android.media.AudioAttributes.Builder()
        .setUsage(if (navChannel) android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE else android.media.AudioAttributes.USAGE_MEDIA)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun applyAttrs() {
        runCatching { if (ready) tts.setAudioAttributes(attrs()) }
        runCatching { if (enReady) enTts?.setAudioAttributes(attrs()) }
        runCatching { if (joyReady) joy?.setAudioAttributes(attrs()) }
    }

    private fun setup() = runCatching {
        tts.setAudioAttributes(attrs())
        tts.setSpeechRate(1.0f)
        // Todas las voces en español instaladas, como antes: primero las que no usan internet
        val all = (tts.voices ?: emptySet())
            .filter { it.locale.language == "es" && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
        // Pantalla de poca memoria: las voces "de internet" tardaban hasta minutos en sonar. Solo las locales.
        val pool = if (Perf.lowRam(app)) all.filter { !it.isNetworkConnectionRequired }.ifEmpty { all } else all
        voices = pool
            .sortedWith(
                compareBy<android.speech.tts.Voice> { VoicePick.rank(it.isNetworkConnectionRequired, it.locale.country) }
                    .thenBy { if (VoicePick.woman(it.name)) 0 else 1 }       // como la 7: que no conteste un señor
                    .thenByDescending { it.quality }
            )
        val saved = prefs.voiceName
        val v = voices.firstOrNull { it.name == saved && !prefs.naturalVoice } ?: voices.firstOrNull()
        if (v != null) tts.voice = v else if (tts.setLanguage(Locale("es", "US")) < 0) tts.setLanguage(Locale("es"))
    }

    /** Con la voz natural puesta, la de respaldo tiene que ser latina: si no, se oye un español de España en la mitad. */
    private fun latinBackup() { if (ready && prefs.naturalVoice) voices.firstOrNull()?.let { v -> if (tts.voice?.name != v.name) runCatching { tts.voice = v } } }

    /** Descripción de la voz actual, p. ej. "Voz 2 de 5". */
    fun current(): String {
        if (prefs.naturalVoice && tooSlow) return "Voz natural (grabada, sin internet)"
        if (joyReady) return "Voz natural (sin internet)" + (cache.rhythm?.let { " · tarda %.1f s por segundo".format(Locale("es", "CO"), it) } ?: "") + cache.note.let { if (it.isBlank()) "" else " · $it" }
        if (!ready) return "Cargando voces…"
        if (voices.isEmpty()) return "Voz del sistema (no hay voces en español instaladas)"
        val i = voices.indexOfFirst { it.name == tts.voice?.name }
        val net = voices.getOrNull(i)?.isNetworkConnectionRequired == true
        return "Voz ${if (i < 0) 1 else i + 1} de ${voices.size}" + if (net) " (usa internet, puede demorarse)" else " (sin internet, rápida)"
    }

    // ---- Voz natural ----
    // Es otro motor de voz, en su propio proceso. Si no alcanza a empezar a tiempo, o se cae, habla la de antes: nunca queda muda.
    private val cache by lazy { VoiceCache(app) }
    private var joy: TextToSpeech? = null
    private var joyReady = false
    private var joyTries = 0
    private var joyId = ""             // lo que está diciendo; "" = nada
    private var joyStarted = false
    private var joyAt = 0L
    private var joyLate = 0
    private var preparing: String? = null
    private val wanted = LinkedHashMap<String, Int>()      // frases por preparar, y cuántas veces se ha intentado
    private var seq = 0

    /** Las frases de la voz 7 que ya vienen grabadas: suenan de una en cualquier pantalla. */
    private val recorded by lazy { RecordedVoice(app) }
    private val tooSlow get() = (cache.rhythm ?: 0f) > SLOW
    private val naturalOn get() = prefs.naturalVoice && (joyReady || tooSlow)

    private fun playRecorded(clips: List<String>, text: String, volume: Float) {
        runCatching { tts.stop() }; hush(); runCatching { if (joyReady) joy?.stop() }
        val id = "joy7-${seq++}"
        lastWho = "grabada"; joyId = id; joyText = null; joyStarted = true
        val t0 = android.os.SystemClock.elapsedRealtime()
        Thread {
            val pcm = recorded.sound(clips)
            handler.post {
                if (joyId != id) return@post                 // ya está diciendo otra cosa
                joyId = ""
                if (pcm == null || !play(pcm, volume, RecordedVoice.RATE)) speakOld(text, volume)
                else { lastWho = "grabada"; TripLog.add("V", "grabada", android.os.SystemClock.elapsedRealtime() - t0) }
            }
        }.start()
    }

    /** Para Ajustes: cómo va la voz natural y su explicación. */
    fun naturalNow(pack: VoicePack.State): Pair<NaturalVoice, String> {
        val s = NaturalVoice.of(VoicePack.ready(app), VoicePack.busy, pack.text, prefs.naturalVoice, joyReady || tooSlow, joyTries > 0 && joy == null)
        if (s == NaturalVoice.ON && tooSlow) return s to "Puesta, con frases ya grabadas"
        return s to s.say(pack.text, cache.rhythm, cache.note)
    }
    /** El botón de ese renglón: baja, prende o prueba, según lo que falte. */
    fun naturalTap(s: NaturalVoice) {
        when (s) {
            NaturalVoice.GET, NaturalVoice.WAITING -> { prefs.naturalVoice = true; VoicePack.ensure(app) }
            NaturalVoice.OFF, NaturalVoice.FAILED -> { prefs.naturalVoice = true; joyTries = 0; natural(true); handler.postDelayed({ if (naturalOn) test() }, if (tooSlow) 200 else 3_000) }
            NaturalVoice.ON -> test()
            else -> {}
        }
    }

    /** Prende la voz natural si ya se bajó y está escogida. */
    fun natural(on: Boolean = prefs.naturalVoice) {
        latinBackup()
        // Muy lenta para inventar frases: ni se carga el motor (350 MB); habla con las grabadas
        if (!on || !VoicePack.ready(app) || tooSlow) { joyReady = false; joyId = ""; preparing = null; runCatching { joy?.stop(); joy?.shutdown() }; joy = null; return }
        if (joy != null) return
        var t: TextToSpeech? = null
        t = TextToSpeech(app, { st -> handler.post {
            // Si Android no encuentra nuestro motor, entrega otro: ese no sirve
            val mine = st == TextToSpeech.SUCCESS && t != null && runCatching { t!!.setLanguage(Locale("es", "CO")); t!!.isLanguageAvailable(Locale.US) < 0 }.getOrDefault(false)
            if (mine && joy === t) {
                joyReady = true
                runCatching { t!!.setAudioAttributes(attrs()) }
                t!!.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(id: String) { handler.post { if (id == joyId) { hush(); joyStarted = true; joyLate = 0; TripLog.add("V", android.os.SystemClock.elapsedRealtime() - joyAt) } } }
                    override fun onDone(id: String) { handler.post { over(id, true) } }
                    @Deprecated("Deprecated in Java") override fun onError(id: String) { handler.post { over(id, false) } }
                    override fun onStop(id: String, interrupted: Boolean) { handler.post { over(id, false, true) } }
                })
                latinBackup()
                prepare(VoiceText.COMMON)
            } else if (joy === t) { runCatching { t?.shutdown() }; joy = null; again() }
        } }, app.packageName)
        joy = t
    }
    private fun again() { joyReady = false; if (joyTries++ < 4) handler.postDelayed({ natural() }, 20_000L * joyTries) }

    private fun over(id: String, ok: Boolean, cut: Boolean = false) {
        if (id == joyId) {
            val lost = joyText; val mute = !ok && !cut
            joyId = ""
            if (mute) lost?.let(::speakOld)       // no pudo: lo dice la otra
        }
        if (id == preparing) { preparing = null; if (!ok && !cut) { handler.postDelayed({ pump() }, 60_000); return } }      // no pudo: más tarde
        pump()
    }
    private var joyText: String? = null

    /** Deja listas estas frases (en segundo plano, de a una) para que salgan al instante. Las más urgentes, de primeras. */
    fun prepare(texts: List<String>, first: Boolean = false) {
        if (!joyReady) return
        val new = texts.flatMap(VoiceText::pieces).filter { !cache.has(it) }
        if (first && new.isNotEmpty()) { val old = LinkedHashMap(wanted); wanted.clear(); new.forEach { wanted[it] = 0 }; old.forEach { (k, v) -> wanted.putIfAbsent(k, v) } }
        else new.forEach { wanted.putIfAbsent(it, 0) }
        pump()
    }
    private var holdUntil = 0L
    /** Le estás hablando: se suspende la preparación para que la respuesta salga sin hacer fila. */
    fun hold(ms: Long = 20_000) {
        holdUntil = android.os.SystemClock.elapsedRealtime() + ms
        if (preparing != null && joyId.isEmpty()) { runCatching { joy?.stop() } }
        handler.postDelayed({ pump() }, ms + 200)
    }
    private fun pump() {
        val j = joy ?: return
        if (!joyReady || preparing != null || joyId.isNotEmpty() || android.os.SystemClock.elapsedRealtime() < holdUntil) return
        while (true) {
            val (p, n) = wanted.entries.firstOrNull()?.toPair() ?: return
            wanted.remove(p)
            if (n >= 6 || cache.has(p)) continue
            val id = "pre-${seq++}"; preparing = id
            val ok = runCatching { j.synthesizeToFile(p, android.os.Bundle(), java.io.File(app.cacheDir, "voz.wav"), id) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS
            if (ok) { wanted[p] = n + 1 } else { preparing = null; lostJoy() }     // queda anotada por si la interrumpen
            return
        }
    }
    private fun lostJoy() { joyReady = false; joyId = ""; runCatching { joy?.shutdown() }; joy = null; again() }

    private var track: android.media.AudioTrack? = null
    private fun hush() { val t = track ?: return; track = null; runCatching { t.pause(); t.flush() }; runCatching { t.release() } }

    /** Lo que ya está preparado suena de una, aunque el motor esté ocupado preparando otra cosa. */
    private fun play(pcm: ByteArray, volume: Float, rate: Int = 44_100): Boolean = runCatching {
        runCatching { tts.stop() }
        sound(pcm, volume, rate)
        val id = "joy7-${seq++}"
        lastWho = "natural"; joyId = id; joyText = null; joyStarted = true; TripLog.add("V", 0)
        handler.postDelayed({ if (joyId == id) { hush(); joyId = ""; pump() } }, pcm.size * 1000L / (rate * 2) + 180)
        true
    }.getOrElse { hush(); joyId = ""; false }

    private fun sound(pcm: ByteArray, volume: Float, rate: Int = 44_100) {
        hush()
        val t = android.media.AudioTrack.Builder().setAudioAttributes(attrs()).setTransferMode(android.media.AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size)
            .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(rate).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build()).build()
        if (t.write(pcm, 0, pcm.size) != pcm.size) { t.release(); error("sin sonido") }
        track = t
        t.setVolume(volume); t.play()
    }

    /** @return true si la dice la voz natural. [patience]: cuánto se le espera para empezar. */
    private fun speakNatural(text: String, patience: Long, volume: Float = 1f, filler: Boolean = false): Boolean {
        if (!prefs.naturalVoice) return false
        val pieces = VoiceText.pieces(text); if (pieces.isEmpty()) return false
        // 1. Tal cual, ya grabada. 2. Ya preparada aquí. 3. Grabada sin los nombres, si inventarla se demora. 4. Inventarla.
        val live = joyReady && !tooSlow
        val take = runCatching { recorded.script.plan(text) }.getOrNull()
        if (take != null && take.exact) { playRecorded(take.clips, text, volume); return true }
        cache.whole(pieces)?.let { if (play(it, volume)) return true }
        if (take != null && (!live || cache.startsIn(pieces) > 2_500)) { playRecorded(take.clips, text, volume); return true }
        val j = joy ?: return false
        if (!live) return false
        val need = cache.startsIn(pieces)
        if (if (filler) !cache.worthWaiting(pieces, patience) else need > patience || (need > 0 && joyLate >= 3)) { if (joyLate >= 3 && ++joyLate > 12) joyLate = 0; return false }
        val id = "joy7-${seq++}"
        lastWho = "natural"; joyId = id; joyText = text; joyStarted = false; joyAt = android.os.SystemClock.elapsedRealtime(); preparing = null
        val b = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume); putString("joy.afan", "1") }
        if (runCatching { j.speak(text, TextToSpeech.QUEUE_FLUSH, b, id) }.getOrDefault(TextToSpeech.ERROR) != TextToSpeech.SUCCESS) { lostJoy(); return false }
        hush(); runCatching { tts.stop() }
        // Mientras la prepara dice "a ver", con su misma voz: así no se siente muda
        if (filler && need > 1_300) cache.whole(VoiceText.pieces(VoiceText.FILL))?.let { f -> runCatching { sound(f, volume) } }
        handler.postDelayed({ if (joyId == id && !joyStarted) { if (!filler) joyLate++; joyId = ""; runCatching { j.stop() }; speakOld(text, volume) } }, patience + 700)
        // Pase lo que pase, no queda "hablando" para siempre
        handler.postDelayed({ if (joyId == id) { joyId = ""; pump() } }, 60_000)
        return true
    }

    // Al probarla se le espera lo que haga falta: si no, sonaría la de antes y parecería que no cambió
    fun test() { joyLate = 0; speakNow(VoiceText.TEST, 20_000) }

    /** Pasa a la siguiente voz en español y dice una frase de prueba. Devuelve el número de voz. */
    fun nextVoice(): String {
        if (!ready) return "La voz todavía está cargando, intenta en unos segundos"
        if (voices.isEmpty()) return "No hay voces en español instaladas: descárgalas en Ajustes de Android → Salida de texto a voz"
        // Da la vuelta: natural → las del sistema → natural
        if (naturalOn) { prefs.naturalVoice = false; natural(false); hush(); joyId = ""; tts.voice = voices.first(); prefs.voiceName = voices.first().name
            speakOld("Hola, esta es la voz 1. ¿Te gusta cómo sueno?"); return "Voz 1 de ${voices.size}" }
        val i = voices.indexOfFirst { it.name == tts.voice?.name }
        if (i == voices.lastIndex && VoicePack.ready(app)) { prefs.naturalVoice = true; joyTries = 0; natural(true); handler.postDelayed({ test() }, 2500); return "Voz natural" }
        val v = voices[(i + 1) % voices.size]
        tts.voice = v
        prefs.voiceName = v.name
        val n = voices.indexOf(v) + 1
        speakOld("Hola, esta es la voz $n. ¿Te gusta cómo sueno?")
        return "Voz $n de ${voices.size}" + if (v.isNetworkConnectionRequired) " · usa internet, puede demorarse" else " · sin internet, rápida"
    }

    /** [always] = true para el asistente: habla aunque hayas silenciado la voz de la ruta. */
    fun say(text: String, english: Boolean = false, always: Boolean = false) {
        if (!enabled && !always) return
        if (english) enLoad()
        val en = enTts
        if (english && enReady && en != null) {
            runCatching { tts.stop() }; hush(); joyId = ""; runCatching { joy?.stop() }
            val r = runCatching { en.speak(text, TextToSpeech.QUEUE_FLUSH, null, "joy-en-" + System.currentTimeMillis()) }
                .getOrDefault(TextToSpeech.ERROR)
            if (r == TextToSpeech.ERROR) speakNow(text) // si la voz en inglés murió, lo dice la de español
        } else speakNow(text, if (always) 9_000 else 2_500, english, filler = always)
    }

    val isReady get() = ready
    /** La voz grabada no espera a la de Android, que recién prendida la pantalla se demora en cargar. */
    val canGreet get() = ready || prefs.naturalVoice
    val isSpeaking: Boolean get() = joyId.isNotEmpty() || ready && runCatching { tts.isSpeaking }.getOrDefault(false)

    /** Saludo al prender: solo si la voz ya cargó. Nunca queda pendiente para hablar tarde. */
    fun greet(text: String, volume: Float): Boolean {
        if (speakNatural(text, 7_000, volume)) return true
        if (!ready) return false
        val b = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }
        return runCatching { tts.speak(text, TextToSpeech.QUEUE_ADD, b, "joy-hola-" + System.currentTimeMillis()) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS
    }

    private fun speakNow(text: String, patience: Long = 3_500, english: Boolean = false, filler: Boolean = false) {
        if (!english && speakNatural(text, patience, filler = filler)) return
        hush(); joyId = ""; runCatching { if (joyReady) joy?.stop() }
        speakOld(text)
    }

    /** Con qué voz salió lo último, para las pruebas y el diagnóstico. */
    var lastWho = ""; private set
    private fun speakOld(text: String, volume: Float = 1f) {
        lastWho = "android"; TripLog.add("V", "android")
        if (!ready) { pending = text; return }
        val b = if (volume == 1f) null else android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }
        val r = runCatching { tts.speak(text, TextToSpeech.QUEUE_FLUSH, b, "joy-" + System.currentTimeMillis()) }
            .getOrDefault(TextToSpeech.ERROR)
        if (r == TextToSpeech.ERROR) restart(text)
    }

    companion object { const val SLOW = 5f }

    fun shutdown() = runCatching { tts.stop(); tts.shutdown(); enTts?.stop(); enTts?.shutdown(); hush(); joyReady = false; joy?.stop(); joy?.shutdown(); joy = null }
}
