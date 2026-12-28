package com.yeison.joylauncher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.yeison.joylauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * Nada de aquí corre solo: únicamente habla con Spotify cuando abres la música o pides una canción.
 */
object Spotify {
    const val REDIRECT = "joylauncher://spotify-callback"
    private const val SCOPES = "user-modify-playback-state user-read-playback-state user-read-currently-playing " +
        "user-library-read user-library-modify user-read-recently-played user-top-read playlist-read-private playlist-read-collaborative"
    private val clientId get() = BuildConfig.SPOTIFY_CLIENT_ID

    val configured get() = clientId.isNotBlank()
    /** Acabas de entrar con tu cuenta: se abre la música. */
    val justConnected = MutableStateFlow(false)

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    var lastError: String? = null
        private set

    private fun sp(c: Context) = c.getSharedPreferences("spotify", Context.MODE_PRIVATE)

    /** Si ya habías entrado con tu cuenta, sigue conectado (no hay que entrar otra vez). */
    fun init(c: Context) {
        _connected.value = configured && !sp(c).getString("refresh", null).isNullOrBlank()
    }

    fun disconnect(c: Context) {
        sp(c).edit().clear().apply()
        library.clear()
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
        sp(c).edit().putString("scopes", SCOPES).apply()
        library.clear()
        _connected.value = true; justConnected.value = true
        true
    }

    /** Conectado con permisos viejos: hay que volver a entrar para ver tu biblioteca. */
    fun needsReconnect(c: Context) = _connected.value && sp(c).getString("scopes", "") != SCOPES

    private fun save(c: Context, j: JSONObject) {
        val e = sp(c).edit()
            .putString("access", j.getString("access_token"))
            .putLong("expires", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000)
        j.optString("refresh_token").takeIf { it.isNotBlank() }?.let { e.putString("refresh", it) }
        e.apply()
    }

