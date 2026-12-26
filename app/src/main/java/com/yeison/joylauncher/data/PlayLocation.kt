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
    /** Cómo va, para la tarjeta de Ajustes. */
    val info: String get() = ""
}

/** Servicio de ubicación de Google: el de Google Maps. En la pantalla del carro el GPS directo se callaba andando. */
class PlayLocation(private val context: Context) : LocationSource {
    private var callback: LocationCallback? = null
    private var state = "sin pedir"
    private var answers = 0
    override val info: String get() = "$state · respuestas: $answers"

    @SuppressLint("MissingPermission")
    override fun start(onLocation: (Location) -> Unit, onFail: () -> Unit): Boolean = runCatching {
        val code = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        // Si solo está desactualizado se intenta igual: muchas pantallas de carro lo traen viejo y funciona
        if (code == ConnectionResult.SERVICE_MISSING || code == ConnectionResult.SERVICE_INVALID || code == ConnectionResult.SERVICE_DISABLED) {
            state = "no disponible (código $code)"
            return false
        }
        stop()
        val cb = object : LocationCallback() {
            override fun onLocationResult(r: LocationResult) { r.lastLocation?.let { answers++; state = "respondiendo"; onLocation(it) } }
            override fun onLocationAvailability(a: com.google.android.gms.location.LocationAvailability) {
                if (!a.isLocationAvailable) state = "sin ubicación por ahora"
            }
        }
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
            .setMinUpdateIntervalMillis(500L)
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(0L)
            .setWaitForAccurateLocation(false)
            .build()
        LocationServices.getFusedLocationProviderClient(context)
            .requestLocationUpdates(req, cb, Looper.getMainLooper())
            .addOnFailureListener { state = "falló: ${it.message?.take(60) ?: it.javaClass.simpleName}"; onFail() }
        callback = cb
        if (answers == 0) state = "pedido, esperando"
        true
    }.getOrElse { state = "error: ${it.javaClass.simpleName}"; false }

    override fun stop() {
        val cb = callback ?: return
        callback = null
        runCatching { LocationServices.getFusedLocationProviderClient(context).removeLocationUpdates(cb) }
    }
}
