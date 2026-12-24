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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Salir a los ajustes (dar el permiso de música), volver, y ubicaciones por WiFi con mucho error. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class GpsResumeTest {
    private lateinit var hub: LocationHub
    private lateinit var lm: LocationManager

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        hub = LocationHub(app)
    }

    private fun pass(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
    private fun fix(n: Double, e: Double, acc: Float, provider: String) = Location(provider).apply {
        val p = Sim.ll(n, e)
        latitude = p.latitude; longitude = p.longitude; accuracy = acc
        time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }
    private fun gps(n: Double, e: Double = 0.0) = hub.listener.onLocationChanged(fix(n, e, 5f, LocationManager.GPS_PROVIDER))
    private fun wifi(n: Double, e: Double, acc: Float = 100f) = hub.listener.onLocationChanged(fix(n, e, acc, LocationManager.NETWORK_PROVIDER))
    private fun off(n: Double, e: Double = 0.0) = Sim.dist(hub.location.value!!.let { LatLng(it.latitude, it.longitude) }, Sim.ll(n, e))
    /** Lectura que llega por el sistema: solo entra si la app sigue suscrita al GPS. */
    private fun fromSystem(n: Double) {
        shadowOf(lm).simulateLocation(fix(n, 0.0, 5f, LocationManager.GPS_PROVIDER))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun alVolverDeAjustes_elGpsSigueVivo() {
        hub.start()
        fromSystem(0.0)
        assertTrue("No llegó la primera lectura", off(0.0) < 1)
        lm.removeUpdates(hub.listener)          // Android soltó el GPS mientras estabas en ajustes
        pass(30_000)
        hub.onAppResumed()
        for (i in 1..5) { pass(1000); fromSystem(200.0 + i * 10) }
        assertTrue("Al volver, la flecha quedó ${off(250.0).toInt()} m atrás", off(250.0) < 25)
    }

    @Test fun salirYVolverVariasVeces_noDuplicaElGps() {
        hub.start()
        repeat(5) { pass(1000); hub.onAppResumed() }
        lm.removeUpdates(hub.listener)
        fromSystem(500.0)
        assertTrue("Quedó una suscripción duplicada", hub.location.value == null || off(500.0) > 100)
    }

    @Test fun alVolver_noPierdeLaUltimaPosicion() {
        hub.start(); fromSystem(0.0); hub.onAppResumed()
        assertTrue(hub.location.value != null && off(0.0) < 1)
    }

    @Test fun parqueado_elWifiNoMueveLaFlecha() {
        for (t in 1..180) {
            pass(1000); gps(0.0)
            if (t % 3 == 0) wifi(250.0, 180.0)
            assertTrue("Parqueado, al segundo $t el WiFi movió la flecha ${off(0.0).toInt()} m", off(0.0) < 5)
        }
    }

    @Test fun variosSegundosSinGps_elWifiNoLaMandaLejos() {
        for (t in 1..5) { pass(1000); gps(0.0) }
        for (t in 1..14) { pass(3000); wifi(250.0, 180.0); assertTrue("El WiFi movió la flecha ${off(0.0).toInt()} m", off(0.0) < 5) }
        pass(1000); gps(0.0)
        assertTrue(off(0.0) < 5)
    }

    @Test fun sinGpsNunca_seUsaElWifi() {
        wifi(50.0, 0.0)
        assertTrue("Sin GPS, no usó el WiFi", hub.location.value != null && off(50.0) < 1)
    }

    @Test fun conSoloWifi_elGpsMandaApenasLlega() {
        wifi(250.0, 180.0)
        for (t in 1..5) { pass(1000); gps(0.0) }
        assertTrue("El GPS no corrigió: ${off(0.0).toInt()} m", off(0.0) < 10)
    }
}
