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
    /** Tomar la ruta más rápida que se ofreció por tráfico. */
    object TakeFaster : Command()
    object HowLong : Command()
    object Play : Command()
    object Pause : Command()
    object Next : Command()
    object Previous : Command()
    /** "Quiero escuchar música": abre la música con el mapa al lado. */
    object OpenMusic : Command()
    data class PlaySearch(val query: String) : Command()
    data class PlayPlaylist(val name: String) : Command()
    /** Buscar lugares de un tipo cerca de tu ubicación ("restaurante", "hotel"). */
    data class Nearby(val what: String) : Command()
    data class OpenApp(val name: String) : Command()
    object Home : Command()
    object NextVoice : Command()
    /** "Llévame a casa" / "al trabajo". */
    data class GoFavorite(val kind: Favorites.Kind) : Command()
    /** "Guarda aquí como casa" (o el destino, si lo dices). */
    data class SaveFavorite(val kind: Favorites.Kind, val useDestination: Boolean) : Command()
    /** "Guarda aquí como la casa de mis papás". */
    data class SaveCustomFavorite(val name: String, val useDestination: Boolean) : Command()
    /** "Respóndele que voy en camino" (sin texto: te pregunta qué responder). */
    data class ReplyMessage(val text: String?) : Command()
    object ReadMessage : Command()
    data class DownloadMap(val route: Boolean) : Command()
    object DownloadPlaces : Command()
    object MarkCamera : Command()
    object RemoveCamera : Command()
    object MarkHump : Command()
    object RemoveHump : Command()
    object CheckUpdate : Command()
    data class Unknown(val text: String) : Command()
}

object CommandParser {
    private fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[¿?¡!.,]"), "")
        .replace(Regex("\\s+"), " ")

    private val navRx = Regex(
        "^(?:por favor )?(?:llevame|lleva me|llevenme|lleveme|me llevas|me lleva|llame|llama|llamame|lleve|vamos|vamonos|ir|quiero ir|necesito ir|navega|navegar|como llego|como llegar|ruta|busca|buscar|buscame|dame la ruta|guiame|guia me)" +
            "(?: (?:a|al|a la|hasta|hasta el|hasta la|hacia|para|por))? (.+)$"
    )
    private val playlistRx = Regex("^(?:pon|ponme|pone|reproduce|coloca|colocame|play|put on) (?:mi |la |una |my |the )?(?:playlist|lista|lista de reproduccion) (?:de |del |que se llama |llamada |called )?(.+)$")
    private val playSearchRx = Regex("^(?:pon|ponme|pone|reproduce|reproducir|coloca|colocame|quiero escuchar|escuchar|busca en spotify|toca) (?:una cancion de |musica de |canciones de |la cancion |el album |algo de |a )?(.+?)(?: en spotify)?$")
    private val openRx = Regex("^(?:abre|abrir|abreme|abri|abra|lanza|entra a|entrar a|inicia|ejecuta) (?:la app |la aplicacion |el app |el |la |a )?(.+)$")

    /** true si la última orden vino en inglés (para responder en inglés). */
    var english = false
        private set

    // ---- Inglés ----
    private val enNavRx = Regex("^(?:please )?(?:take me to|navigate to|go to|drive to|directions to|route to|lets go to|let's go to|how do i get to|get me to|find) (?:the )?(.+)$")
    private val enPlayRx = Regex("^(?:please )?(?:play|put on|i want to listen to|listen to) (?:some |the song |music by |songs by |music from |something by |a song by )?(.+?)(?: on spotify)?$")
    private val enOpenRx = Regex("^(?:please )?(?:open|launch|start) (?:the )?(?:app )?(.+)$")

    private val enFavRx = Regex("^(?:please )?(?:take me|go|drive|navigate|get me|lets go|let's go)(?: to)? (?:my )?(home|work|the office|office)$")
    private val enReplyRx = Regex("^(?:reply|answer|respond|tell (?:him|her|them))(?: to (?:him|her|them|that))?(?: that)?(?: (.+))?$")

