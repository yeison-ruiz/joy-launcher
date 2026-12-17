package com.yeison.joylauncher.data

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.text.Normalizer

/** Lo que el asistente entendió. */
sealed class Command {
    data class Navigate(val query: String) : Command()
    object CancelRoute : Command()
    object HowLong : Command()
    object Play : Command()
    object Pause : Command()
    object Next : Command()
    object Previous : Command()
    data class PlaySearch(val query: String) : Command()
    data class OpenApp(val name: String) : Command()
    object Home : Command()
    object NextVoice : Command()
    data class Unknown(val text: String) : Command()
}

object CommandParser {
    private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[¿?¡!.,]"), "")
        .replace(Regex("\\s+"), " ")

    private val navRx = Regex(
        "^(?:por favor )?(?:llevame|lleva me|vamos|ir|quiero ir|navega|navegar|como llego|como llegar|ruta|busca|buscar|dame la ruta)" +
            "(?: (?:a|al|a la|hasta|hasta el|hasta la|hacia|para|por))? (.+)$"
    )
    private val playSearchRx = Regex("^(?:pon|ponme|pone|reproduce|reproducir|coloca|colocame|quiero escuchar|escuchar|busca en spotify|toca) (?:una cancion de |musica de |canciones de |la cancion |el album |algo de |a )?(.+?)(?: en spotify)?$")
    private val openRx = Regex("^(?:abre|abrir|abreme|abri|abra|lanza|entra a|entrar a|inicia|ejecuta) (?:la app |la aplicacion |el app |el |la |a )?(.+)$")

    fun parse(raw: String): Command {
        val t = norm(raw)
        return when {
            t.isBlank() -> Command.Unknown(raw)
            Regex("(cancela|cancelar|termina|terminar|quita|detener|deten|para) (la )?(ruta|navegacion|viaje)").containsMatchIn(t) -> Command.CancelRoute
            Regex("(cuanto (me )?falta|a que hora llego|cuanto demoro|cuanto tiempo)").containsMatchIn(t) -> Command.HowLong
            Regex("^(siguiente|cambia(la)?|cambia la cancion|otra cancion|adelanta|la siguiente)").containsMatchIn(t) -> Command.Next
            Regex("^(anterior|la anterior|devuelve|atras|repite)").containsMatchIn(t) -> Command.Previous
            Regex("^(pausa|pausar|para la musica|deten la musica|silencio|para)$").containsMatchIn(t) -> Command.Pause
            Regex("^(play|musica|pon musica|ponme musica|pon algo de musica|reproduce|reproducir|continua|sigue|dale play|reanuda|pon la musica|quiero musica|quiero escuchar musica)$").containsMatchIn(t) -> Command.Play
            Regex("^(inicio|mapa|ve al mapa|centra|mi ubicacion|donde estoy)").containsMatchIn(t) -> Command.Home
            Regex("(cambia|cambiar|otra|siguiente) (la )?voz").containsMatchIn(t) -> Command.NextVoice
            openRx.matches(t) -> Command.OpenApp(openRx.find(t)!!.groupValues[1])
            navRx.matches(t) -> Command.Navigate(navRx.find(t)!!.groupValues[1])
            playSearchRx.matches(t) -> Command.PlaySearch(playSearchRx.find(t)!!.groupValues[1])
            else -> Command.Unknown(raw)
        }
    }
}

/** Escucha por el micrófono con el reconocimiento de voz de Google, dentro de la app. */
class Listener(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    private var focus: android.media.AudioFocusRequest? = null

    /** Pausa la música mientras te escucha (se reanuda sola al terminar). */
    private fun quietMusic() {
        if (android.os.Build.VERSION.SDK_INT < 26) return
        val req = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()
            ).build()
        focus = req
        runCatching { am.requestAudioFocus(req) }
    }

    private fun restoreMusic() {
        focus?.let { f -> runCatching { am.abandonAudioFocusRequest(f) } }
        focus = null
    }

    fun available() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(onPartial: (String) -> Unit, onResult: (String?) -> Unit) {
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { onResult(null); stop() }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
            }
            override fun onResults(results: Bundle?) {
                onResult(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                stop()
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CO")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        quietMusic()
        r.startListening(i)
    }

    fun stop() {
        restoreMusic()
        recognizer?.let { runCatching { it.cancel(); it.destroy() } }
        recognizer = null
    }
}
