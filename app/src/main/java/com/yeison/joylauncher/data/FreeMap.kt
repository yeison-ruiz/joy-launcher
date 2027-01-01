package com.yeison.joylauncher.data

import android.content.Context
import com.yeison.joylauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** El mapa libre (OpenStreetMap servido por OpenFreeMap): sin clave, sin cuenta y sin tope de usuarios. */
object FreeMap {
    const val CATALOG = "https://tiles.openfreemap.org/planet"
    const val CREDITS = "OpenFreeMap © OpenMapTiles © OpenStreetMap"
    private const val AGE = 30L * 24 * 3600_000

    private fun sp(c: Context) = c.getSharedPreferences("joy_map", Context.MODE_PRIVATE)
    private var usable: Boolean? = null

    /**
     * ¿Se puede usar aquí? Si el motor no carga, o si cerró la app dos veces seguidas al abrir, Joy usa el mapa de Google
     * en esta versión: nunca se queda sin mapa.
     */
    fun available(c: Context): Boolean = usable ?: run {
        val broken = sp(c).getInt("bad_version", 0) == BuildConfig.VERSION_CODE && sp(c).getInt("opening", 0) >= 2
        (!broken && runCatching { System.loadLibrary("maplibre") }.isSuccess).also { usable = it }
    }
    /** El mapa va a abrir. Si la app se cierra antes de [opened], la próxima vez se sabe. */
    fun opening(c: Context) {
        val n = if (sp(c).getInt("bad_version", 0) == BuildConfig.VERSION_CODE) sp(c).getInt("opening", 0) else 0
        sp(c).edit().putInt("bad_version", BuildConfig.VERSION_CODE).putInt("opening", n + 1).commit()
    }
    fun opened(c: Context) { sp(c).edit().putInt("opening", 0).commit() }

    fun savedTiles(c: Context): String? = sp(c).getString("tiles", null)

    /** De dónde salen las calles. Guardada la dirección, el mapa abre aunque no haya internet. */
    fun source(tiles: String?): String = JSONObject().put("type", "vector").apply {
        if (tiles == null) put("url", CATALOG) else put("tiles", org.json.JSONArray().put(tiles)).put("minzoom", 0).put("maxzoom", 14)
    }.toString()

    fun style(c: Context, day: Boolean): String =
        fill(c.assets.open(if (day) "mapa/dia.json" else "mapa/noche.json").bufferedReader().use { it.readText() }, savedTiles(c))
    fun fill(json: String, tiles: String?) = json.replace("\"__CALLES__\"", source(tiles))

    fun parseTiles(catalog: String): String? = runCatching { JSONObject(catalog).getJSONArray("tiles").getString(0) }.getOrNull()
        ?.takeIf { it.startsWith("https://") && it.contains("{z}") && it.contains("{x}") && it.contains("{y}") }

    /**
     * El mapa se actualiza cada semana en otra dirección. Joy se queda con una mientras sirva (para no volver a bajar lo guardado)
     * y la renueva cada mes o si la quitaron. @return true si cambió y hay que recargar el mapa ya mismo.
     */
    suspend fun refresh(c: Context, home: Boolean = false, now: Long = System.currentTimeMillis()): Boolean = withContext(Dispatchers.IO) {
        val saved = savedTiles(c)
        val gone = saved != null && code(saved.replace("{z}", "0").replace("{x}", "0").replace("{y}", "0")).let { it == 404 || it == 410 }
        if (saved != null && !gone && now - sp(c).getLong("tiles_at", 0) < AGE) return@withContext false
        val fresh = runCatching { get(CATALOG) }.getOrNull()?.let { parseTiles(it) } ?: return@withContext false
        // Con los departamentos guardados y andando por ellos, el mapa viejo sirve mientras baja el nuevo
        if (home && saved != null && fresh != saved && OfflineMaps.placesSaved(c)) { sp(c).edit().putString("tiles_next", fresh).commit(); return@withContext false }
        sp(c).edit().remove("tiles_next").putString("tiles", fresh).putLong("tiles_at", now).commit()
        gone && fresh != saved
    }

    private fun open(u: String) = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 10000; setRequestProperty("User-Agent", "JoyLauncher/1.0") }
    private fun get(u: String): String? { val h = open(u); return try { if (h.responseCode == 200) h.inputStream.bufferedReader().use { it.readText() } else null } finally { h.disconnect() } }
    private fun code(u: String): Int = runCatching { val h = open(u); try { h.responseCode } finally { h.disconnect() } }.getOrDefault(-1)
}