    private fun parseEnglish(t: String): Command? = when {
        enFavRx.matches(t) -> Favorites.kindOf(enFavRx.find(t)!!.groupValues[1].removePrefix("the "))?.let { Command.GoFavorite(it) }
        enReplyRx.matches(t) -> Command.ReplyMessage(enReplyRx.find(t)!!.groupValues[1].ifBlank { null })
        Regex("^(read|read me|repeat) (the |that |my last )?(message|text|whatsapp)").containsMatchIn(t) -> Command.ReadMessage
        Regex("(cancel|stop|end|exit) (the )?(route|navigation|trip|directions)").containsMatchIn(t) -> Command.CancelRoute
        Regex("(how long|how much longer|how far|when (will|do) i (arrive|get there)|what time (will|do) i (arrive|get there)|eta)").containsMatchIn(t) -> Command.HowLong
        Regex("^(next|next song|next track|skip|skip song|skip this|skip it)$").containsMatchIn(t) -> Command.Next
        Regex("^(previous|previous song|previous track|go back|last song|back)$").containsMatchIn(t) -> Command.Previous
        Regex("^(pause|stop|stop the music|pause the music|pause music|stop music)$").containsMatchIn(t) -> Command.Pause
        Regex("^(play|play music|resume|resume music|continue|play some music|music|unpause)$").containsMatchIn(t) -> Command.Play
        Regex("^(home|map|show (me )?the map|center|where am i)$").containsMatchIn(t) -> Command.Home
        Regex("(change|next|switch|another) (the )?voice").containsMatchIn(t) -> Command.NextVoice
        enOpenRx.matches(t) -> Command.OpenApp(enOpenRx.find(t)!!.groupValues[1])
        enNavRx.matches(t) -> Command.Navigate(enNavRx.find(t)!!.groupValues[1])
        playlistRx.matches(t) -> Command.PlayPlaylist(playlistRx.find(t)!!.groupValues[1])
        enPlayRx.matches(t) -> Command.PlaySearch(enPlayRx.find(t)!!.groupValues[1])
        else -> null
    }

    private val englishHint = Regex("\\b(the|to|please|what|how|take|my|song|music|next|open|navigate|stop|skip|you)\\b")

    fun parse(raw: String): Command {
        val t = norm(raw)
        val es = parseSpanish(t, raw)
        if (es !is Command.Unknown) { english = false; return es }
        val en = parseEnglish(t)
        if (en != null) { english = true; return en }
        english = englishHint.containsMatchIn(t)
        return es
    }

    // ---- Lugares cercanos ----
    private val nearHint = Regex("\\b(cerca|cercan[oa]s?|por aqui|por aca|por ahi|alrededor|mas proxim[oa]|near me|nearby|closest|near here|around here)\\b")
    private val placeVerbs = Regex("^(?:oye |hey )?(?:llevame|lleveme|me llevas|vamos|vamonos|quiero ir|necesito ir|busca(?:me)?|encuentra(?:me)?|donde (?:hay|queda|esta|encuentro)|hay|necesito|quiero|recomiendame|take me|find|where is|where's|is there|i need|navigate)\\b")
    private val fillers = setOf(
        "llevame", "lleveme", "me", "llevas", "vamos", "vamonos", "quiero", "ir", "necesito", "busca", "buscame", "encuentra", "encuentrame",
        "donde", "hay", "queda", "esta", "encuentro", "recomiendame", "a", "al", "la", "el", "los", "las", "un", "una", "unos", "unas",
        "algun", "alguna", "algunos", "de", "del", "mi", "aqui", "por", "aca", "ahi", "alrededor", "cerca", "cercano", "cercana",
        "cercanos", "cercanas", "mas", "proximo", "proxima", "que", "este", "oye", "hey", "joy", "porfa", "favor", "parce", "y",
        "take", "to", "find", "where", "is", "there", "the", "an", "i", "need", "near", "nearby", "closest", "around", "here", "navigate", "s", "it"
    )
    private val articleStart = Regex("^(?:un|una|unos|unas|algun|alguna|a|an|some) ")

