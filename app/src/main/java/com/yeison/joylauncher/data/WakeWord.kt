package com.yeison.joylauncher.data

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper

/**
 * "Oye Joy": escucha sin internet (Vosk) solo la palabra para despertar el asistente.
 * No guarda ni envía nada de lo que oye.
 */
class WakeWord(private val context: Context) {
    enum class State { OFF, LOADING, LISTENING, ERROR }

    private val _state = MutableStateFlow(State.OFF)
    val state: StateFlow<State> = _state

    /** Lo último que oyó el detector (para ver en pantalla si te está escuchando). */
    private val _heard = MutableStateFlow("")
    val heard: StateFlow<String> = _heard
    var error: String? = null
        private set

    private var model: Model? = null
    private var recognizer: Recognizer? = null
    @Volatile private var running = false
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var thread: Thread? = null
    private val main = Handler(Looper.getMainLooper())

    /** 0 normal, 1 alta, 2 máxima: cuánto se amplifica el micrófono. */
    var sensitivity: Int = 1
    private val gain get() = when (sensitivity) { 0 -> 1.0f; 2 -> 2.2f; else -> 1.5f }

    /** Solo frases parecidas a "Oye Joy": así no hay que pronunciar perfecto. */
    // Frases de "Oye Joy" + palabras comunes de relleno: así una conversación normal
    // cae en el relleno y no dispara el asistente por error.
    private val grammar = org.json.JSONArray(
        listOf(
            "oye joy", "oye hoy", "oye yo", "oiga hoy", "hey hoy",
            "que", "de", "la", "el", "y", "a", "en", "no", "si", "pero", "como", "para", "con",
            "una", "un", "eso", "esto", "bueno", "listo", "vamos", "dale", "mira", "ya", "hola",
            "oye", "hoy", "yo", "es", "lo", "me", "te", "se", "por", "mas", "muy", "bien",
            "[unk]"
        )
    ).toString()
    private var onWake: (() -> Unit)? = null
    private var wanted = false
    private var lastTrigger = 0L

    private val firstWords = setOf("oye", "olle", "oie", "oyé", "oiga", "oi", "hoye", "joye", "oyes", "olla", "oyen", "hey", "ey")
    private val secondWords = setOf("joy", "joi", "yoi", "yoy", "hoy", "yo")