    /**
     * Spotify cambia la llave cada vez que se renueva: si dos cosas la renuevan a la vez, la segunda daña la conexión.
     * Por eso va de a una.
     */
    @Synchronized
    private fun token(c: Context): String? {
        val p = sp(c)
        val access = p.getString("access", null)
        if (access != null && System.currentTimeMillis() < p.getLong("expires", 0)) return access
        val refresh = p.getString("refresh", null) ?: return null
        val res = postForm(
            "https://accounts.spotify.com/api/token",
            mapOf("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to clientId)
        ) ?: run {
            // La conexión ya no sirve (no es falta de internet): que vuelva a salir el botón de conectar
            if (expired(lastError)) { sp(c).edit().remove("refresh").remove("access").apply(); library.clear(); _connected.value = false; lastError = "Se venció la conexión con Spotify: vuelve a conectarlo" }
            return null
        }
        save(c, res)
        return res.getString("access_token")
    }

    /** ¿Spotify dijo que la llave ya no sirve? Un fallo de internet no cuenta. */
    internal fun expired(error: String?) = error != null && ("invalid_grant" in error || "invalid_client" in error)

    /** Lo que suena según tu cuenta. Sirve aunque Joy no tenga el permiso de música. */
    data class Now(val title: String, val artist: String, val image: String?, val playing: Boolean, val progress: Float)

    suspend fun now(c: Context): Now? = withContext(Dispatchers.IO) {
        val r = api(c, "GET", "/me/player/currently-playing") ?: return@withContext null
        if (r.code == 200) runCatching { parseNow(r.body) }.getOrNull() else null
    }

    internal fun parseNow(body: String): Now? {
        val j = JSONObject(body); val t = j.optJSONObject("item") ?: return null
        val name = t.optString("name").ifBlank { return null }
        val imgs = (t.optJSONObject("album") ?: t).optJSONArray("images")
        val total = t.optLong("duration_ms", 0)
        return Now(name, t.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty(), imgs?.optJSONObject(minOf(1, imgs.length() - 1).coerceAtLeast(0))?.optString("url"),
            j.optBoolean("is_playing"), if (total > 0) (j.optLong("progress_ms").toFloat() / total).coerceIn(0f, 1f) else 0f)
    }

    internal fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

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

    internal class Resp(val code: Int, val body: String)

    internal fun api(c: Context, method: String, path: String, json: String? = null): Resp? {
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

    private val stop = setOf("de", "del", "la", "el", "los", "las", "y", "a", "cancion", "canciones", "musica", "tema", "por", "favor", "un", "una", "que", "se", "llama", "feat", "ft", "con")
    private fun words(s: String) = norm(s).split(" ").filter { it.isNotBlank() && it !in stop }.toSet()

    /** Qué tanto se parece una palabra dicha a una escrita (tolera errores de reconocimiento). */
    private fun close(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 4 || b.length < 4) return false
        if (a.startsWith(b) || b.startsWith(a)) return true
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (x in 0..a.length) d[x][0] = x
        for (y in 0..b.length) d[0][y] = y
        for (x in 1..a.length) for (y in 1..b.length)
            d[x][y] = minOf(d[x - 1][y] + 1, d[x][y - 1] + 1, d[x - 1][y - 1] + if (a[x - 1] == b[y - 1]) 0 else 1)
        return d[a.length][b.length] <= maxOf(1, minOf(a.length, b.length) / 4)
    }

    private fun overlap(q: Set<String>, t: Set<String>) = q.count { w -> t.any { close(w, it) } }

    /**
     * Busca varias opciones y escoge la que más se parece a lo que dijiste
     * (nombre de la canción + artista), no simplemente la primera.
     */
    private fun search(c: Context, query: String): Pair<JSONObject, String>? {
        var r = api(c, "GET", "/search?q=${enc(query)}&type=track,artist&limit=10&best_match=true") ?: return null
        if (r.code == 403 || r.code == 400) r = api(c, "GET", "/search?q=${enc(query)}&type=track&limit=10") ?: return null
        if (r.code !in 200..299) {
            val why = runCatching { JSONObject(r.body).getJSONObject("error").getString("message") }.getOrDefault("")
            lastError = if (r.code == 403 && why.contains("registered", true))
                "Tu cuenta no está agregada en la app de Spotify (User Management)"
            else "Búsqueda ${r.code}: $why".trim()
            return null
        }
        val j = JSONObject(r.body)
        val q = words(query)
        if (q.isEmpty()) return null

        // ¿Dijiste solo un artista? ("pon Yeison Jiménez")
        val artists = j.optJSONObject("artists")?.optJSONArray("items")
        if (artists != null) for (k in 0 until artists.length()) {
            val a = artists.getJSONObject(k)
            val aw = words(a.getString("name"))
            if (aw.isNotEmpty() && overlap(q, aw) == q.size && overlap(aw, q) == aw.size) {
                return JSONObject().put("context_uri", a.getString("uri")) to a.getString("name")
            }
        }

        val tracks = j.optJSONObject("tracks")?.optJSONArray("items") ?: return null
        var best: JSONObject? = null
        var bestScore = -1.0
        for (k in 0 until tracks.length()) {
            val t = tracks.getJSONObject(k)
            val name = words(t.getString("name").replace(Regex("\\(.*?\\)|\\[.*?]| - .*$"), ""))
            val arts = t.optJSONArray("artists")?.let { a -> (0 until a.length()).flatMap { words(a.getJSONObject(it).getString("name")) }.toSet() } ?: emptySet()
            val all = name + arts
            var score = overlap(q, all) * 10.0                      // palabras tuyas que aparecen
            if (name.isNotEmpty() && overlap(name, q) == name.size) score += 25  // dijiste el nombre completo
            if (arts.isNotEmpty() && overlap(arts, q) > 0) score += 10           // y el artista
            score -= (all.size - overlap(all, q)) * 1.5                          // palabras de más
            score -= k * 0.8                                                     // Spotify ya ordena por relevancia
            score += t.optInt("popularity", 0) / 25.0
            if (score > bestScore) { bestScore = score; best = t }
        }
        val track = best ?: return null
        val by = track.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
        val body = JSONObject().put("uris", org.json.JSONArray().put(track.getString("uri")))
        return body to (track.getString("name") + if (by.isNotBlank()) " de $by" else "")
    }

    /**
     * El Spotify de ESTE equipo (la pantalla del carro o el celular donde está la app),
     * no el del computador ni el reproductor web.
     * Con [strict] devuelve null si no lo encuentra (para despertarlo y volver a buscar).
     */
    // El reproductor de esta pantalla se recuerda 10 min: una consulta menos cada vez que pides música
    private var cachedDevice: String? = null
    private var cachedAt = 0L

    private fun deviceId(c: Context, strict: Boolean): String? {
        if (strict && cachedDevice != null && System.currentTimeMillis() - cachedAt < 600_000) return cachedDevice
        val id = findDevice(c, strict)
        if (strict && id != null) { cachedDevice = id; cachedAt = System.currentTimeMillis() }
        return id
    }

    private fun findDevice(c: Context, strict: Boolean): String? {
        val r = api(c, "GET", "/me/player/devices") ?: return null
        if (r.code !in 200..299) return null
        val arr = JSONObject(r.body).optJSONArray("devices") ?: return null
        val list = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { !it.optBoolean("is_restricted") }
        val cr = c.contentResolver
        val names = listOfNotNull(
            runCatching { android.provider.Settings.Global.getString(cr, "device_name") }.getOrNull(),
            runCatching { android.provider.Settings.Secure.getString(cr, "bluetooth_name") }.getOrNull(),
            Build.MODEL, "${Build.MANUFACTURER} ${Build.MODEL}"
        ).map { norm(it) }.filter { it.isNotBlank() }.toSet()
        val byName = list.firstOrNull { norm(it.optString("name")) in names }
        if (byName != null) return byName.optString("id")
        val localTypes = setOf("smartphone", "tablet", "automobile")
        val local = list.filter { it.optString("type").lowercase() in localTypes }
        val pick = local.firstOrNull { it.optBoolean("is_active") } ?: local.singleOrNull() ?: local.firstOrNull()
        if (pick != null) return pick.optString("id")
        if (strict) return null
        return (list.firstOrNull { it.optBoolean("is_active") } ?: list.firstOrNull())?.optString("id")
    }

    data class SpTrack(val name: String, val artist: String, val uri: String, val image: String?)
    data class Panel(val artist: String, val image: String?, val tracks: List<SpTrack>, val artistId: String? = null)
    data class Played(val label: String, val panel: Panel?)

    private fun toTrack(t: JSONObject): SpTrack {
        val imgs = t.optJSONObject("album")?.optJSONArray("images")
        val img = if (imgs != null && imgs.length() > 0) imgs.getJSONObject(if (imgs.length() > 1) 1 else 0).optString("url") else null
        val artist = t.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
        return SpTrack(t.getString("name"), artist, t.getString("uri"), img)
    }

    /** Canciones del artista (para la cola y el panel). */
    private fun artistPanel(c: Context, artist: String): Panel? {
        val r = api(c, "GET", "/search?q=${enc("artist:\"$artist\"")}&type=track,artist&limit=10") ?: return null
        if (r.code !in 200..299) return null
        val j = JSONObject(r.body)
        val a = j.optJSONObject("artists")?.optJSONArray("items")?.optJSONObject(0)
        val aImgs = a?.optJSONArray("images")
        val aImg = if (aImgs != null && aImgs.length() > 0) aImgs.getJSONObject(aImgs.length() - 1).optString("url") else null
        val items = j.optJSONObject("tracks")?.optJSONArray("items") ?: return null
        val wanted = norm(artist)
        val tracks = (0 until items.length()).map { toTrack(items.getJSONObject(it)) }
            .filter { norm(it.artist) == wanted || norm(it.artist).contains(wanted) }
            .distinctBy { norm(it.name) }
        if (tracks.isEmpty()) return null
        return Panel(a?.optString("name")?.takeIf { it.isNotBlank() } ?: artist, aImg, tracks, a?.optString("id")?.takeIf { it.isNotBlank() })
    }

