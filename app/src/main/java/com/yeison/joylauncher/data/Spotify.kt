package com.yeison.joylauncher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.yeison.joylauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Spotify conectado a tu cuenta (Premium): busca la canción exacta y la pone
 * en el Spotify del carro sin abrir su pantalla.
 */
object Spotify {
    const val REDIRECT = "joylauncher://spotify-callback"
    private const val SCOPES = "user-modify-playback-state user-read-playback-state user-read-currently-playing"
    private val clientId get() = BuildConfig.SPOTIFY_CLIENT_ID

    val configured get() = clientId.isNotBlank()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    var lastError: String? = null
        private set

    private fun sp(c: Context) = c.getSharedPreferences("spotify", Context.MODE_PRIVATE)

    fun init(c: Context) {
        _connected.value = sp(c).getString("refresh", null) != null
    }

    fun disconnect(c: Context) {
        sp(c).edit().clear().apply()
        _connected.value = false
    }

    /** Abre el navegador para que entres con tu cuenta de Spotify (solo la primera vez). */
    fun login(c: Context) {
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        sp(c).edit().putString("verifier", verifier).apply()
        val url = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SCOPES)
            .build()
        c.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Spotify nos devuelve a la app con un código; lo cambiamos por el permiso. */
    suspend fun handleRedirect(c: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val code = uri.getQueryParameter("code") ?: run { lastError = uri.getQueryParameter("error"); return@withContext false }
        val verifier = sp(c).getString("verifier", null) ?: return@withContext false
        val res = postForm(
            "https://accounts.spotify.com/api/token",
            mapOf(
                "grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT,
                "client_id" to clientId, "code_verifier" to verifier
            )
        ) ?: return@withContext false
        save(c, res)
        _connected.value = true
        true
    }

    private fun save(c: Context, j: JSONObject) {
        val e = sp(c).edit()
            .putString("access", j.getString("access_token"))
            .putLong("expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000)
        j.optString("refresh_token").takeIf { it.isNotBlank() }?.let { e.putString("refresh", it) }
        e.apply()
    }

    private fun token(c: Context): String? {
        val p = sp(c)
        val access = p.getString("access", null)
        if (access != null && System.currentTimeMillis() < p.getLong("expires", 0)) return access
        val refresh = p.getString("refresh", null) ?: return null
        val res = postForm(
            "https://accounts.spotify.com/api/token",
            mapOf("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to clientId)
        ) ?: return null
        save(c, res)
        return res.getString("access_token")
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun postForm(url: String, form: Map<String, String>): JSONObject? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        conn.outputStream.use { it.write(form.entries.joinToString("&") { "${it.key}=${enc(it.value)}" }.toByteArray()) }
        val ok = conn.responseCode in 200..299
        val body = (if (ok) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (!ok) { lastError = "Spotify ${conn.responseCode}: $body".take(160); null } else JSONObject(body)
    }.getOrElse { lastError = it.message; null }

    private class Resp(val code: Int, val body: String)

    private fun api(c: Context, method: String, path: String, json: String? = null): Resp? {
        val t = token(c) ?: return null
        return runCatching {
            val conn = URL("https://api.spotify.com/v1$path").openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.setRequestProperty("Authorization", "Bearer $t")
            if (json != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(json.toByteArray()) }
            } else if (method == "PUT") {
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(0)
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            Resp(code, body)
        }.getOrElse { lastError = it.message; null }
    }

    private fun norm(s: String) = Actions.norm(s)

    /** Busca: si dijiste solo un artista pone sus canciones; si no, la canción. Devuelve (uri, nombre). */
    private fun search(c: Context, query: String): Pair<JSONObject, String>? {
        var r = api(c, "GET", "/search?q=${enc(query)}&type=track,artist&limit=1") ?: return null
        if (r.code == 403) r = api(c, "GET", "/search?q=${enc(query)}&type=track&limit=1") ?: return null
        if (r.code !in 200..299) {
            val why = runCatching { JSONObject(r.body).getJSONObject("error").getString("message") }.getOrDefault("")
            lastError = if (r.code == 403 && why.contains("registered", true))
                "Tu cuenta no está agregada en la app de Spotify (User Management)"
            else "Búsqueda ${r.code}: $why".trim()
            return null
        }
        val j = JSONObject(r.body)
        val artist = j.optJSONObject("artists")?.optJSONArray("items")?.optJSONObject(0)
        if (artist != null && norm(artist.getString("name")) == norm(query)) {
            return JSONObject().put("context_uri", artist.getString("uri")) to artist.getString("name")
        }
        val track = j.optJSONObject("tracks")?.optJSONArray("items")?.optJSONObject(0) ?: return null
        val by = track.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
        val body = JSONObject().put("uris", org.json.JSONArray().put(track.getString("uri")))
        return body to (track.getString("name") + if (by.isNotBlank()) " de $by" else "")
    }

    /** El Spotify de esta pantalla como "dispositivo" (o el que esté activo). */
    private fun deviceId(c: Context): String? {
        val r = api(c, "GET", "/me/player/devices") ?: return null
        if (r.code !in 200..299) return null
        val arr = JSONObject(r.body).optJSONArray("devices") ?: return null
        val list = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { !it.optBoolean("is_restricted") }
        val model = norm(Build.MODEL)
        return (list.firstOrNull { norm(it.optString("name")) == model && model.isNotBlank() }
            ?: list.firstOrNull { it.optBoolean("is_active") }
            ?: list.firstOrNull())?.optString("id")
    }

    /**
     * Pone la canción. Devuelve el nombre de lo que puso o null (mira lastError).
     * [wake] despierta el Spotify del carro si todavía no aparece como dispositivo.
     */
    suspend fun play(c: Context, query: String, wake: () -> Unit): String? = withContext(Dispatchers.IO) {
        lastError = null
        val found = search(c, query) ?: run { if (lastError == null) lastError = "No encontré $query"; return@withContext null }
        var device = deviceId(c)
        if (device == null) {
            withContext(Dispatchers.Main) { wake() }
            repeat(12) { if (device == null) { delay(500); device = deviceId(c) } }
        }
        if (device == null) { lastError = "Spotify no está abierto en el carro"; return@withContext null }
        var r = api(c, "PUT", "/me/player/play?device_id=${enc(device!!)}", found.first.toString())
        if (r != null && r.code == 404) {
            // A veces hay que "pasar" la reproducción a este dispositivo primero
            api(c, "PUT", "/me/player", JSONObject().put("device_ids", org.json.JSONArray().put(device)).put("play", false).toString())
            delay(700)
            r = api(c, "PUT", "/me/player/play?device_id=${enc(device!!)}", found.first.toString())
        }
        if (r == null || r.code !in 200..299) {
            lastError = when (r?.code) {
                403 -> "Spotify dice que se necesita Premium"
                404 -> "Spotify no encontró el reproductor del carro"
                null -> lastError ?: "Sin conexión con Spotify"
                else -> "Spotify respondió ${r.code}"
            }
            return@withContext null
        }
        found.second
    }
}
