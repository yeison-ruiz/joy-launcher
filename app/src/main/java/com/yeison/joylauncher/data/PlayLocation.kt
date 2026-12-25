package com.yeison.joylauncher.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** De dónde puede venir la ubicación (las pruebas ponen una de mentira). */
interface LocationSource {
    /** @return false si no está disponible en este aparato. [onFail]: se cayó después de pedirla. */
    fun start(onLocation: (Location) -> Unit, onFail: () -> Unit): Boolean
    fun stop()
}

/** Servicio de ubicación de Google: el de Google Maps. En la pantalla del carro el GPS directo se callaba andando. */
class PlayLocation(private val context: Context) : LocationSource {
    private var callback: LocationCallback? = null

    @SuppressLint("MissingPermission")
    override fun start(onLocation: (Location) -> Unit, onFail: () -> Unit): Boolean = runCatching {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return false
        stop()
        val cb = object : LocationCallback() {
            override fun onLocationResult(r: LocationResult) { r.lastLocation?.let(onLocation) }
        }
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(500L)
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(0L)
            .setWaitForAccurateLocation(false)
            .build()
        LocationServices.getFusedLocationProviderClient(context)
            .requestLocationUpdates(req, cb, Looper.getMainLooper())
            .addOnFailureListener { onFail() }
        callback = cb
        true
    }.getOrDefault(false)

    override fun stop() {
        val cb = callback ?: return
        callback = null
        runCatching { LocationServices.getFusedLocationProviderClient(context).removeLocationUpdates(cb) }
    }
}