    private const val SPOTIFY_PKG = "com.spotify.music"

    /** Tecla "play" directo a Spotify: lo arranca en segundo plano aunque esté cerrado. */
    private fun mediaButtonToSpotify(c: Context) {
        for (action in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
            val i = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(SPOTIFY_PKG)
                .putExtra(Intent.EXTRA_KEY_EVENT, android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
            runCatching { c.sendBroadcast(i) }
        }
    }

    /** Vuelve a Joy Launcher (al mapa) después de abrir Spotify un momento. */
    private fun backToJoy(c: Context) {
        val i = Intent(c, com.yeison.joylauncher.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { c.startActivity(i) }
    }

    internal suspend fun playBody(c: Context, body: JSONObject, wake: () -> Unit): Boolean {
        var device = deviceId(c, strict = true)
        if (device == null) {
            // Spotify está dormido: lo despertamos por detrás, SIN abrir su pantalla (no sales del mapa)
            withContext(Dispatchers.Main) { wake(); mediaButtonToSpotify(c) }
            for (i in 1..12) {
                if (device != null) break
                delay(1000)
                if (i == 5) withContext(Dispatchers.Main) { mediaButtonToSpotify(c) } // segundo empujón
                device = deviceId(c, strict = true)
            }
        }
        if (device == null) device = deviceId(c, strict = false)
        if (device == null) { lastError = "Spotify está cerrado en la pantalla. Ábrelo una vez y vuelve al mapa"; return false }
        var r = api(c, "PUT", "/me/player/play?device_id=${enc(device!!)}", body.toString())
        // 404 = reproductor no activo. 502/503 = el Spotify de la pantalla está dormido y no contestó a tiempo.
        // En ambos casos: lo despertamos, le pasamos la reproducción y reintentamos (hasta 3 veces).
        var tries = 0
        while (r != null && (r.code == 404 || r.code in 500..599) && tries < 3) {
            tries++
            if (r.code == 404) cachedDevice = null
            withContext(Dispatchers.Main) { mediaButtonToSpotify(c) }
            api(c, "PUT", "/me/player", JSONObject().put("device_ids", org.json.JSONArray().put(device)).put("play", false).toString())
            delay(900L * tries + 600)
            r = api(c, "PUT", "/me/player/play?device_id=${enc(device!!)}", body.toString())
        }
        if (r == null || r.code !in 200..299) {
            lastError = when (r?.code) {
                401, 403, 429 -> explain(r.code, r.body)
                404 -> "Spotify no encontró el reproductor del carro"
                in 500..599 -> "Spotify no respondió (está dormido o sin señal). Intenta otra vez"
                null -> lastError ?: "Sin conexión con Spotify"
                else -> "Spotify respondió ${r.code}"
            }
            return false
        }
        // Revisamos POR DETRÁS que de verdad esté sonando aquí (no te hace esperar la respuesta)
        val dev = device!!
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            delay(1500)
            val st = api(c, "GET", "/me/player")
            val ok = st != null && st.code == 200 && runCatching {
                val j = JSONObject(st.body)
                j.optBoolean("is_playing") && j.optJSONObject("device")?.optString("id") == dev
            }.getOrDefault(false)
            if (!ok) {
                api(c, "PUT", "/me/player", JSONObject().put("device_ids", org.json.JSONArray().put(dev)).put("play", true).toString())
                delay(800)
                api(c, "PUT", "/me/player/play?device_id=${enc(dev)}", null)
            }
        }
        return true
    }

    /** Toca una canción del panel: suena esa y siguen las demás (así "siguiente" funciona). */
    suspend fun playFromPanel(c: Context, panel: Panel, index: Int, wake: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        val uris = org.json.JSONArray()
        panel.tracks.forEach { uris.put(it.uri) }
        playBody(c, JSONObject().put("uris", uris).put("offset", JSONObject().put("position", index)), wake)
    }

    /**
     * Pone lo que pediste. Si es una canción, detrás pone más canciones del mismo artista
     * para que el botón "siguiente" tenga a dónde pasar. Devuelve también el panel del artista.
     */
    suspend fun play(c: Context, query: String, wake: () -> Unit): Played? = withContext(Dispatchers.IO) {
        lastError = null
        val found = search(c, query) ?: run { if (lastError == null) lastError = "No encontré $query"; return@withContext null }
        val body = found.first
        val artistName = if (body.has("context_uri")) found.second else found.second.substringAfterLast(" de ", "")
        val panel = artistName.takeIf { it.isNotBlank() }?.let { artistPanel(c, it) }
        if (body.has("uris") && panel != null) {
            val first = body.getJSONArray("uris").getString(0)
            val uris = org.json.JSONArray().put(first)
            panel.tracks.filter { it.uri != first }.forEach { uris.put(it.uri) }
            body.put("uris", uris)
        }
        if (!playBody(c, body, wake)) return@withContext null
        Played(found.second, panel)
    }

    data class SpPlaylist(val name: String, val uri: String, val image: String?, val count: Int)

    /** Tus playlists de Spotify. */
    suspend fun playlists(c: Context): List<SpPlaylist> = withContext(Dispatchers.IO) {
        lastError = null
        var r = api(c, "GET", "/me/playlists?limit=50") ?: return@withContext emptyList()
        // Spotify bajó los máximos en apps personales: si no deja 50, pedimos 10
        if (r.code == 400) r = api(c, "GET", "/me/playlists?limit=10") ?: return@withContext emptyList()
        if (r.code !in 200..299) { lastError = explain(r.code, r.body); return@withContext emptyList() }
        parsePlaylists(r.body)
    }

    internal fun parsePlaylists(body: String): List<SpPlaylist> {
        val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }.map { p ->
            val imgs = p.optJSONArray("images")
            val img = if (imgs != null && imgs.length() > 0) imgs.getJSONObject(0).optString("url") else null
            val count = p.optJSONObject("tracks")?.optInt("total") ?: p.optJSONObject("items")?.optInt("total") ?: 0
            SpPlaylist(p.optString("name"), p.optString("uri"), img, count)
        }.filter { it.uri.isNotBlank() }
    }

