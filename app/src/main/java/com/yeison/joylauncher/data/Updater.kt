package com.yeison.joylauncher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.yeison.joylauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Busca versiones nuevas en GitHub, las descarga y abre el instalador con un toque. */
object Updater {
    data class Release(val number: Int, val tag: String, val apkUrl: String)
    data class State(val available: Release? = null, val downloading: Boolean = false, val percent: Int = 0, val error: String? = null)

    private const val API = "https://api.github.com/repos/yeison-ruiz/joy-launcher/releases/latest"
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private const val REPO = "https://github.com/yeison-ruiz/joy-launcher"

    /** Número de la última versión publicada, sin usar la API (que en datos móviles se bloquea por límite). */
    private fun latestFromWeb(): Release? {
        val conn = URL("$REPO/releases/latest").openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.requestMethod = "HEAD"
        conn.connectTimeout = 8000; conn.readTimeout = 10000
        conn.setRequestProperty("User-Agent", "JoyLauncher")
        val loc = conn.getHeaderField("Location") ?: return null   // …/releases/tag/v1.63
        val tag = loc.substringAfterLast("/tag/", "").takeIf { it.isNotBlank() } ?: return null
        val num = tag.substringAfterLast('.').toIntOrNull() ?: return null
        return Release(num, tag, "$REPO/releases/download/$tag/JoyLauncher-$tag.apk")
    }

    private fun latestFromApi(): Release? {
        val conn = URL(API).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000; conn.readTimeout = 10000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "JoyLauncher")
        if (conn.responseCode != 200) return null
        val j = JSONObject(conn.inputStream.bufferedReader().readText())
        val tag = j.optString("tag_name")
        val num = tag.substringAfterLast('.').toIntOrNull() ?: return null
        val assets = j.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url") ?: return null
        return Release(num, tag, apk)
    }

    /** Revisa si hay versión nueva (como mucho cada 3 horas salvo que se fuerce). */
    suspend fun check(c: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val prefs = Prefs(c)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.lastUpdateCheck < 3 * 3600_000L) return@withContext
        if (force) _state.value = State(error = "Buscando actualización…")
        val rel = runCatching { latestFromWeb() }.getOrNull() ?: runCatching { latestFromApi() }.getOrNull()
        if (rel == null) {
            // Sin respuesta: no marcamos la hora, así vuelve a intentar pronto
            if (force) _state.value = State(error = "No pude revisar: revisa el internet e intenta otra vez")
            return@withContext
        }
        prefs.lastUpdateCheck = now
        _state.value = when {
            rel.number > BuildConfig.VERSION_CODE -> State(available = rel)
            force -> State(error = "Ya tienes la última versión (${BuildConfig.VERSION_NAME})")
            else -> _state.value
        }
    }

    fun dismissMessage() { if (_state.value.available == null) _state.value = State() }

    /** Descarga el APK y abre el instalador de Android. */
    suspend fun install(c: Context) {
        val rel = _state.value.available ?: return
        if (Build.VERSION.SDK_INT >= 26 && !c.packageManager.canRequestPackageInstalls()) {
            // Primera vez: Android pide permitir "instalar apps desconocidas" para Joy Launcher
            runCatching {
                c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            _state.value = _state.value.copy(error = "Activa “Permitir de esta fuente”, vuelve y toca Actualizar otra vez")
            return
        }
        _state.value = _state.value.copy(downloading = true, percent = 0, error = null)
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(c.cacheDir, "updates").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val out = File(dir, "joy-${rel.number}.apk")
                var url = URL(rel.apkUrl)
                var conn: HttpURLConnection
                var hops = 0
                while (true) {
                    conn = url.openConnection() as HttpURLConnection
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = 10000; conn.readTimeout = 20000
                    val code = conn.responseCode
                    if (code in 300..399 && hops++ < 5) { url = URL(conn.getHeaderField("Location")); continue }
                    if (code != 200) error("HTTP $code")
                    break
                }
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            o.write(buf, 0, n); done += n
                            if (total > 0) _state.value = _state.value.copy(percent = (done * 100 / total).toInt())
                        }
                    }
                }
                out
            }.getOrNull()
        }
        if (file == null) { _state.value = _state.value.copy(downloading = false, error = "No se pudo descargar. Intenta otra vez"); return }
        _state.value = _state.value.copy(downloading = false, percent = 100)
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", file)
        runCatching {
            c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { _state.value = _state.value.copy(error = "No se pudo abrir el instalador") }
    }
}