    /** "Oye Joy" con todas las formas en que el modelo en español lo suele escuchar. */
    private fun isWake(text: String): Boolean {
        val w = text.lowercase().replace(Regex("[^a-záéíóúñ ]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        for (i in 0 until w.size - 1) {
            if (w[i] in firstWords && w[i + 1] in secondWords) return true
        }
        // A veces junta todo: "oyejoy", "olleyoi"
        return w.any { it.startsWith("oye") && it.length in 5..7 && it.drop(3) in secondWords }
    }

    init {
        runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
    }

    fun start(onWake: () -> Unit) {
        this.onWake = onWake
        wanted = true
        if (running) return
        error = null
        val m = model
        if (m == null) {
            if (_state.value == State.LOADING) return
            _state.value = State.LOADING
            StorageService.unpack(
                context, "model-es", "model",
                { loaded -> model = loaded; if (wanted) begin(loaded) else _state.value = State.OFF },
                { e -> error = "No cargó el modelo: " + e.message; _state.value = State.ERROR }
            )
        } else begin(m)
    }

    @SuppressLint("MissingPermission")
    private fun createAudio(): AudioRecord? {
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(min, 8192) * 2
        // VOICE_COMMUNICATION activa la cancelación de eco del equipo (le resta la música de los parlantes)
        val chosen = Prefs(context).micSource
        val order = (if (chosen >= 0) listOf(chosen) else emptyList()) +
            listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (src in order.distinct()) {
            val a = runCatching { AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size) }.getOrNull() ?: continue
            if (a.state == AudioRecord.STATE_INITIALIZED) {
                if (android.media.audiofx.AcousticEchoCanceler.isAvailable()) runCatching { android.media.audiofx.AcousticEchoCanceler.create(a.audioSessionId)?.enabled = true }
                if (AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(a.audioSessionId)?.enabled = true }
                if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(a.audioSessionId)?.enabled = true }
                return a
            }
            runCatching { a.release() }
        }
        return null
    }

    /** Se llama cuando el micrófono ya quedó libre después de oír "Oye Joy". */
    @Volatile private var pendingWake: (() -> Unit)? = null

    private fun begin(m: Model) {
        val prev = thread
        running = true
        _state.value = State.LISTENING
        // Todo el trabajo con el micrófono y el modelo ocurre en este hilo, y solo aquí se cierra:
        // así nunca se cierra el reconocedor mientras está trabajando (eso tumbaba la app).
        thread = Thread {
            runCatching { prev?.join(4000) }
            val rec = runCatching { Recognizer(m, 16000f, grammar) }.getOrNull()
                ?: runCatching { Recognizer(m, 16000f) }.getOrNull()
            if (rec == null) {
                main.post { error = "No pude preparar el detector de voz"; _state.value = State.ERROR }
                return@Thread
            }
            runCatching { rec.setWords(true) }
            var audio: AudioRecord? = null
            try {
                audio = createAudio() ?: throw IllegalStateException("el micrófono está ocupado")
                val buf = ShortArray(3200) // 0,2 s
                var ambient = 300.0   // ruido de fondo (se va ajustando solo)
                var segPeak = 0.0     // lo más fuerte de la frase actual
                audio.startRecording()
                while (running) {
                    val n = audio.read(buf, 0, buf.size)
                    if (n <= 0) { if (n < 0) Thread.sleep(50); continue }
                    var sum = 0.0
                    for (i in 0 until n) { val v = buf[i].toDouble(); sum += v * v }
                    val rms = kotlin.math.sqrt(sum / n)
                    // Ganancia automática: si el micrófono del carro entra bajito, se sube sola (hasta x6)
                    val auto = (1400.0 / maxOf(ambient, 60.0)).coerceIn(1.0, 6.0).toFloat()
                    val g = gain * auto * (if (am.isMusicActive) 1.8f else 1f)
                    for (i in 0 until n) {
                        val v = (buf[i] * g).toInt()
                        buf[i] = v.coerceIn(-32768, 32767).toShort()
                    }
                    val done = rec.acceptWaveForm(buf, n)
                    val partialNow = if (done) "" else runCatching { JSONObject(rec.partialResult).optString("partial") }.getOrDefault("")
                    if (done || partialNow.isNotBlank()) segPeak = maxOf(segPeak, rms)
                    else ambient = ambient * 0.95 + rms * 0.05
                    if (done) {
                        val loudRatio = segPeak / maxOf(ambient, 80.0)
                        segPeak = 0.0
                        val res = runCatching { JSONObject(rec.result) }.getOrNull() ?: continue
                        val text = res.optString("text")
                        if (text.isNotBlank()) {
                            val words = res.optJSONArray("result")
                            val confs = if (words == null) emptyList() else (0 until words.length()).map { words.optJSONObject(it)?.optDouble("conf", 1.0) ?: 1.0 }
                            main.post { if (running) check(text, confs, loudRatio) }
                        }
                    } else if (partialNow.isNotBlank()) {
                        val p = partialNow
                        main.post {
                            _heard.value = p.takeLast(40)
                            if (running && am.isMusicActive && p.split(" ").any { it in firstWords }) MusicDuck.duck(context, 3500)
                        }
                    }
                }
            } catch (e: Throwable) {
                main.post { if (wanted) { error = "Error del micrófono: " + e.message; _state.value = State.ERROR } }
            } finally {
                runCatching { audio?.stop() }
                runCatching { audio?.release() }
                runCatching { rec.close() }
                // Micrófono libre: ahora sí arranca el asistente
                val cb = pendingWake
                pendingWake = null
                if (cb != null) main.post { cb() }
            }
        }.apply { isDaemon = true; name = "OyeJoy"; start() }
    }

    /** Suelta el micrófono (para que el asistente o una llamada lo use). */
    /**
     * Reconoce una orden completa sin Google (para pantallas donde Google no oye bien).
     * Escucha hasta que te quedas callado (máx. 8 s) y devuelve el texto, o null.
     */
    fun dictate(onPartial: (String) -> Unit, onResult: (String?) -> Unit) {
        val m = model ?: run { onResult(null); return }
        val prev = thread
        running = false
        Thread {
            runCatching { prev?.join(4000) }
            val rec = runCatching { Recognizer(m, 16000f) }.getOrNull()
            var audio: AudioRecord? = null
            var out: String? = null
            try {
                if (rec == null) return@Thread
                audio = createAudio() ?: return@Thread
                val buf = ShortArray(3200)
                audio.startRecording()
                val end = System.currentTimeMillis() + 8000
                var heardSomething = false
                var noise = 300.0
                while (System.currentTimeMillis() < end) {
                    val n = audio.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    var sum = 0.0
                    for (i in 0 until n) { val v = buf[i].toDouble(); sum += v * v }
                    val rms = kotlin.math.sqrt(sum / n)
                    if (!heardSomething) noise = noise * 0.8 + rms * 0.2
                    // Misma ganancia automática que "Oye Joy" para que entienda aunque hables normal
                    val g = gain * 1.3f * (1400.0 / maxOf(noise, 60.0)).coerceIn(1.0, 6.0).toFloat()
                    for (i in 0 until n) buf[i] = (buf[i] * g).toInt().coerceIn(-32768, 32767).toShort()
                    if (rec.acceptWaveForm(buf, n)) {
                        val t = runCatching { JSONObject(rec.result).optString("text") }.getOrDefault("")
                        if (t.isNotBlank()) { out = t; break }
                        if (heardSomething) break
                    } else {
                        val p = runCatching { JSONObject(rec.partialResult).optString("partial") }.getOrDefault("")
                        if (p.isNotBlank()) { heardSomething = true; main.post { onPartial(p) } }
                    }
                }
                if (out == null) out = runCatching { JSONObject(rec.finalResult).optString("text") }.getOrNull()?.takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
            } finally {
                runCatching { audio?.stop() }
                runCatching { audio?.release() }
                runCatching { rec?.close() }
                val r = out
                main.post { onResult(r) }
            }
        }.apply { isDaemon = true; name = "JoyDictado"; start() }
    }

    /**
     * Graba lo que dices al oprimir el micrófono, con el volumen bien amplificado:
     *  - quita el retumbo grave del motor (filtro de graves),
     *  - empieza cuando hablas y para cuando te callas (máx. 9 s),
     *  - sube tu voz hasta un volumen fuerte y parejo (hasta 16 veces).
     * Devuelve un WAV listo para entender, o null si no hablaste.
     */
    fun captureVoice(onLevel: (Float) -> Unit, onResult: (ByteArray?) -> Unit) {
        val prev = thread
        running = false
        Thread {
            // Prioridad de audio: con el procesador ocupado (mapa) el micrófono no pierde pedazos de tu voz
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO) }
            runCatching { prev?.join(1000) }
            var audio: AudioRecord? = null
            var wav: ByteArray? = null
            try {
                audio = createAudio() ?: return@Thread
                val buf = ShortArray(1600)              // 100 ms
                val pcm = java.io.ByteArrayOutputStream()
                val pre = ArrayDeque<ShortArray>()      // lo que dijiste justo antes de detectar la voz
                audio.startRecording()
                val t0 = System.currentTimeMillis()
                var noise = 0.0; var noiseN = 0
                var speechAt = 0L; var lastLoud = 0L
                var px = 0.0; var py = 0.0
                val frames = ArrayList<ShortArray>()
                val all = ArrayList<ShortArray>()      // todo lo grabado (por si no se detecta la voz con claridad)
                var floorMin = Double.MAX_VALUE
                while (true) {
                    val now = System.currentTimeMillis()
                    if (now - t0 > 9000) break
                    if (speechAt == 0L && now - t0 > 8000) break          // 8 s para empezar a hablar
                    if (speechAt != 0L && now - lastLoud > 1100) break    // te callaste
                    val n = audio.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    val f = ShortArray(n)
                    var sum = 0.0
                    for (i in 0 until n) {
                        // Filtro de graves: quita el ruido sordo del motor y la carretera
                        val x = buf[i].toDouble()
                        val y = x - px + 0.97 * py
                        px = x; py = y
                        f[i] = y.toInt().coerceIn(-32768, 32767).toShort()
                        sum += y * y
                    }
                    val rms = kotlin.math.sqrt(sum / n)
                    all += f
                    if (all.size % 3 == 0) main.post { onLevel((rms / 3000.0).coerceIn(0.0, 1.0).toFloat()) }
                    // Ruido del carro: el momento MÁS silencioso del inicio (si hablas de una, tu voz no cuenta como ruido)
                    if (now - t0 < 400) { floorMin = minOf(floorMin, rms); noiseN++; pre.addLast(f); if (pre.size > 4) pre.removeFirst(); continue }
                    val floor = if (floorMin < Double.MAX_VALUE) floorMin else 200.0
                    val loud = rms > maxOf(floor * 1.7, 80.0)
                    if (loud) { lastLoud = now; if (speechAt == 0L) { speechAt = now; frames.addAll(pre) } }
                    if (speechAt != 0L) frames += f else { pre.addLast(f); if (pre.size > 4) pre.removeFirst() }
                }
                // Nunca se rinde: si no se notó claro el inicio de tu voz, se manda todo lo grabado al reconocedor
                if (speechAt == 0L) { frames.clear(); frames.addAll(all) }
                var anyPeak = 0
                for (fr in frames) for (v in fr) { val a = kotlin.math.abs(v.toInt()); if (a > anyPeak) anyPeak = a }
                if (frames.isNotEmpty() && anyPeak > 150) {
                    // Amplificación: lleva el pico de tu voz a un volumen fuerte (con tope para no saturar)
                    var peak = 1
                    for (fr in frames) for (v in fr) { val a = kotlin.math.abs(v.toInt()); if (a > peak) peak = a }
                    // Volumen fuerte: hasta 30 veces (antes 16), con límite suave para que no se distorsione
                    // Hasta 100 veces cuando tu voz llega débil (lejos del micrófono); si hablas fuerte, menos, para no distorsionar
                    val g = (30000.0 / peak).coerceIn(2.0, 100.0)
                    for (fr in frames) for (v in fr) {
                        var y = v * g
                        if (y > 28000) y = 28000 + (y - 28000) * 0.15 else if (y < -28000) y = -28000 + (y + 28000) * 0.15
                        val s = y.toInt().coerceIn(-32768, 32767)
                        pcm.write(s and 0xff); pcm.write((s shr 8) and 0xff)
                    }
                    wav = wavOf(pcm.toByteArray(), 16000)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { audio?.stop() }
                runCatching { audio?.release() }
                val r = wav
                main.post { onResult(r) }
            }
        }.apply { isDaemon = true; name = "JoyGrabacion"; start() }
    }

    private fun wavOf(pcm: ByteArray, rate: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun i32(v: Int) { out.write(v and 0xff); out.write((v shr 8) and 0xff); out.write((v shr 16) and 0xff); out.write((v shr 24) and 0xff) }
        fun i16(v: Int) { out.write(v and 0xff); out.write((v shr 8) and 0xff) }
        out.write("RIFF".toByteArray()); i32(36 + pcm.size); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(rate); i32(rate * 2); i16(2); i16(16)
        out.write("data".toByteArray()); i32(pcm.size); out.write(pcm)
        return out.toByteArray()
    }

    fun stop() {
        wanted = false
        running = false   // el hilo termina solo y cierra todo de forma segura
        if (_state.value != State.ERROR) _state.value = State.OFF
    }

    fun release() {
        stop()
        // El modelo lo libera el sistema al cerrar la app (cerrarlo aquí podría chocar con el hilo)
    }

    /** Qué tan seguro debe estar el detector según la sensibilidad. */
    private val minConf get() = when (sensitivity) { 0 -> 0.95; 2 -> 0.8; else -> 0.9 }
    /** Cuánto más fuerte que el fondo debe sonar tu voz (un video lejos suena parejo con el fondo). */
    private val minLoud get() = when (sensitivity) { 0 -> 4.0; 2 -> 2.2; else -> 3.0 }

    private fun check(text: String, confs: List<Double> = emptyList(), loudRatio: Double = 99.0) {
        if (text.isNotBlank()) _heard.value = text.takeLast(40)
        val w = text.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() && it != "[unk]" }
        // Solo "Oye Joy" dicho solo: si viene en medio de una frase (un video, una conversación) no cuenta
        if (w.size != 2) return
        // Si la música sale de esta misma pantalla, la cancelación de eco ya la resta:
        // no exigimos hablar más duro que ella (si no, tocaba gritar). El filtro fuerte
        // queda para sonidos de afuera, como un video en otro equipo.
        val need = if (am.isMusicActive) 1.15 else minLoud
        if (loudRatio < need) return
        if (!isWake(w.take(2).joinToString(" "))) return
        val confNeed = if (am.isMusicActive) minConf - 0.08 else minConf
        if (confs.size >= 2 && (confs[0] + confs[1]) / 2 < confNeed) return
        val now = System.currentTimeMillis()
        if (now - lastTrigger < 3000) return
        lastTrigger = now
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_ACK, 150) }
        if (am.isMusicActive) MusicDuck.duck(context, 12_000)
        pendingWake = onWake
        stop()
    }
}