    /** Lo que ya se trajo, para no volver a pedirlo cada vez que abres la música. */
    class Library { var playlists: List<SpPlaylist>? = null; var liked: List<SpTrack>? = null; fun clear() { playlists = null; liked = null } }
    val library = Library()

    /** Tus "Me gusta", las más nuevas primero. */
    suspend fun liked(c: Context): List<SpTrack> = withContext(Dispatchers.IO) {
        lastError = null
        val out = ArrayList<SpTrack>()
        var limit = 50; var offset = 0
        while (out.size < 100) {
            var r = api(c, "GET", "/me/tracks?limit=$limit&offset=$offset") ?: break
            if (r.code == 400 && limit > 10) { limit = 10; r = api(c, "GET", "/me/tracks?limit=$limit&offset=$offset") ?: break }
            if (r.code !in 200..299) { lastError = explain(r.code, r.body); break }
            val page = parseTracks(JSONObject(r.body).optJSONArray("items"))
            out += page; offset += limit
            if (page.size < limit) break
        }
        out.distinctBy { it.uri }
    }

    /** Buscar canciones para escogerlas en la lista. */
    suspend fun find(c: Context, query: String): List<SpTrack> = withContext(Dispatchers.IO) {
        lastError = null
        val r = api(c, "GET", "/search?q=${enc(query)}&type=track&limit=10") ?: return@withContext emptyList()
        if (r.code !in 200..299) { lastError = explain(r.code, r.body); return@withContext emptyList() }
        parseTracks(JSONObject(r.body).optJSONObject("tracks")?.optJSONArray("items"))
    }

