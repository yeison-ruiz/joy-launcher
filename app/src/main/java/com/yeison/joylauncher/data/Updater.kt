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

    private fun releaseFromTag(tag: String): Release? {
        val num = tag.substringAfterLast('.').toIntOrNull() ?: return null
        return Release(num, tag, "$REPO/releases/download/$tag/JoyLauncher-$tag.apk")
    }

    private fun open(url: String, follow: Boolean): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = follow
        conn.connectTimeout = 12000; conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) JoyLauncher")
        return conn
    }

    /** 1) La página "última versión" redirige a …/tag/v1.N (sin límite de consultas). */
    private fun viaRedirect(): Release? {
        val conn = open("$REPO/releases/latest", follow = false)
        val code = conn.responseCode
        val loc = conn.getHeaderField("Location")
        conn.disconnect()
        val tag = loc?.substringAfterLast("/tag/", "")?.takeIf { it.isNotBlank() }
            ?: error("web $code")
        return releaseFromTag(tag)
    }

    /** 2) Igual, pero dejando que Android siga la redirección y mirando a dónde llegó. */
    private fun viaFollow(): Release? {
        val conn = open("$REPO/releases/latest", follow = true)
        val code = conn.responseCode
        val finalUrl = conn.url.toString()
        conn.disconnect()
        val tag = finalUrl.substringAfterLast("/tag/", "").takeIf { it.isNotBlank() } ?: error("web2 $code")
        return releaseFromTag(tag)
    }

    /** 3) La API de GitHub (tiene límite de 60 por hora en datos móviles). */
    private fun viaApi(): Release? {
        val conn = open(API, follow = true)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        val code = conn.responseCode
        if (code != 200) error("api $code")
        val j = JSONObject(conn.inputStream.bufferedReader().readText())
        val tag = j.optString("tag_name")
        val num = tag.substringAfterLast('.').toIntOrNull() ?: error("api sin versión")
        val assets = j.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url")
        return Release(num, tag, apk ?: "$REPO/releases/download/$tag/JoyLauncher-$tag.apk")
    }

    private fun why(e: Throwable): String = when (e) {
        is java.net.UnknownHostException -> "no encuentra github.com (DNS)"
        is javax.net.ssl.SSLException -> "conexión segura falló (revisa la fecha y hora de la pantalla)"
        is java.net.SocketTimeoutException -> "GitHub tardó demasiado"
        else -> e.message ?: e.javaClass.simpleName
    }

    /** Revisa si hay versión nueva (como mucho cada 3 horas salvo que se fuerce). */
    suspend fun check(c: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val prefs = Prefs(c)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.lastUpdateCheck < 3 * 3600_000L) return@withContext
        if (force) _state.value = State(error = "Buscando actualización…")
        val errors = ArrayList<String>()
        var rel: Release? = null
        for (way in listOf(::viaRedirect, ::viaFollow, ::viaApi)) {
            rel = runCatching { way() }.onFailure { errors += why(it) }.getOrNull()
            if (rel != null) break
        }
        if (rel == null) {
            // Sin respuesta: no marcamos la hora, así vuelve a intentar pronto. Mostramos el motivo real.
            if (force) _state.value = State(error = "No pude revisar: " + errors.distinct().joinToString(" · "))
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