    /** Si la frase pide "un tipo de lugar" (no un sitio con nombre), devuelve qué buscar. */
    private fun nearbyWhat(t: String): String? {
        val placeish = nearHint.containsMatchIn(t) || (placeVerbs.containsMatchIn(t) && Regex("\\b(?:a|al) (?:un|una|algun|alguna) ").containsMatchIn(t))
        if (!placeish) return null
        val what = t.replace("'", " ").split(" ").filter { it.isNotBlank() && it !in fillers }.joinToString(" ")
        return what.takeIf { it.length >= 3 }
    }

    /** "llévame a un hotel" → buscar hoteles cerca, en vez de un sitio llamado "un hotel". */
    fun genericPlace(query: String): String? {
        val q = norm(query)
        if (!articleStart.containsMatchIn(q) && !nearHint.containsMatchIn(q)) return null
        val what = q.split(" ").filter { it.isNotBlank() && it !in fillers }.joinToString(" ")
        return what.takeIf { it.length >= 3 }
    }

    private val favGoRx = Regex("^(?:por favor )?(?:llevame|lleveme|me llevas|vamos|vamonos|ir|quiero ir|necesito ir|navega|ruta|como llego|guiame|volvamos|regresemos|devuelveme|arranquemos|pongame ruta|ponme ruta)(?: (?:a|al|a la|para|para la|pa|pa la|hacia|hasta|hasta la|hasta el))? (?:la |mi |el )?(casa|trabajo|oficina|chamba)$")
    private val favSaveRx = Regex("^(?:guarda|guardar|guardame|graba|grabar|marca|marcar|registra|pon|ponle|deja)\\b.*?\\bcomo (?:mi |la |el )?(.+)$")
    private val favHereRx = Regex("^(?:aqui|aca|este lugar|esta direccion|este sitio) es (?:mi |la |el )?(.+)$")
    private val replyRx = Regex("^(?:respondele|responde|responder|respondale|contestale|contesta|contestar|contestele|dile|digale|escribele|mandale)(?: a (?:mi |la |el )?[a-z]+)?(?: que| esto)?(?: (.+))?$")
    private val readMsgRx = Regex("^(?:lee|leeme|leer|repite|repiteme|que dice|que dijo)(?: me)? (?:el |ese |mi |el ultimo |ultimo )?(?:mensaje|whatsapp|chat)")