    /** Canciones de una respuesta: vienen sueltas, o metidas en "track" o "item". Las que ya no existen se saltan. */
    internal fun parseTracks(items: org.json.JSONArray?): List<SpTrack> {
        if (items == null) return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }
            .mapNotNull { if (it.has("track") || it.has("item")) it.optJSONObject("track") ?: it.optJSONObject("item") else it }
            .filter { it.optString("uri").startsWith("spotify:track:") && it.optString("name").isNotBlank() }.map { toTrack(it) }
    }

    /** El error de Spotify en palabras. */
    internal fun explain(code: Int, body: String): String {
        val why = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault("")
        return when {
            code == 401 -> "Se venció la conexión con Spotify: vuelve a conectarlo"
            code == 403 && why.contains("regist", true) -> "Tu cuenta no está agregada en la app de Spotify (User Management)"
            code == 403 && why.contains("scope", true) -> "Faltan permisos: vuelve a conectar Spotify"
            code == 403 && (why.isBlank() || why.contains("premium", true)) -> "Spotify no dejó: se necesita Premium"
            code == 403 -> "Spotify no dejó: $why"
            code == 429 -> "Spotify pidió esperar un momento. Intenta en un minuto"
            code >= 500 -> "Spotify no está respondiendo. Intenta otra vez"
            else -> "Spotify respondió $code"
        }
    }

    /** Despierta a Spotify por detrás para que siga donde quedó. */
    fun resume(c: Context) = mediaButtonToSpotify(c)

    /** Toca una canción de una lista y siguen las demás. */
    suspend fun playList(c: Context, tracks: List<SpTrack>, index: Int, wake: () -> Unit): Boolean =
        playFromPanel(c, Panel("", null, tracks.drop(index).take(50)), 0, wake)

    suspend fun playContext(c: Context, uri: String, wake: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        lastError = null
        playBody(c, JSONObject().put("context_uri", uri), wake)
    }

    /** "Pon mi playlist de gimnasio": busca entre tus playlists la que más se parezca. */
    suspend fun playPlaylistNamed(c: Context, name: String, wake: () -> Unit): String? {
        val list = playlists(c)
        val q = words(name)
        val best = list.maxByOrNull { p -> overlap(q, words(p.name)) * 10 - (words(p.name).size - overlap(words(p.name), q)) } ?: return null
        if (overlap(q, words(best.name)) == 0) { lastError = "No encontré la playlist $name"; return null }
        return if (playContext(c, best.uri, wake)) best.name else null
    }

    /** Música por género o ánimo: busca una playlist pública y la pone. Devuelve su nombre. */
    suspend fun playMood(c: Context, query: String, wake: () -> Unit): String? = withContext(Dispatchers.IO) {
        lastError = null
        val r = api(c, "GET", "/search?q=${enc(query)}&type=playlist&limit=5") ?: return@withContext null
        if (r.code !in 200..299) { lastError = "Búsqueda ${r.code}"; return@withContext null }
        val items = JSONObject(r.body).optJSONObject("playlists")?.optJSONArray("items") ?: return@withContext null
        val pl = (0 until items.length()).mapNotNull { items.optJSONObject(it) }.firstOrNull() ?: run {
            lastError = "No encontré música de $query"; return@withContext null
        }
        if (playBody(c, JSONObject().put("context_uri", pl.getString("uri")), wake)) pl.optString("name") else null
    }
}
