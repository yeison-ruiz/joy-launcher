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
                compareBy<android.speech.tts.Voice> { if (it.isNetworkConnectionRequired) 1 else 0 }   // primero las que no necesitan internet
                    .thenByDescending { it.quality }
                    .thenBy { countryRank(it.locale.country) }
            )
        val saved = prefs.voiceName
        val v = voices.firstOrNull { it.name == saved } ?: voices.firstOrNull()
        if (v != null) tts.voice = v else if (tts.setLanguage(Locale("es", "US")) < 0) tts.setLanguage(Locale("es"))
    }

    private fun countryRank(c: String) = when (c) { "CO" -> 0; "US" -> 1; "MX" -> 2; "419" -> 3; "ES" -> 5; else -> 4 }

    /** Descripción de la voz actual, p. ej. "Voz 2 de 5". */
    fun current(): String {
        if (!ready) return "Cargando voces…"
        if (voices.isEmpty()) return "Voz del sistema (no hay voces en español instaladas)"
        val i = voices.indexOfFirst { it.name == tts.voice?.name }
        val net = voices.getOrNull(i)?.isNetworkConnectionRequired == true
        return "Voz ${if (i < 0) 1 else i + 1} de ${voices.size}" + if (net) " (usa internet, puede demorarse)" else " (sin internet, rápida)"
    }

    fun test() = speakNow("Hola Yeison, así sueno. En 300 metros, gira a la derecha.")

    /** Pasa a la siguiente voz en español y dice una frase de prueba. Devuelve el número de voz. */
    fun nextVoice(): String {
        if (!ready) return "La voz todavía está cargando, intenta en unos segundos"
        if (voices.isEmpty()) return "No hay voces en español instaladas: descárgalas en Ajustes de Android → Salida de texto a voz"
        val i = voices.indexOfFirst { it.name == tts.voice?.name }
        val v = voices[(i + 1) % voices.size]
        tts.voice = v
        prefs.voiceName = v.name
        val n = voices.indexOf(v) + 1
        speakNow("Hola, esta es la voz $n. ¿Te gusta cómo sueno?")
        return "Voz $n de ${voices.size}" + if (v.isNetworkConnectionRequired) " · usa internet, puede demorarse" else " · sin internet, rápida"
    }

    /** [always] = true para el asistente: habla aunque hayas silenciado la voz de la ruta. */
    fun say(text: String, english: Boolean = false, always: Boolean = false) {
        if (!enabled && !always) return
        if (english) enLoad()
        val en = enTts
        if (english && enReady && en != null) {
            runCatching { tts.stop() }
            val r = runCatching { en.speak(text, TextToSpeech.QUEUE_FLUSH, null, "joy-en-" + System.currentTimeMillis()) }
                .getOrDefault(TextToSpeech.ERROR)
            if (r == TextToSpeech.ERROR) speakNow(text) // si la voz en inglés murió, lo dice la de español
        } else speakNow(text)
    }

    val isReady get() = ready
    val isSpeaking: Boolean get() = ready && runCatching { tts.isSpeaking }.getOrDefault(false)

    /** Saludo al prender: solo si la voz ya cargó. Nunca queda pendiente para hablar tarde. */
    fun greet(text: String, volume: Float): Boolean {
        if (!ready) return false
        val b = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }
        return runCatching { tts.speak(text, TextToSpeech.QUEUE_ADD, b, "joy-hola-" + System.currentTimeMillis()) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS
    }

    private fun speakNow(text: String) {
        if (!ready) { pending = text; return }
        val r = runCatching { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "joy-" + System.currentTimeMillis()) }
            .getOrDefault(TextToSpeech.ERROR)
        if (r == TextToSpeech.ERROR) restart(text)
    }

    fun shutdown() = runCatching { tts.stop(); tts.shutdown(); enTts?.stop(); enTts?.shutdown() }
}
