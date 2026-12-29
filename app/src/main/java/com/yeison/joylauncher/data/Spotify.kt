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

    /** Para las pruebas: un Spotify de mentiras y un oído de mentiras. */
    internal var fake: ((String, String) -> Resp)? = null
    internal var ear: (Context) -> Boolean = { (it.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).isMusicActive }
    internal var pace = 1.0          // las pruebas lo aceleran
    private suspend fun rest(ms: Long) = delay((ms * pace).toLong())

    internal class Resp(val code: Int, val body: String)

    internal fun api(c: Context, method: String, path: String, json: String? = null): Resp? {
        fake?.let { return it(method, path) }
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

    internal data class Device(val id: String, val name: String, val type: String, val active: Boolean)

    /**
     * En qué orden probar para que suene AQUÍ: primero el que ya se comprobó, después el que se llama como esta pantalla,
     * después los que podrían ser ella. Computadores, televisores y parlantes nunca: la canción sonaría en otro lado.
     */
    internal fun order(all: List<Device>, names: Set<String>, saved: String?): List<Device> {
        val could = setOf("smartphone", "tablet", "automobile", "unknown", "castvideo_android", "")
        return all.filter { it.id == saved || norm(it.name) in names || it.type.lowercase() in could }
            .sortedWith(compareByDescending<Device> { it.id == saved }.thenByDescending { norm(it.name) in names }.thenByDescending { it.type.lowercase() == "automobile" }.thenByDescending { it.active })
    }

    private fun myNames(c: Context): Set<String> = listOfNotNull(
        runCatching { android.provider.Settings.Global.getString(c.contentResolver, "device_name") }.getOrNull(),
        runCatching { android.provider.Settings.Secure.getString(c.contentResolver, "bluetooth_name") }.getOrNull(),
        Build.MODEL, "${Build.MANUFACTURER} ${Build.MODEL}"
    ).map { norm(it) }.filter { it.isNotBlank() }.toSet()

    private fun devices(c: Context): List<Device> {
        val r = api(c, "GET", "/me/player/devices") ?: return emptyList()
        if (r.code !in 200..299) { step("equipos ${r.code}"); if (r.code in listOf(401, 403, 429)) lastError = explain(r.code, r.body); return emptyList() }
        val a = JSONObject(r.body).optJSONArray("devices") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { !it.optBoolean("is_restricted") && !it.isNull("id") && it.optString("id").isNotBlank() }
            .map { Device(it.getString("id"), it.optString("name"), it.optString("type"), it.optBoolean("is_active")) }
    }

    /** Qué se hizo la última vez que pediste una canción (para saber qué falló). */
    var trace = ""; private set
    private fun step(t: String) { trace = if (trace.isEmpty()) t else "$trace · $t" }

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

    // ---- Tener a Spotify despierto sin abrir su pantalla ----
    private var link: android.content.ServiceConnection? = null

    /** Mientras la música está abierta, Joy se queda agarrado del servicio de Spotify: así Android no lo cierra ni toca abrirlo. */
    fun hold(c: Context) {
        if (link != null) return
        runCatching {
            val find = Intent("android.media.browse.MediaBrowserService").setPackage(SPOTIFY_PKG)
            val svc = c.packageManager.queryIntentServices(find, 0).firstOrNull()?.serviceInfo ?: return
            val l = object : android.content.ServiceConnection {
                override fun onServiceConnected(n: android.content.ComponentName?, b: android.os.IBinder?) {}
                override fun onServiceDisconnected(n: android.content.ComponentName?) {}
            }
            if (c.applicationContext.bindService(find.setComponent(android.content.ComponentName(svc.packageName, svc.name)), l, Context.BIND_AUTO_CREATE)) link = l
            else c.applicationContext.unbindService(l)
        }
    }

    fun release(c: Context) { link?.let { l -> runCatching { c.applicationContext.unbindService(l) } }; link = null }

    /** El control de Spotify en esta pantalla (necesita el permiso de música). */
    private fun session(c: Context): android.media.session.MediaController? = runCatching {
        (c.getSystemService(Context.MEDIA_SESSION_SERVICE) as android.media.session.MediaSessionManager)
            .getActiveSessions(android.content.ComponentName(c, com.yeison.joylauncher.media.MediaListenerService::class.java)).firstOrNull { it.packageName == SPOTIFY_PKG }
    }.getOrNull()

    /** Cuándo se abrió la pantalla de Spotify por última vez. Una por salida: sacarte del mapa en cada canción no va. */
    internal var openedAt = 0L
    private const val OPEN_AGAIN_MS = 3 * 3_600_000L

    /** Vuelve a Joy Launcher (al mapa) después de abrir Spotify un momento. */
    private fun backToJoy(c: Context) {
        val i = Intent(c, com.yeison.joylauncher.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { c.startActivity(i) }
    }

    /** Abre la canción o la lista en la app de Spotify. */
    fun openApp(c: Context, uri: String): Boolean = runCatching {
        c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(SPOTIFY_PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Intent.EXTRA_REFERRER, Uri.parse("android-app://${c.packageName}")))
    }.isSuccess

    fun installed(c: Context) = runCatching { c.packageManager.getPackageInfo(SPOTIFY_PKG, 0) }.isSuccess

    private enum class Out { SOUNDS, ELSEWHERE, NO }

    /** Pone [body] en un equipo y se queda oyendo si de verdad suena en esta pantalla. */
    private suspend fun attempt(c: Context, d: Device, body: JSONObject, sure: Boolean): Out {
        val before = ear(c)
        step("a ${d.name.ifBlank { "sin nombre" }} (${d.type})")
        var r = api(c, "PUT", "/me/player/play?device_id=${enc(d.id)}", body.toString())
        var tries = 0
        // 404 = no está activo. 5xx = dormido, no contestó a tiempo. Se le pasa la reproducción y se intenta otra vez
        while (r != null && (r.code == 404 || r.code in 500..599) && tries < 2) {
            tries++; step("${r.code}")
            api(c, "PUT", "/me/player", JSONObject().put("device_ids", org.json.JSONArray().put(d.id)).put("play", false).toString())
            rest(900L * tries + 500)
            r = api(c, "PUT", "/me/player/play?device_id=${enc(d.id)}", body.toString())
        }
        if (r == null) { step("sin conexión"); lastError = lastError ?: "Sin conexión con Spotify"; return Out.NO }
        if (r.code !in 200..299) { step("${r.code}"); lastError = if (r.code == 404) "Spotify no encontró el reproductor de esta pantalla" else explain(r.code, r.body); return Out.NO }
        fun there(): Boolean {
            val st = api(c, "GET", "/me/player") ?: return false
            return st.code == 200 && runCatching { JSONObject(st.body).let { it.optBoolean("is_playing") && it.optJSONObject("device")?.optString("id") == d.id } }.getOrDefault(false)
        }
        if (before && sure) { rest(300); step("cambió"); return Out.SOUNDS }     // es esta pantalla, ya sonaba y Spotify aceptó: no hay nada que dudar
        if (before) {
            // Si la canción se fue para otro equipo, aquí se calla; si sigue sonando, es aquí
            for (n in 1..5) { rest(700); if (!ear(c)) break; if (n >= 3 && there()) { step("suena"); return Out.SOUNDS } }
        } else for (n in 1..(if (sure) 40 else 24)) { rest(300); if (ear(c)) { step("suena"); return Out.SOUNDS } }
        val there = there()
        if (there && sure) { step("suena según Spotify"); return Out.SOUNDS }
        step(if (there) "suena en otro equipo" else "quedó en silencio")
        // Se había ido para otro lado: allá se calla
        if (there) { api(c, "PUT", "/me/player/pause?device_id=${enc(d.id)}"); return Out.ELSEWHERE }
        return Out.NO
    }

    /**
     * Pone algo aquí. Va de lo más discreto a lo más fuerte: 1) mandarlo al Spotify de esta pantalla; 2) despertarlo por detrás;
     * 3) abrir Spotify unos segundos y volver. Solo dice que sí cuando de verdad suena.
     */
    internal suspend fun playBody(c: Context, body: JSONObject, wake: () -> Unit): Boolean {
        trace = ""
        if (!installed(c)) { lastError = "Instala Spotify en esta pantalla y entra con tu cuenta"; return false }
        val prefs = sp(c); val names = myNames(c); val wrong = HashSet<String>()     // equipos que resultaron no ser este
        val uri = body.optString("context_uri").ifBlank { body.optJSONArray("uris")?.optString(0).orEmpty() }
        fun fatal() = lastError?.let { "Premium" in it || "conectar" in it || "User Management" in it || "esperar" in it } == true
        suspend fun round(): Boolean {
            val saved = prefs.getString("device", null)
            for (d in order(devices(c), names, saved).filter { it.id !in wrong }.take(3)) {
                val out = attempt(c, d, body, d.id == saved || norm(d.name) in names)
                if (out == Out.SOUNDS) { prefs.edit().putString("device", d.id).apply(); lastError = null; return true }
                if (out == Out.ELSEWHERE) { wrong += d.id; if (d.id == saved) prefs.edit().remove("device").apply() }
                if (fatal()) return false
            }
            return false
        }
        if (round()) return true
        if (fatal()) return false
        step("despertando")
        withContext(Dispatchers.Main) { hold(c); session(c)?.transportControls?.play() ?: run { wake(); mediaButtonToSpotify(c) } }
        for (n in 1..4) { rest(1000); if (round()) return true; if (fatal()) return false }
        // Con el permiso de música se le puede pedir directo, sin pasar por internet
        session(c)?.let { m ->
            step("directo")
            withContext(Dispatchers.Main) { runCatching { m.transportControls.playFromUri(Uri.parse(uri), null) } }
            for (n in 1..16) { rest(300); if (ear(c)) { step("suena"); lastError = null; return true } }
        }
        val clock = android.os.SystemClock.elapsedRealtime()
        if (openedAt > 0 && clock - openedAt < OPEN_AGAIN_MS) { lastError = "Spotify se durmió en esta pantalla. Ábrelo una vez y vuelve"; return false }
        openedAt = clock.coerceAtLeast(1)
        step("abriendo Spotify")
        wrong.clear()
        val opened = withContext(Dispatchers.Main) {
            runCatching { android.widget.Toast.makeText(c, "Despertando Spotify, ya vuelvo al mapa…", android.widget.Toast.LENGTH_LONG).show() }
            openApp(c, uri)
        }
        if (!opened) { lastError = "No pude abrir Spotify"; return false }
        var ok = false
        for (n in 1..7) { rest(900); if (round()) { ok = true; break }; if (fatal()) break }
        if (!ok && ear(c)) { ok = true; step("suena") }
        withContext(Dispatchers.Main) { backToJoy(c) }
        if (!ok && lastError == null) lastError = "Spotify no apareció en esta pantalla. Ábrelo y revisa que estés con la misma cuenta"
        return ok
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

    /** Algo que se abre para ver sus canciones. */
    enum class Kind { PLAYLIST, ALBUM, LIKED }
    data class Source(val kind: Kind, val name: String, val uri: String, val image: String?, val detail: String = "") { val id get() = uri.substringAfterLast(':') }
    val LIKED = Source(Kind.LIKED, "Me gusta", "joy:liked", null)
    fun SpPlaylist.source() = Source(Kind.PLAYLIST, name, uri, image)

    /** Lo que va cargado de una lista. [next] es desde dónde seguir, o null si ya están todas. */
    data class Songs(val list: List<SpTrack>, val next: Int?, val total: Int, val at: Long = 0L)

    /** Lo que ya se trajo, para no volver a pedirlo cada vez que abres la música. */
    class Library {
        var playlists: List<SpPlaylist>? = null
        private val pages = object : LinkedHashMap<String, Songs>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Songs>?) = size > 12 }
        fun songs(uri: String, now: Long = System.currentTimeMillis()): Songs? = pages[uri]?.takeIf { now - it.at < 15 * 60_000L }
        fun keep(uri: String, s: Songs, now: Long = System.currentTimeMillis()) { pages[uri] = s.copy(at = now) }
        fun clear() { playlists = null; pages.clear() }
    }
    val library = Library()

    private fun path(s: Source, old: Boolean) = when (s.kind) {
        Kind.LIKED -> "/me/tracks"
        Kind.ALBUM -> "/albums/${s.id}/tracks"
        // Spotify le cambió el nombre en 2026; el viejo queda de respaldo
        Kind.PLAYLIST -> "/playlists/${s.id}/" + if (old) "tracks" else "items"
    }

    /** El siguiente pedazo de canciones de una playlist, un álbum o tus Me gusta. null = no se pudo (ver [lastError]). */
    suspend fun songs(c: Context, s: Source, have: Songs? = null): Songs? = withContext(Dispatchers.IO) {
        lastError = null
        val from = if (have == null) 0 else have.next ?: return@withContext have
        var limit = 50; var old = false
        var r = api(c, "GET", "${path(s, old)}?limit=$limit&offset=$from") ?: return@withContext null
        if (r.code == 400) { limit = 10; r = api(c, "GET", "${path(s, old)}?limit=$limit&offset=$from") ?: return@withContext null }
        if (s.kind == Kind.PLAYLIST && r.code in listOf(403, 404)) { old = true; r = api(c, "GET", "${path(s, old)}?limit=$limit&offset=$from") ?: return@withContext null }
        if (r.code !in 200..299) {
            lastError = if (s.kind == Kind.PLAYLIST && r.code in listOf(403, 404)) "Spotify no deja ver las canciones de esta playlist, pero sí ponerla: toca play" else explain(r.code, r.body)
            return@withContext null
        }
        merge(have, r.body, from, limit, s.image)
    }

    internal fun merge(have: Songs?, body: String, from: Int, limit: Int, image: String?): Songs {
        val j = JSONObject(body); val items = j.optJSONArray("items")
        // Las canciones de un álbum no traen carátula: es la del álbum
        val new = parseTracks(items).map { if (it.image == null) it.copy(image = image) else it }
        val total = j.optInt("total", from + (items?.length() ?: 0))
        val end = from + limit
        return Songs((have?.list.orEmpty() + new).distinctBy { it.uri }, if (end < total && (items?.length() ?: 0) > 0) end else null, total)
    }

    class Results(val songs: List<SpTrack>, val sources: List<Source>)

    /** Busca canciones, álbumes y playlists. */
    suspend fun find(c: Context, query: String): Results? = withContext(Dispatchers.IO) {
        lastError = null
        var r = api(c, "GET", "/search?q=${enc(query)}&type=track,album,playlist&limit=10") ?: return@withContext null
        if (r.code == 400 || r.code == 403) r = api(c, "GET", "/search?q=${enc(query)}&type=track&limit=10") ?: return@withContext null
        if (r.code !in 200..299) { lastError = explain(r.code, r.body); return@withContext null }
        parseResults(r.body)
    }

    internal fun parseResults(body: String): Results {
        val j = JSONObject(body)
        fun list(key: String, kind: Kind): List<Source> {
            val a = j.optJSONObject(key)?.optJSONArray("items") ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("uri").isNotBlank() && it.optString("name").isNotBlank() }.map { o ->
                val by = o.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
                Source(kind, o.getString("name"), o.getString("uri"), o.optJSONArray("images")?.optJSONObject(0)?.optString("url"), if (kind == Kind.ALBUM) "Álbum" + (if (by.isNotBlank()) " · $by" else "") else "Playlist")
            }
        }
        val al = list("albums", Kind.ALBUM); val pl = list("playlists", Kind.PLAYLIST)
        // Intercalados: ni todos los álbumes primero ni todas las playlists
        val mixed = (0 until maxOf(al.size, pl.size)).flatMap { listOfNotNull(al.getOrNull(it), pl.getOrNull(it)) }.take(12)
        return Results(parseTracks(j.optJSONObject("tracks")?.optJSONArray("items")), mixed)
    }

    /**
     * Pone una lista. [track] es la canción que tocaste (null = desde el comienzo). Suena la lista entera en Spotify,
     * no solo lo que se alcanzó a cargar aquí. [shuffle]: true/false la mezcla o no; null la deja como estaba.
     */
    suspend fun playSource(c: Context, s: Source, loaded: List<SpTrack>, track: SpTrack?, shuffle: Boolean?, wake: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        lastError = null
        val first = track ?: if (shuffle == true) loaded.randomOrNull() else null
        val body = if (s.kind == Kind.LIKED) {
            // "Me gusta" no se puede poner como lista: van las canciones
            val l = if (shuffle == true) loaded.shuffled() else loaded.drop(loaded.indexOf(track).coerceAtLeast(0))
            if (l.isEmpty()) { lastError = "Todavía no han cargado tus Me gusta"; return@withContext false }
            JSONObject().put("uris", org.json.JSONArray().also { a -> l.take(80).forEach { a.put(it.uri) } })
        } else JSONObject().put("context_uri", s.uri).also { if (first != null) it.put("offset", JSONObject().put("uri", first.uri)) }
        val ok = playBody(c, body, wake)
        if (ok && shuffle != null) { rest(400); api(c, "PUT", "/me/player/shuffle?state=${shuffle && s.kind != Kind.LIKED}" + (sp(c).getString("device", null)?.let { "&device_id=${enc(it)}" } ?: "")) }
        ok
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
