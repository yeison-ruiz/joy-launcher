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
    private fun begin(m: Model) {
        runCatching {
            val rec = runCatching { Recognizer(m, 16000f, grammar) }.getOrElse { Recognizer(m, 16000f) }
            runCatching { rec.setWords(true) }
            recognizer = rec
            val rate = 16000
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            // VOICE_COMMUNICATION activa la cancelación de eco del equipo (como en llamadas manos libres):
            // le resta al micrófono la música que suena por los parlantes.
            var audio = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192) * 2)
            if (audio.state != AudioRecord.STATE_INITIALIZED) {
                audio.release()
                audio = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192) * 2)
            }
            check(audio.state == AudioRecord.STATE_INITIALIZED) { "el micrófono está ocupado" }
            if (android.media.audiofx.AcousticEchoCanceler.isAvailable()) runCatching { android.media.audiofx.AcousticEchoCanceler.create(audio.audioSessionId)?.enabled = true }
            if (AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(audio.audioSessionId)?.enabled = true }
            if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(audio.audioSessionId)?.enabled = true }
            running = true
            _state.value = State.LISTENING
            thread = Thread {
                val buf = ShortArray(3200) // 0,2 s
                var ambient = 300.0   // ruido de fondo (se va ajustando solo)
                var segPeak = 0.0     // lo más fuerte de la frase actual
                audio.startRecording()
                try {
                    while (running) {
                        val n = audio.read(buf, 0, buf.size)
                        if (n <= 0) continue
                        // Volumen de este pedacito (antes de amplificar)
                        var sum = 0.0
                        for (i in 0 until n) { val v = buf[i].toDouble(); sum += v * v }
                        val rms = kotlin.math.sqrt(sum / n)
                        // Con música sonando se sube un poco más tu voz (la música ya se restó con el eco)
                        val g = gain * (if (am.isMusicActive) 1.8f else 1f)
                        for (i in 0 until n) {
                            val v = (buf[i] * g).toInt()
                            buf[i] = v.coerceIn(-32768, 32767).toShort()
                        }
                        val done = rec.acceptWaveForm(buf, n)
                        val partialNow = if (done) "" else JSONObject(rec.partialResult).optString("partial")
                        if (done || partialNow.isNotBlank()) segPeak = maxOf(segPeak, rms)
                        else ambient = ambient * 0.95 + rms * 0.05
                        if (done) {
                            val loudRatio = segPeak / maxOf(ambient, 80.0)
                            segPeak = 0.0
                            val res = JSONObject(rec.result)
                            val text = res.optString("text")
                            if (text.isNotBlank()) {
                                val words = res.optJSONArray("result")
                                val confs = if (words == null) emptyList() else (0 until words.length()).map { words.getJSONObject(it).optDouble("conf", 1.0) }
                                main.post { if (running) check(text, confs, loudRatio) }
                            }
                        } else {
                            val p = partialNow
                            if (p.isNotBlank()) main.post {
                                _heard.value = p.takeLast(40)
                                // Apenas oye "Oye…" con música sonando, baja la música para escuchar el "Joy" y tu orden
                                if (running && am.isMusicActive && p.split(" ").any { it in firstWords }) MusicDuck.duck(context, 3500)
                            }
                        }
                    }
                } catch (e: Exception) {
                    main.post { error = "Error del micrófono: " + e.message; _state.value = State.ERROR }
                } finally {
                    runCatching { audio.stop() }
                    audio.release()
                }
            }.apply { isDaemon = true; start() }
        }.onFailure { e -> error = "No pude abrir el micrófono: " + e.message; _state.value = State.ERROR }
    }

    /** Suelta el micrófono (para que el asistente o una llamada lo use). */
    fun stop() {
        wanted = false
        running = false
        thread?.let { runCatching { it.join(600) } }
        thread = null
        recognizer?.let { runCatching { it.close() } }
        recognizer = null
        if (_state.value != State.ERROR) _state.value = State.OFF
    }

    fun release() {
        stop()
        model?.let { runCatching { it.close() } }
        model = null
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
        val cb = onWake
        stop()
        cb?.invoke()
    }
}
