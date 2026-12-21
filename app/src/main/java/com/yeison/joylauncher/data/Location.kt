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
    private val appContext = context.applicationContext
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _location = MutableStateFlow<Location?>(null)
    val location: StateFlow<Location?> = _location

    /** Velocidad en km/h */
    private val _speedKmh = MutableStateFlow(0)
    val speedKmh: StateFlow<Int> = _speedKmh

    private var running = false

    // ---- Diagnóstico (se muestra en Ajustes) ----
    private val _status = MutableStateFlow("Sin datos del GPS todavía")
    val status: StateFlow<String> = _status
    @Volatile var preciseDenied = false
        private set

    private var lastRaw: Location? = null
    private var lastAcceptAt = 0L
    private var outliers = 0

    private fun ageSec(l: Location) = (android.os.SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000_000L

    private val listener = object : LocationListener {
        private val hist = ArrayDeque<Location>()
        override fun onLocationChanged(loc: Location) {
            val now = android.os.SystemClock.elapsedRealtime()
            val raw = lastRaw
            lastRaw = loc
            // Velocidad: la del GPS, o calculada nosotros si la pantalla no la reporta
            val accNow = if (loc.hasAccuracy()) loc.accuracy else 50f
            val speedMs = when {
                loc.hasSpeed() && loc.speed > 0f -> loc.speed
                // Calculada: solo con puntos precisos y si el salto es mayor que el error del GPS
                // (antes, un salto de 100 m de la red en 1 s daba "300 km/h" estando quieto)
                else -> {
                    // Con los puntos de los últimos ~3–8 s del mismo GPS: distancia recorrida / tiempo
                    val old = hist.firstOrNull { it.provider == loc.provider &&
                        (loc.elapsedRealtimeNanos - it.elapsedRealtimeNanos) / 1e9f in 3f..8f }
                    if (old != null && accNow <= 25f) {
                        val dt = (loc.elapsedRealtimeNanos - old.elapsedRealtimeNanos) / 1e9f
                        val d = old.distanceTo(loc)
                        if (d > maxOf(accNow, 8f)) d / dt else 0f
                    } else 0f
                }
            }.let { if (it > 55f) 0f else it }
            hist.addLast(Location(loc)); while (hist.size > 12) hist.removeFirst()   // más de 200 km/h en el carro: dato malo, se ignora
            _status.value = "Proveedor: ${loc.provider} · precisión: ${if (loc.hasAccuracy()) loc.accuracy.toInt().toString() + " m" else "?"} · " +
                "velocidad: ${(speedMs * 3.6f).toInt()} km/h" + if (preciseDenied) " · ⚠ ubicación APROXIMADA" else ""

            val current = _location.value
            // Preferimos el GPS puro: la ubicación "combinada" y la de red solo si el GPS lleva 10 s callado.
            // (Mezclar las tres fuentes era lo que hacía saltar la flecha de un lado a otro.)
            if (current != null && loc.provider != LocationManager.GPS_PROVIDER &&
                current.provider == LocationManager.GPS_PROVIDER && ageSec(current) < 10
            ) return
            if (loc.provider == LocationManager.NETWORK_PROVIDER && current != null &&
                current.provider != LocationManager.NETWORK_PROVIDER && ageSec(current) < 10
            ) return

            // Llegan datos de 2 fuentes (GPS y combinado): no más de una posición cada ~0,8 s
            if (current != null && now - lastAcceptAt < 800 && loc.provider != current.provider) return
            val prev = current
            val moving = speedMs >= 1.4f   // más de ~5 km/h
            // Punto mucho menos preciso que el que ya tenemos (p. ej. de la red con 100 m de error): no mueve el carro
            if (prev != null && !moving && prev.hasAccuracy() && accNow > maxOf(30f, prev.accuracy * 2f) && ageSec(prev) < 60) return
            if (prev != null && !moving) {
                // Anti-temblor estando quieto, pero con tope: nunca ignora más de 25 m
                val acc = if (loc.hasAccuracy()) loc.accuracy else 15f
                val jitter = acc.coerceIn(12f, 35f)
                val d = prev.distanceTo(loc)
                val stale = now - lastAcceptAt > 5000 && d > 8f
                if (d < jitter && !stale) {
                    _speedKmh.value = 0
                    return
                }
            }
            // Saltos imposibles (más lejos de lo que alcanzarías a andar): se ignoran, salvo que se repitan 3 veces
            if (prev != null) {
                val dt = ((loc.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1e9f).coerceAtLeast(0.5f)
                val prevSpeed = if (prev.hasSpeed()) prev.speed else 0f
                val maxJump = maxOf(40f, maxOf(prevSpeed, speedMs) * dt * 1.8f + accNow + 15f)
                if (prev.distanceTo(loc) > maxJump && outliers < 2) { outliers++; return }
            }
            outliers = 0
            // Suavizado: andando, la flecha se mueve parejo en vez de a brincos (mezcla con la posición anterior)
            if (prev != null && moving && prev.distanceTo(loc) < 60f) {
                val a = if (accNow <= 8f) 0.75 else 0.55
                loc.latitude = prev.latitude + (loc.latitude - prev.latitude) * a
                loc.longitude = prev.longitude + (loc.longitude - prev.longitude) * a
            }
            if (!moving && prev != null && prev.hasBearing()) loc.bearing = prev.bearing
            else if (moving && !loc.hasBearing() && prev != null && prev.distanceTo(loc) > 3f) loc.bearing = prev.bearingTo(loc)
            lastAcceptAt = now
            loc.speed = if (moving) speedMs else 0f
            _location.value = loc
            _speedKmh.value = if (moving) (speedMs * 3.6f).toInt() else 0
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
        val ctx = appContext
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        preciseDenied = !fine
        runCatching {
            val last = listOfNotNull(
                runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull(),
                runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull(),
            ).maxByOrNull { it.elapsedRealtimeNanos }
            if (last != null && _location.value == null) _location.value = last
        }
        // Cada proveedor por separado: si uno falla, los otros siguen funcionando
        var any = false
        if (fine && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            any = any or runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
        }
        if (fine && android.os.Build.VERSION.SDK_INT >= 31 && lm.allProviders.contains(LocationManager.FUSED_PROVIDER)) {
            any = any or runCatching { lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
        }
        if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
            any = any or runCatching { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
        }
        if (!any) { running = false; _status.value = "No hay permiso de ubicación" }
        else if (!fine) _status.value = "⚠ La ubicación está en APROXIMADA: cámbiala a PRECISA"
    }

    fun stop() {
        running = false
        runCatching { lm.removeUpdates(listener) }
    }

    /** Vuelve a arrancar (por ejemplo después de dar el permiso). */
    fun restart() { stop(); start() }
}
