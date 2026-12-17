package com.yeison.joylauncher

import android.Manifest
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
        setContent {
            HomeScreen(media = media, location = location)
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

    override fun onResume() {
        super.onResume()
        hideBars()
        media.start()
        if (hasLocationPermission()) location.start()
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
