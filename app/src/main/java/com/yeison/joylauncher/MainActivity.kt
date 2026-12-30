package com.yeison.joylauncher

import android.Manifest
import kotlinx.coroutines.launch
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import com.yeison.joylauncher.data.LocationHub
import com.yeison.joylauncher.media.MediaHub
import com.yeison.joylauncher.ui.HomeScreen

class MainActivity : ComponentActivity() {

    lateinit var media: MediaHub
    lateinit var location: LocationHub

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()
        media = MediaHub(applicationContext)
        location = LocationHub(applicationContext)
        com.yeison.joylauncher.data.CrashLog.install(applicationContext)
        com.yeison.joylauncher.data.Features.start(applicationContext, com.yeison.joylauncher.BuildConfig.VERSION_CODE)
        // Si la app se cerró con la música bajada (mientras hablaba el asistente), devolvemos el volumen
        com.yeison.joylauncher.data.MusicDuck.restoreAfterCrash(applicationContext)
        // Pantalla de poca memoria: modo liviano
        com.yeison.joylauncher.data.Perf.applyDefaults(applicationContext)
        com.yeison.joylauncher.data.Spotify.init(applicationContext)
        handleSpotify(intent)
        // Abierta de cero (no restaurada por Android ni de vuelta de Spotify): la intro va de primera
        val fresh = savedInstanceState == null && intent?.data?.scheme != "joylauncher"
        setContent {
            // La misma letra en toda la app
            androidx.compose.material3.ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = com.yeison.joylauncher.ui.Neon.letter)) {
                HomeScreen(media = media, location = location, fresh = fresh)
            }
        }
    }

    /** Pantalla completa: sin barra de estado ni de navegación (se muestran deslizando desde el borde). */
    private fun hideBars() {
        val c = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
        c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleSpotify(intent)
    }

    private fun handleSpotify(i: android.content.Intent?) {
        val uri = i?.data ?: return
        if (uri.scheme != "joylauncher") return
        val ctx = applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val ok = com.yeison.joylauncher.data.Spotify.handleRedirect(ctx, uri)
            android.widget.Toast.makeText(ctx, if (ok) "Spotify conectado ✔" else "No se pudo conectar Spotify: " + (com.yeison.joylauncher.data.Spotify.lastError ?: "sin detalle"), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        hideBars()
        media.start()
        if (hasLocationPermission()) location.onAppResumed()
    }

    override fun onPause() {
        super.onPause()
        media.stop()
        // El GPS sigue activo mientras la app viva para no perder la posición
    }

    override fun onDestroy() {
        location.stop()
        super.onDestroy()
    }

    fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}
