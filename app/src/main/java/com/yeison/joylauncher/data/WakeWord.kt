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

    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null
    private var onWake: (() -> Unit)? = null
    private var wanted = false
    private var lastTrigger = 0L

    // Vosk en español suele escuchar "joy" como "hoy", "yoi", "soy"...
    private val wakeRx = Regex("\\boye\\s+(joy|joi|yoi|yoy|hoy|oi|soy|toy|jo)\\b")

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
                { _ -> _state.value = State.ERROR }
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
        }.onFailure { _state.value = State.ERROR }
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
        val t = text.lowercase()
        if (!wakeRx.containsMatchIn(t)) return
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
        override fun onError(exception: Exception?) { _state.value = State.ERROR }
        override fun onTimeout() {}
    }
}
