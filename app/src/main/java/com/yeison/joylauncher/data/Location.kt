package com.yeison.joylauncher.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** GPS directo del sistema (no depende de Google Play Services). */
class LocationHub(context: Context) {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _location = MutableStateFlow<Location?>(null)
    val location: StateFlow<Location?> = _location

    /** Velocidad en km/h */
    private val _speedKmh = MutableStateFlow(0)
    val speedKmh: StateFlow<Int> = _speedKmh

    private var running = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            val current = _location.value
            // Preferimos GPS; la red solo si no hay nada reciente
            if (loc.provider == LocationManager.NETWORK_PROVIDER && current != null &&
                current.provider == LocationManager.GPS_PROVIDER &&
                loc.time - current.time < 10_000
            ) return
            // Filtro anti-temblor: quieto (< 5 km/h) y el GPS se mueve poquito -> no movemos el carro
            val prev = _location.value
            val slow = !loc.hasSpeed() || loc.speed < 1.4f
            if (prev != null && slow) {
                val jitter = maxOf(15f, if (loc.hasAccuracy()) loc.accuracy else 15f)
                if (prev.distanceTo(loc) < jitter) {
                    _speedKmh.value = 0
                    return
                }
            }
            // Si está quieto, conservamos la última dirección conocida para que no gire solo
            if (slow && prev != null && prev.hasBearing()) loc.bearing = prev.bearing
            _location.value = loc
            _speedKmh.value = if (loc.hasSpeed() && !slow) (loc.speed * 3.6f).toInt() else 0
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        try {
            val last = listOfNotNull(
                runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull(),
                runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull(),
            ).maxByOrNull { it.time }
            if (last != null) _location.value = last

            if (lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, listener, Looper.getMainLooper())
            }
        } catch (_: SecurityException) {
            running = false
        }
    }

    fun stop() {
        running = false
        lm.removeUpdates(listener)
    }
}