    private fun parseSpanish(t: String, raw: String): Command {
        if (Regex("^(?:si |dale |listo )?(?:cambiala|cambia la ruta|cambiar la ruta|toma la otra|toma la otra ruta|tomala|la mas rapida|ruta mas rapida|toma la mas rapida|vamos por la otra|por la otra)$").matches(t)) return Command.TakeFaster
        favGoRx.find(t)?.let { m -> Favorites.kindOf(m.groupValues[1])?.let { return Command.GoFavorite(it) } }
        favSaveRx.find(t)?.let { m -> val n = m.groupValues[1].trim()
            return Favorites.kindOf(n)?.let { Command.SaveFavorite(it, t.contains("destino")) } ?: Command.SaveCustomFavorite(n, t.contains("destino")) }
        favHereRx.find(t)?.let { m -> val n = m.groupValues[1].trim()
            return Favorites.kindOf(n)?.let { Command.SaveFavorite(it, false) } ?: Command.SaveCustomFavorite(n, false) }
        if (readMsgRx.containsMatchIn(t)) return Command.ReadMessage
        replyRx.find(t)?.let { m -> return Command.ReplyMessage(m.groupValues[1].ifBlank { null }) }
        if (Regex("^(?:descarga|descargar|descargame|baja|bajar|guarda|guardar) (?:el |los )?mapas? .*(?:quindio|risaralda|eje cafetero|departamento)").containsMatchIn(t)) return Command.DownloadPlaces
        val hump = "(?:policias? acostados?|resaltos?|reductor(?:es)?(?: de velocidad)?|tumulos?)"
        if (Regex("^(?:ya no hay|ya no esta|quita|quitar|borra|borrar|elimina) (?:mas )?(?:el |ese |este |un |ningun )?$hump(?: (?:aqui|de aqui|aca|de aca))?$").matches(t)) return Command.RemoveHump
        if (Regex("^(?:ojo )?(?:aqui |aca )?(?:hay|marca|marcar|guarda|guardar|pon|agrega|esta) (?:un |el |este |ese |otro )?$hump(?: (?:aqui|aca|en este punto))?$").matches(t)) return Command.MarkHump
        val camera = "camaras?(?: de (?:fotomultas?|velocidad|fotodeteccion|transito))?|fotomultas?"
        if (Regex("^(?:ya no hay|ya no esta|quita|quitar|borra|borrar|elimina) (?:mas )?(?:la |las |esa |esta |una |ninguna )?(?:$camera)(?: (?:aqui|de aqui|aca|de aca))?$").matches(t)) return Command.RemoveCamera
        if (Regex("^(?:ojo )?(?:aqui |aca )?(?:hay|marca|marcar|guarda|guardar|pon|agrega|esta) (?:una |la |esta |esa |otra )?(?:$camera)(?: (?:aqui|aca|en este punto))?$").matches(t)) return Command.MarkCamera
        if (Regex("^(?:descarga|descargar|descargame|baja|bajar|guarda|guardar) (?:el |los )?mapas? (?:de |para )?(?:la |mi |esta )?ruta").containsMatchIn(t)) return Command.DownloadMap(true)
        if (Regex("^(?:descarga|descargar|descargame|baja|bajar|guarda|guardar) (?:el |los )?mapas?( |$)").containsMatchIn(t)) return Command.DownloadMap(false)
        if (Regex("^(?:actualiza|actualizar|busca|buscar|hay) (?:la )?(?:app|aplicacion|actualizacion|actualizaciones|version nueva)").containsMatchIn(t)) return Command.CheckUpdate
        nearbyWhat(t)?.let { if (!t.startsWith("pon") && !t.startsWith("reproduce")) return Command.Nearby(it) }
        return when {
            t.isBlank() -> Command.Unknown(raw)
            Regex("(cancela|cancelar|termina|terminar|quita|detener|deten|para) (la )?(ruta|navegacion|viaje)").containsMatchIn(t) -> Command.CancelRoute
            Regex("(cuanto (me )?falta|a que hora llego|cuanto demoro|cuanto tiempo)").containsMatchIn(t) -> Command.HowLong
            Regex("^(siguiente|cambia(la)?|cambia la cancion|otra cancion|adelanta|la siguiente)").containsMatchIn(t) -> Command.Next
            Regex("^(anterior|la anterior|devuelve|atras|repite)").containsMatchIn(t) -> Command.Previous
            Regex("^(pausa|pausar|para la musica|deten la musica|silencio|para)$").containsMatchIn(t) -> Command.Pause
            Regex("^(play|reproduce|reproducir|continua|sigue|dale play|reanuda)$").containsMatchIn(t) -> Command.Play
            Regex("^(?:(?:abre|abreme|muestrame|ve a|vamos a|quiero|quiero ver|pon|ponme|pone)(?: (?:a|algo de))? )?(?:(?:escuchar|oir|poner) )?(?:la |mi |mis )?(?:musica|playlists?|listas)$").matches(t) -> Command.OpenMusic
            Regex("^(inicio|mapa|ve al mapa|centra|mi ubicacion|donde estoy)").containsMatchIn(t) -> Command.Home
            Regex("(cambia|cambiar|otra|siguiente) (la )?voz").containsMatchIn(t) -> Command.NextVoice
            openRx.matches(t) -> Command.OpenApp(openRx.find(t)!!.groupValues[1])
            navRx.matches(t) -> Command.Navigate(navRx.find(t)!!.groupValues[1])
            playlistRx.matches(t) -> Command.PlayPlaylist(playlistRx.find(t)!!.groupValues[1])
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
        // Por si el reproductor no se pausa, al menos se baja mientras hablas
        MusicDuck.duck(context, 12_000)
    }

    private fun restoreMusic() {
        MusicDuck.release()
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
            .putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("en-US"))
            .apply {
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, arrayListOf("es-CO", "en-US"))
                }
            }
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
