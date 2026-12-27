package com.yeison.joylauncher.data

import com.yeison.joylauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Lo que la IA decide hacer con lo que dijiste. */
data class AiAction(val action: String, val query: String, val say: String)

/**
 * IA (Groq) para entender frases libres, responder preguntas, buscar lugares y recomendar música.
 */
object Groq {
    private val key get() = BuildConfig.GROQ_KEY
    val configured get() = key.isNotBlank()
    var lastError: String? = null
        private set

    // Si un modelo deja de existir, prueba el siguiente
    private val models = listOf("llama-3.3-70b-versatile", "openai/gpt-oss-120b", "openai/gpt-oss-20b", "llama-3.1-8b-instant")
    private var modelIdx = 0

    // Memoria corta de la conversación (para "¿y cuánto queda?", "la segunda", etc.)
    private val history = ArrayDeque<JSONObject>()

    private const val SYSTEM = """Eres Joy, el asistente de voz del carro de Yeison (un Chevrolet Joy, en Colombia).
Respondes SIEMPRE y SOLO con un objeto JSON: {"action":"...","query":"...","say":"..."}
Acciones posibles:
- "navigate": ir a un lugar concreto. query = nombre o dirección que se pueda buscar en Google Maps (agrega la ciudad si la sabes).
- "nearby": buscar lugares cercanos de un tipo. query = qué buscar, corto (ej: "gasolinera", "restaurante", "droguería", "cajero Bancolombia").
- "play": poner una canción o artista concretos. query = "nombre canción artista" o solo el artista.
- "play_mood": música por género, época o estado de ánimo. query = palabras para buscar una playlist en Spotify (ej: "reggaeton viejo", "salsa romántica", "música para carretera").
- "playlist": poner una playlist propia del usuario. query = nombre de la playlist.
- "pause", "resume", "next", "previous", "cancel_route": control directo. query vacío.
- "open_app": abrir una app. query = nombre de la app.
- "answer": solo responder hablando (preguntas, datos de la ruta, conversación).
Reglas:
- "say" es lo que dirás en voz alta: máximo 2 oraciones cortas, natural, amable y con tono colombiano. Sin listas, sin emojis, sin markdown.
- Responde en el mismo idioma en que te hablan.
- Usa el contexto (hora, ubicación, ruta, música, lugares mostrados) para responder.
- Si te piden "la primera", "la segunda", etc. de los lugares mostrados, usa "navigate" con el nombre y la dirección de ese lugar.
- MUY IMPORTANTE: tú no ves el mapa, pero la app sí. NUNCA digas que no sabes dónde queda un lugar.
  Si piden cualquier TIPO de lugar (restaurante, hotel, gasolinera, droguería, parqueadero, taller, cajero, supermercado, motel, baño, etc.),
  cerca o no, usa SIEMPRE "nearby" con el tipo de lugar en "query" (sin palabras como "cerca", "un", "llévame").
  Si piden un sitio con nombre propio o dirección, usa "navigate".
- Si no sabes algo que cambia con el tiempo (noticias, precios, resultados), dilo con honestidad.
- Por seguridad, nunca animes a usar el celular manejando."""

    /**
     * Convierte tu voz en texto con Whisper (muy bueno con ruido de carro y acento colombiano).
     * Devuelve null si no hay internet o no se entendió.
     */
    suspend fun transcribe(wav: ByteArray): String? = withContext(Dispatchers.IO) {
        if (!configured) return@withContext null
        runCatching {
            val boundary = "joy" + System.nanoTime()
            val c = (URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 8000; readTimeout = 15000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            c.outputStream.use { o ->
                fun field(n: String, v: String) {
                    o.write("--$boundary\r\nContent-Disposition: form-data; name=\"$n\"\r\n\r\n$v\r\n".toByteArray())
                }
                field("model", "whisper-large-v3-turbo")
                field("language", "es")
                field("temperature", "0")
                field("response_format", "json")
                field("prompt", "Órdenes de voz en un carro en Colombia: llévame a, la casa de mis papás, donde mi suegra, calle, carrera, Armenia, Quindío, Valle de Cocora, Salento, Filandia, Circasia, Calarcá, Montenegro, Quimbaya, La Tebaida, Pijao, Pereira, Santa Rosa de Cabal, pausa, siguiente, respóndele que voy en camino.")
                o.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voz.wav\"\r\nContent-Type: audio/wav\r\n\r\n".toByteArray())
                o.write(wav)
                o.write("\r\n--$boundary--\r\n".toByteArray())
            }
            if (c.responseCode !in 200..299) { lastError = "Whisper ${c.responseCode}"; return@runCatching null }
            val t = JSONObject(c.inputStream.bufferedReader().readText()).optString("text").trim().trimEnd('.', '!', '?')
            // Frases que Whisper inventa cuando solo hay ruido
            val junk = listOf("gracias por ver", "subtítulos", "suscríbete", "amara.org", "gracias.")
            t.takeIf { it.length >= 2 && junk.none { j -> it.lowercase().contains(j) } }
        }.getOrNull()
    }

    /** Pregunta a la IA. [ctx] es el estado actual del carro en texto. */
    suspend fun ask(userText: String, ctx: String): AiAction? = withContext(Dispatchers.IO) {
        if (!configured) { lastError = "Falta la clave de Groq"; return@withContext null }
        lastError = null
        val msgs = JSONArray()
        msgs.put(JSONObject().put("role", "system").put("content", SYSTEM + "\n\nContexto actual:\n" + ctx))
        history.forEach { msgs.put(it) }
        msgs.put(JSONObject().put("role", "user").put("content", userText))

        repeat(models.size) {
            val model = models[modelIdx % models.size]
            val body = JSONObject()
                .put("model", model)
                .put("messages", msgs)
                .put("temperature", 0.4)
                .put("max_tokens", 300)
                .put("response_format", JSONObject().put("type", "json_object"))
            val res = post(body)
            if (res == null) return@withContext null
            val (code, text) = res
            if (code in 200..299) {
                val content = runCatching {
                    JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
                }.getOrNull() ?: return@withContext null
                val j = runCatching { JSONObject(content) }.getOrElse {
                    // Si no vino JSON limpio, lo tomamos como respuesta hablada
                    JSONObject().put("action", "answer").put("say", content.take(240))
                }
                val act = AiAction(
                    j.optString("action", "answer").lowercase().trim(),
                    j.optString("query", "").trim(),
                    j.optString("say", "").trim()
                )
                history.addLast(JSONObject().put("role", "user").put("content", userText))
                history.addLast(JSONObject().put("role", "assistant").put("content", j.toString()))
                while (history.size > 8) history.removeFirst()
                return@withContext act
            }
            // Modelo retirado o no disponible: probamos el siguiente
            if (code == 404 || (code == 400 && text.contains("model", true))) { modelIdx++; return@repeat }
            lastError = when (code) {
                401 -> "La clave de Groq no es válida"
                429 -> "Groq: se acabó el cupo por ahora, intenta en un rato"
                else -> "Groq respondió $code"
            }
            return@withContext null
        }
        lastError = "No encontré un modelo disponible en Groq"
        null
    }

    fun forget() = history.clear()

    private fun post(body: JSONObject): Pair<Int, String>? = runCatching {
        val conn = URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        conn.doOutput = true
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("Content-Type", "application/json")
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        code to text
    }.getOrElse { lastError = "Sin conexión con la IA"; null }
}
