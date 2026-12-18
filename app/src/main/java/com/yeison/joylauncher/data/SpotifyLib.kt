package com.yeison.joylauncher.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Todo Spotify dentro de la app: buscar, artistas con TODAS sus canciones, álbumes,
 * playlists, tus "Me gusta", lo reciente y los controles (aleatorio, repetir, corazón).
 */
object SpotifyLib {
    data class Track(
        val id: String, val name: String, val artist: String, val uri: String,
        val image: String?, val album: String = "", val durationMs: Long = 0, val explicit: Boolean = false,
    )
    data class Artist(val id: String, val name: String, val image: String?)
    data class Album(val id: String, val name: String, val image: String?, val year: String, val type: String, val uri: String, val artist: String = "")
    data class Playlist(val id: String, val name: String, val image: String?, val owner: String, val uri: String, val total: Int)
    data class SearchResult(val tracks: List<Track>, val artists: List<Artist>, val albums: List<Album>, val playlists: List<Playlist>)
    data class Player(
        val playing: Boolean, val shuffle: Boolean, val repeat: String,
        val trackId: String?, val trackUri: String?, val title: String, val artist: String, val image: String?,
        val progressMs: Long, val durationMs: Long,
    )

    /** Último error legible (para mostrar en pantalla). */
    @Volatile var lastError: String? = null
        private set

    private fun get(c: Context, path: String): JSONObject? {
        val r = Spotify.api(c, "GET", path) ?: run { lastError = "Sin conexión con Spotify"; return null }
        if (r.code == 401 || r.code == 403) { lastError = "Reconecta Spotify en Ajustes para ver esto"; return null }
        if (r.code !in 200..299) { lastError = "Spotify respondió ${r.code}"; return null }
        return runCatching { JSONObject(r.body) }.getOrNull()
    }

    private val maxLimit = HashMap<String, Int>()

    /**
     * Pide una página. Spotify cambió los máximos (en apps personales a veces solo deja 10):
     * si rechaza el tamaño, reintenta más pequeño y lo recuerda para la próxima.
     * [build] arma la ruta con (limit, offset).
     */
    private fun page(c: Context, key: String, offset: Int, build: (Int, Int) -> String): Pair<JSONObject?, Int> {
        var lim = maxLimit[key] ?: 50
        while (true) {
            val r = Spotify.api(c, "GET", build(lim, offset)) ?: run { lastError = "Sin conexión con Spotify"; return null to lim }
            if (r.code == 400 && lim > 10) { lim = if (lim > 20) 20 else 10; maxLimit[key] = lim; continue }
            if (r.code == 401 || r.code == 403) { lastError = "Reconecta Spotify en Ajustes para ver esto"; return null to lim }
            if (r.code == 429) { lastError = "Spotify pide esperar un momento"; return null to lim }
            if (r.code !in 200..299) { lastError = "Spotify respondió ${r.code}"; return null to lim }
            return runCatching { JSONObject(r.body) }.getOrNull() to lim
        }
    }

    private fun img(arr: JSONArray?, big: Boolean): String? {
        if (arr == null || arr.length() == 0) return null
        // Spotify las manda de grande a pequeña: para listas la pequeña, para portadas la grande
        val i = if (big) 0 else arr.length() - 1
        return arr.optJSONObject(i)?.optString("url")?.takeIf { it.isNotBlank() }
    }

    private fun track(t: JSONObject, albumImage: String? = null, albumName: String? = null): Track? {
        if (t.optBoolean("is_local")) return null
        val uri = t.optString("uri").takeIf { it.startsWith("spotify:track:") } ?: return null
        val alb = t.optJSONObject("album")
        val artists = t.optJSONArray("artists")
        val artist = (0 until (artists?.length() ?: 0)).mapNotNull { artists?.optJSONObject(it)?.optString("name") }.joinToString(", ")
        return Track(
            id = t.optString("id"), name = t.optString("name"), artist = artist, uri = uri,
            image = albumImage ?: img(alb?.optJSONArray("images"), false),
            album = albumName ?: alb?.optString("name").orEmpty(),
            durationMs = t.optLong("duration_ms"), explicit = t.optBoolean("explicit"),
        )
    }

    private fun artist(a: JSONObject) = Artist(a.optString("id"), a.optString("name"), img(a.optJSONArray("images"), false))
    private fun album(a: JSONObject): Album {
        val ar = a.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
        return Album(a.optString("id"), a.optString("name"), img(a.optJSONArray("images"), false),
            a.optString("release_date").take(4), a.optString("album_type"), a.optString("uri"), ar)
    }
    private fun playlist(p: JSONObject): Playlist {
        val total = p.optJSONObject("tracks")?.optInt("total") ?: p.optJSONObject("items")?.optInt("total") ?: 0
        return Playlist(p.optString("id"), p.optString("name"), img(p.optJSONArray("images"), true),
            p.optJSONObject("owner")?.optString("display_name").orEmpty(), p.optString("uri"), total)
    }
    private fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    // ---------------- Buscar ----------------

