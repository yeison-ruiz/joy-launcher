package com.yeison.joylauncher.data

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Reportado en el carro (25 dic): andando, la app decía 0 km/h y la flecha se quedó quieta. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class GpsMovingTest {
    private lateinit var hub: LocationHub
    private lateinit var lm: LocationManager

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        hub = LocationHub(app)
        RoadMatcher.clearAll()
        val a = Sim.ll(-500.0, 0.0); val b = Sim.ll(3000.0, 0.0)
        RoadMatcher.addLines(listOf(listOf(doubleArrayOf(a.latitude, a.longitude), doubleArrayOf(b.latitude, b.longitude))), a.latitude, a.longitude)
    }

    private fun pass(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
    private fun fix(n: Double, nanos: Long = SystemClock.elapsedRealtimeNanos()) = Location(LocationManager.GPS_PROVIDER).apply {
        val p = Sim.ll(n, 0.0)
        latitude = p.latitude; longitude = p.longitude; accuracy = 3f
        time = System.currentTimeMillis(); elapsedRealtimeNanos = nanos
    }
    private fun android(n: Double, nanos: Long = SystemClock.elapsedRealtimeNanos()) = hub.listener.onLocationChanged(fix(n, nanos))
    private fun chip(n: Double, speed: Float) = hub.onNmea(Sim.rmc(n, 0.0, speed))
    /** Metros entre la flecha dibujada (ya pegada a la calle) y el carro. */
    private fun lag(n: Double): Double {
        val l = hub.location.value!!
        val m = RoadMatcher.match(l.latitude, l.longitude, l.accuracy, l.speed, null, SystemClock.elapsedRealtime())
        return Sim.dist(m?.first ?: LatLng(l.latitude, l.longitude), Sim.ll(n, 0.0))
    }
    private fun check(what: String, n: Double, max: Double) {
        val d = lag(n); assertTrue("$what: la flecha quedó ${d.toInt()} m atrás", d < max)
    }

    @Test fun chipEnCero_andando_laFlechaSigue() {
        var n = 0.0
        for (t in 1..60) { pass(1000); n += 10; chip(n, 0f); android(n); if (t > 6) check("Segundo $t", n, 25.0) else lag(n) }
        assertTrue("Andando a 36 km/h la app dice ${hub.speedKmh.value}", hub.speedKmh.value in 28..44)
    }

    @Test fun horaDelGpsMala_laFlechaSigue() {
        var n = 0.0
        for (t in 1..60) { pass(1000); n += 10; android(n, nanos = 0L); if (t > 6) check("Segundo $t", n, 25.0) else lag(n) }
        assertTrue("Con la hora mala la app dice ${hub.speedKmh.value} km/h", hub.speedKmh.value in 28..44)
    }

    @Test fun unaLecturaCada6Segundos_laFlechaSigue() {
        var n = 0.0
        for (t in 1..20) { pass(6000); n += 60; android(n); if (t > 3) check("Lectura $t", n, 30.0) else lag(n) }
        assertTrue("Con pocas lecturas la app dice ${hub.speedKmh.value} km/h", hub.speedKmh.value in 28..44)
    }

    @Test fun androidDejaDeEntregar_siguePorElChip() {
        var n = 0.0
        for (t in 1..5) { pass(1000); n += 10; chip(n, 0f); android(n); lag(n) }
        for (t in 1..40) { pass(1000); n += 10; chip(n, 0f); if (t > 8) check("Segundo $t sin Android", n, 25.0) else lag(n) }
    }

    @Test fun androidRepiteLaMisma_siguePorElChip() {
        for (t in 1..5) { pass(1000); chip(0.0, 0f); android(0.0) }
        var n = 0.0
        for (t in 1..40) { pass(1000); n += 10; chip(n, 0f); android(0.0); if (t > 12) check("Segundo $t con Android pegado", n, 25.0) else lag(n) }
        // Android revive: se vuelve a la normalidad
        for (t in 1..10) { pass(1000); n += 10; chip(n, 0f); android(n); lag(n) }
        check("Al revivir Android", n, 25.0)
        assertFalse(hub.status.value.contains("posición directa del chip"))
    }

    @Test fun siElGpsSeCalla_avisaYLoVuelveAPedir() {
        hub.start()
        shadowOf(lm).simulateLocation(fix(0.0)); shadowOf(Looper.getMainLooper()).idle()
        lm.removeUpdates(hub.listener)
        repeat(3) { pass(3000); shadowOf(Looper.getMainLooper()).idle() }
        assertTrue("No avisa que el GPS se calló: ${hub.status.value}", hub.status.value.contains("no manda datos"))
        repeat(20) { pass(3000); shadowOf(Looper.getMainLooper()).idle() }
        for (i in 0..5) { pass(1000); shadowOf(lm).simulateLocation(fix(500.0 + i * 10)); shadowOf(Looper.getMainLooper()).idle() }
        check("Después de volver a pedirlo", 550.0, 40.0)
    }

    @Test fun parqueado_conTodoLoNuevo_sigueQuieta() {
        val r = java.util.Random(5); var worst = 0.0
        for (t in 1..300) { pass(1000); val n = r.nextGaussian() * 2; chip(n, 0f); android(n); worst = maxOf(worst, lag(0.0)) }
        assertTrue("Parqueado se movió ${worst.toInt()} m", worst < 12)
    }

    private fun tick(seconds: Int, each: () -> Unit = {}) = repeat(seconds) { pass(1000); each(); shadowOf(Looper.getMainLooper()).idle() }

    @Test fun trabadoConSatelites_seReiniciaYVuelve() {
        hub.start()
        shadowOf(lm).simulateLocation(fix(0.0)); shadowOf(Looper.getMainLooper()).idle()
        lm.removeUpdates(hub.listener)
        // El chip sigue hablando (sin posición) y ve 9 satélites: el vigilante viejo creía que todo iba bien
        tick(45) { hub.onNmea("\$GPRMC,000000,V,,,,,,,231226,,,N"); hub.onSatellites(14, 9) }
        for (i in 0..5) { pass(1000); shadowOf(lm).simulateLocation(fix(500.0 + i * 10)); shadowOf(Looper.getMainLooper()).idle() }
        check("Después de reiniciar el GPS trabado", 550.0, 40.0)
    }

    @Test fun sinGps_avisaEnElMapa_yElAvisoSeQuita() {
        hub.start()
        shadowOf(lm).simulateLocation(fix(0.0)); shadowOf(Looper.getMainLooper()).idle()
        org.junit.Assert.assertNull(hub.notice.value)
        tick(14) { hub.onSatellites(10, 1) }
        assertTrue("No avisó: ${hub.notice.value}", hub.notice.value?.contains("satélites") == true)
        shadowOf(lm).simulateLocation(fix(20.0)); shadowOf(Looper.getMainLooper()).idle()
        org.junit.Assert.assertNull("Volvió el GPS y el aviso sigue", hub.notice.value)
    }
}
