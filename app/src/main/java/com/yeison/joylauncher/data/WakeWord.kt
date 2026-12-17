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
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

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
    private var service: SpeechService? = null
    private var onWake: (() -> Unit)? = null
    private var wanted = false
    private var lastTrigger = 0L

    private val firstWords = setOf("oye", "olle", "oie", "oyé", "oiga", "oi", "hoye", "joye", "oyes", "olla", "oyen")
    private val secondWords = setOf("joy", "joi", "yoi", "yoy", "hoy", "oi", "soy", "toy", "jo", "yo", "jose", "joyce", "doy", "voy", "goy", "loi")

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
        if (service != null) return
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

    private fun begin(m: Model) {
        runCatching {
            val rec = Recognizer(m, 16000f)
            recognizer = rec
            val s = SpeechService(rec, 16000f)
            service = s
            s.startListening(listener)
            _state.value = State.LISTENING
        }.onFailure { e -> error = "No pude abrir el micrófono: " + e.message; _state.value = State.ERROR }
    }

    /** Suelta el micrófono (para que el asistente o una llamada lo use). */
    fun stop() {
        wanted = false
        service?.let { runCatching { it.stop(); it.shutdown() } }
        service = null
        recognizer?.let { runCatching { it.close() } }
        recognizer = null
        if (_state.value != State.ERROR) _state.value = State.OFF
    }

    fun release() {
        stop()
        model?.let { runCatching { it.close() } }
        model = null
    }

    private fun check(text: String) {
        if (text.isNotBlank()) _heard.value = text.takeLast(40)
        if (!isWake(text)) return
        val now = System.currentTimeMillis()
        if (now - lastTrigger < 3000) return
        lastTrigger = now
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_ACK, 150) }
        val cb = onWake
        stop()
        cb?.invoke()
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            hypothesis?.let { check(JSONObject(it).optString("partial")) }
        }
        override fun onResult(hypothesis: String?) {
            hypothesis?.let { check(JSONObject(it).optString("text")) }
        }
        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(exception: Exception?) { error = "Error del micrófono: " + exception?.message; _state.value = State.ERROR }
        override fun onTimeout() {}
    }
}