    suspend fun search(c: Context, q: String): SearchResult? = withContext(Dispatchers.IO) {
        val (j, _) = page(c, "search", 0) { l, o -> "/search?q=${Spotify.enc(q)}&type=track,artist,album,playlist&limit=${minOf(l, 10)}&offset=$o" }
        j ?: return@withContext null
        SearchResult(
            tracks = j.optJSONObject("tracks")?.optJSONArray("items").objs().mapNotNull { track(it) },
            artists = j.optJSONObject("artists")?.optJSONArray("items").objs().map { artist(it) }.take(10),
            albums = j.optJSONObject("albums")?.optJSONArray("items").objs().map { album(it) }.take(10),
            playlists = j.optJSONObject("playlists")?.optJSONArray("items").objs().map { playlist(it) }.take(10),
        )
    }

    // ---------------- Artista ----------------

    suspend fun artistInfo(c: Context, id: String): Artist? = withContext(Dispatchers.IO) {
        get(c, "/artists/$id")?.let { Artist(it.optString("id"), it.optString("name"), img(it.optJSONArray("images"), true)) }
    }

    suspend fun artistTop(c: Context, id: String, name: String): List<Track> = withContext(Dispatchers.IO) {
        // Primero lo oficial (si Spotify lo vuelve a abrir), si no, búsqueda por artista
        val r = Spotify.api(c, "GET", "/artists/$id/top-tracks?market=from_token")
        if (r != null && r.code == 200) {
            val t = runCatching { JSONObject(r.body).optJSONArray("tracks").objs().mapNotNull { track(it) } }.getOrDefault(emptyList())
            if (t.isNotEmpty()) return@withContext t
        }
        val out = ArrayList<Track>()
        val seen = HashSet<String>()
        for (offset in listOf(0, 10)) {
            val (j, _) = page(c, "search", offset) { l, o -> "/search?q=${Spotify.enc("artist:\"$name\"")}&type=track&limit=${minOf(l, 10)}&offset=$o" }
            val items = j?.optJSONObject("tracks")?.optJSONArray("items").objs()
            for (t in items) {
                val ids = t.optJSONArray("artists").objs().map { it.optString("id") }
                if (id !in ids) continue
                val tr = track(t) ?: continue
                if (seen.add(Actions.norm(tr.name.substringBefore(" - ").substringBefore(" (")))) out += tr
            }
            if (items.size < 10) break
        }
        out.take(10)
    }

    suspend fun artistAlbums(c: Context, id: String): List<Album> = withContext(Dispatchers.IO) {
        val out = ArrayList<Album>()
        var offset = 0
        while (offset < 400) {
            val (j, lim) = page(c, "artistAlbums", offset) { l, o -> "/artists/$id/albums?include_groups=album,single,compilation&market=from_token&limit=$l&offset=$o" }
            j ?: break
            val items = j.optJSONArray("items").objs()
            out += items.map { album(it) }
            if (items.size < lim || j.isNull("next")) break
            offset += items.size
        }
        out.distinctBy { it.id }.sortedByDescending { it.year }
    }

    /**
     * TODAS las canciones del artista: recorre su discografía álbum por álbum.
     * [onProgress] va entregando la lista mientras carga, para que veas canciones desde el principio.
     */
    suspend fun artistAllTracks(c: Context, id: String, onProgress: (List<Track>) -> Unit): List<Track> = withContext(Dispatchers.IO) {
        val albums = artistAlbums(c, id)
        val seen = HashSet<String>()
        val all = ArrayList<Track>()
        val lock = Any()
        val gate = Semaphore(4) // pocas a la vez: la pantalla y la conexión del carro son modestas
        fun addAll(tracks: List<Track>) = synchronized(lock) {
            for (t in tracks) {
                val key = Actions.norm(t.name.substringBefore(" - ").substringBefore(" (")).trim()
                if (seen.add(key)) all += t
            }
        }
        // Camino rápido: hasta 20 álbumes con sus canciones en una sola consulta
        var batchOk = true
        for (batch in albums.chunked(20)) {
            if (!batchOk) break
            val r = Spotify.api(c, "GET", "/albums?ids=${batch.joinToString(",") { it.id }}&market=from_token")
            if (r == null || r.code != 200) { batchOk = false; break }
            val arr = runCatching { JSONObject(r.body).optJSONArray("albums").objs() }.getOrDefault(emptyList())
            val got = ArrayList<Track>()
            for (a in arr) {
                val small = img(a.optJSONArray("images"), false)
                val name = a.optString("name")
                for (t in a.optJSONObject("tracks")?.optJSONArray("items").objs()) {
                    if (id !in t.optJSONArray("artists").objs().map { it.optString("id") }) continue
                    track(t, small, name)?.let { got += it }
                }
            }
            addAll(got)
            onProgress(all.toList())
        }
        if (batchOk) return@withContext all
        coroutineScope {
            albums.chunked(8).forEach { batch ->
                batch.map { alb ->
                    async {
                        gate.withPermit {
                            val tracks = ArrayList<Track>()
                            var offset = 0
                            while (offset < 200) {
                                val (j, lim) = page(c, "albumTracks", offset) { l, o -> "/albums/${alb.id}/tracks?limit=$l&offset=$o&market=from_token" }
                                j ?: break
                                val items = j.optJSONArray("items").objs()
                                for (t in items) {
                                    // Solo canciones donde el artista aparece
                                    val ids = t.optJSONArray("artists").objs().map { it.optString("id") }
                                    if (id !in ids) continue
                                    track(t, alb.image, alb.name)?.let { tracks += it }
                                }
                                if (items.size < lim) break
                                offset += items.size
                            }
                            alb to tracks
                        }
                    }
                }.awaitAll().forEach { (_, tracks) -> addAll(tracks) }
                onProgress(all.toList())
            }
        }
        all
    }

    // ---------------- Álbum y playlist ----------------

    suspend fun albumTracks(c: Context, id: String): Pair<Album?, List<Track>> = withContext(Dispatchers.IO) {
        val j = get(c, "/albums/$id?market=from_token") ?: return@withContext null to emptyList()
        val a = Album(j.optString("id"), j.optString("name"), img(j.optJSONArray("images"), true),
            j.optString("release_date").take(4), j.optString("album_type"), j.optString("uri"),
            j.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty())
        val small = img(j.optJSONArray("images"), false)
        val tracks = ArrayList(j.optJSONObject("tracks")?.optJSONArray("items").objs().mapNotNull { track(it, small, a.name) })
        val total = j.optJSONObject("tracks")?.optInt("total") ?: tracks.size
        var offset = tracks.size
        while (offset in 1 until total && offset < 300) {
            val (p, _) = page(c, "albumTracks", offset) { l, o -> "/albums/$id/tracks?limit=$l&offset=$o&market=from_token" }
            val items = p?.optJSONArray("items").objs()
            if (items.isEmpty()) break
            tracks += items.mapNotNull { track(it, small, a.name) }
            offset += items.size
        }
        a to tracks
    }

    suspend fun playlistTracks(c: Context, id: String, onProgress: (List<Track>) -> Unit = {}): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        for (path in listOf("items", "tracks")) {
            var offset = 0
            var ok = false
            while (offset < 2000) {
                val (j, lim) = page(c, "playlist_$path", offset) { l, o -> "/playlists/$id/$path?limit=$l&offset=$o&market=from_token" }
                j ?: break
                ok = true
                val items = j.optJSONArray("items").objs()
                out += items.mapNotNull { (it.optJSONObject("item") ?: it.optJSONObject("track"))?.let { t -> track(t) } }
                onProgress(out.toList())
                if (items.size < lim) break
                offset += items.size
            }
            if (ok) break
        }
        out
    }

    // ---------------- Tu biblioteca ----------------

    suspend fun myPlaylists(c: Context): List<Playlist> = withContext(Dispatchers.IO) {
        val out = ArrayList<Playlist>()
        var offset = 0
        while (offset < 400) {
            val (j, lim) = page(c, "myPlaylists", offset) { l, o -> "/me/playlists?limit=$l&offset=$o" }
            j ?: break
            val items = j.optJSONArray("items").objs()
            out += items.map { playlist(it) }
            if (items.size < lim) break
            offset += items.size
        }
        out
    }

    suspend fun liked(c: Context, onProgress: (List<Track>) -> Unit = {}): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        var offset = 0
        while (offset < 3000) {
            val (j, lim) = page(c, "liked", offset) { l, o -> "/me/tracks?limit=$l&offset=$o&market=from_token" }
            j ?: break
            val items = j.optJSONArray("items").objs()
            out += items.mapNotNull { (it.optJSONObject("track") ?: it.optJSONObject("item"))?.let { t -> track(t) } }
            onProgress(out.toList())
            if (items.size < lim) break
            offset += items.size
        }
        out
    }

    suspend fun recent(c: Context): List<Track> = withContext(Dispatchers.IO) {
        page(c, "recent", 0) { l, _ -> "/me/player/recently-played?limit=$l" }.first?.optJSONArray("items").objs()
            .mapNotNull { it.optJSONObject("track")?.let { t -> track(t) } }
            .distinctBy { it.id }
    }

    suspend fun topArtists(c: Context): List<Artist> = withContext(Dispatchers.IO) {
        page(c, "topArtists", 0) { l, _ -> "/me/top/artists?limit=${minOf(l, 20)}&time_range=medium_term" }.first?.optJSONArray("items").objs().map { artist(it) }
    }

    suspend fun savedAlbums(c: Context): List<Album> = withContext(Dispatchers.IO) {
        page(c, "savedAlbums", 0) { l, _ -> "/me/albums?limit=$l&market=from_token" }.first?.optJSONArray("items").objs().mapNotNull { (it.optJSONObject("album") ?: it.optJSONObject("item"))?.let { a -> album(a) } }
    }

    // ---------------- Reproducir y controles ----------------

    /** Pone una lista de canciones empezando por [index] (lo que sigue queda en cola). */
    suspend fun playTracks(c: Context, tracks: List<Track>, index: Int, wake: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext false
        val from = index.coerceIn(0, tracks.size - 1)
        // Spotify acepta listas grandes, pero en una pantalla lenta mejor una ventana razonable
        val window = tracks.drop(from).take(300)
        val uris = JSONArray().also { a -> window.forEach { a.put(it.uri) } }
        Spotify.playBody(c, JSONObject().put("uris", uris), wake)
    }

    /** Pone un álbum o playlist desde una canción, para que siga el orden del álbum/playlist. */
    suspend fun playContext(c: Context, contextUri: String, trackUri: String?, wake: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject().put("context_uri", contextUri)
        if (trackUri != null) body.put("offset", JSONObject().put("uri", trackUri))
        Spotify.playBody(c, body, wake)
    }

    suspend fun player(c: Context): Player? = withContext(Dispatchers.IO) {
        val r = Spotify.api(c, "GET", "/me/player?market=from_token") ?: return@withContext null
        if (r.code != 200 || r.body.isBlank()) return@withContext null
        val j = runCatching { JSONObject(r.body) }.getOrNull() ?: return@withContext null
        val item = j.optJSONObject("item")
        Player(
            playing = j.optBoolean("is_playing"),
            shuffle = j.optBoolean("shuffle_state"),
            repeat = j.optString("repeat_state", "off"),
            trackId = item?.optString("id"),
            trackUri = item?.optString("uri"),
            title = item?.optString("name").orEmpty(),
            artist = item?.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty(),
            image = img(item?.optJSONObject("album")?.optJSONArray("images"), false),
            progressMs = j.optLong("progress_ms"),
            durationMs = item?.optLong("duration_ms") ?: 0L,
        )
    }

    suspend fun setShuffle(c: Context, on: Boolean) = withContext(Dispatchers.IO) {
        Spotify.api(c, "PUT", "/me/player/shuffle?state=$on")?.code in 200..299
    }

    /** off → context (toda la lista) → track (esta canción) → off */
    suspend fun setRepeat(c: Context, mode: String) = withContext(Dispatchers.IO) {
        Spotify.api(c, "PUT", "/me/player/repeat?state=$mode")?.code in 200..299
    }

    suspend fun addToQueue(c: Context, uri: String) = withContext(Dispatchers.IO) {
        Spotify.api(c, "POST", "/me/player/queue?uri=${Spotify.enc(uri)}", "")?.code in 200..299
    }

    suspend fun isLiked(c: Context, id: String): Boolean = withContext(Dispatchers.IO) {
        val uri = Spotify.enc("spotify:track:$id")
        val r = Spotify.api(c, "GET", "/me/library/contains?uris=$uri")?.takeIf { it.code == 200 }
            ?: Spotify.api(c, "GET", "/me/tracks/contains?ids=$id")
        r != null && r.code == 200 && r.body.trim().startsWith("[true")
    }

    suspend fun setLiked(c: Context, id: String, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        val uri = Spotify.enc("spotify:track:$id")
        val method = if (like) "PUT" else "DELETE"
        val body = if (like) "" else null
        val r = Spotify.api(c, method, "/me/library?uris=$uri", body)
        if (r != null && r.code in 200..299) return@withContext true
        val old = Spotify.api(c, method, "/me/tracks?ids=$id", body)
        old != null && old.code in 200..299
    }
}
