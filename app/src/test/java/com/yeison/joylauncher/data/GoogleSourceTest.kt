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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** 25 dic: en el carro el GPS directo se calla andando, pero Google Maps y Waze sí funcionan. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class GoogleSourceTest {
    private class Fake(var available: Boolean = true) : LocationSource {
        var on: ((Location) -> Unit)? = null; var fail: (() -> Unit)? = null; var starts = 0
        override fun start(onLocation: (Location) -> Unit, onFail: () -> Unit): Boolean {
            if (!available) return false
            starts++; on = onLocation; fail = onFail; return true
        }
        override fun stop() { on = null }
    }
    private val google = Fake()
    private lateinit var hub: LocationHub
    private lateinit var lm: LocationManager

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        hub = LocationHub(app, google)
    }
    private fun second() { ShadowSystemClock.advanceBy(Duration.ofMillis(1000)); shadowOf(Looper.getMainLooper()).idle() }
    private fun fix(n: Double, e: Double, acc: Float, prov: String, speed: Float? = null) = Location(prov).apply {
        val p = Sim.ll(n, e); latitude = p.latitude; longitude = p.longitude; accuracy = acc
        time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        if (speed != null) this.speed = speed
    }
    private fun g(n: Double, e: Double = 0.0, acc: Float = 5f, speed: Float? = null) { google.on?.invoke(fix(n, e, acc, "fused", speed)) }
    private fun direct(n: Double) { shadowOf(lm).simulateLocation(fix(n, 0.0, 5f, LocationManager.GPS_PROVIDER)); shadowOf(Looper.getMainLooper()).idle() }
    private fun off(n: Double) = hub.location.value!!.let { Sim.dist(LatLng(it.latitude, it.longitude), Sim.ll(n, 0.0)) }

    @Test fun conElGpsDirectoCallado_laFlechaSigueConGoogle() {
        hub.start()
        var n = 0.0
        for (t in 1..120) { second(); n += 10; g(n, speed = 10f); if (t > 3) assertTrue("Segundo $t: ${off(n).toInt()} m atrás", off(n) < 15) }
        assertTrue("Velocidad ${hub.speedKmh.value}", hub.speedKmh.value in 34..38)
        assertTrue(hub.status.value, hub.status.value.contains("Fuente: Google"))
    }

    @Test fun parqueadoConGoogle_noBaila() {
        hub.start(); val r = java.util.Random(4); var w = 0.0
        for (t in 1..300) { second(); g(r.nextGaussian() * 2, r.nextGaussian() * 2, speed = 0f); w = maxOf(w, off(0.0)) }
        assertTrue("Parqueado se movió ${w.toInt()} m", w < 12)
    }

    @Test fun googleImpreciso_noMandaLaFlechaLejos() {
        hub.start()
        for (t in 1..5) { second(); g(0.0) }
        for (t in 1..40) { second(); g(300.0, 200.0, acc = 120f); assertTrue("Brincó ${off(0.0).toInt()} m", off(0.0) < 5) }
    }

    @Test fun siGoogleSeCalla_entraElGpsDirecto() {
        hub.start()
        for (t in 1..5) { second(); g(t * 10.0) }
        repeat(28) { second() }
        var n = 200.0
        for (t in 1..12) { second(); n += 10; direct(n) }
        assertTrue("El respaldo no entró: ${off(n).toInt()} m atrás", off(n) < 25)
    }

    @Test fun sinServicioDeGoogle_usaElDirectoDeUna() {
        google.available = false
        hub.start(); second(); direct(50.0)
        assertTrue(hub.location.value != null && off(50.0) < 1)
    }

    @Test fun siGoogleFallaAlPedirlo_usaElDirecto() {
        hub.start(); google.fail!!.invoke(); second(); direct(50.0)
        assertTrue(hub.location.value != null && off(50.0) < 1)
    }

    @Test fun lasDosALaVez_noSeMezclan() {
        hub.start(); google.fail!!.invoke()
        var n = 0.0
        for (t in 1..30) { second(); n += 10; g(n, speed = 10f); direct(n - 60); if (t > 3) assertTrue("Se mezclaron: ${off(n).toInt()} m", off(n) < 15) }
    }

    @Test fun alVolverALaApp_seVuelveAPedirSoloSiHaceFalta() {
        hub.start(); second(); g(0.0)
        hub.onAppResumed(); assertEquals("Reinició sin necesidad", 1, google.starts)
        repeat(5) { second() }
        hub.onAppResumed(); assertEquals(2, google.starts)
    }

    @Test fun parqueado_laRutaArrancaSinEsperar() {
        hub.start()
        for (t in 1..60) { second(); g(0.0, speed = 0f); assertTrue("Parqueado, segundo $t: creyó que no había GPS", hub.hasLiveFix()) }
        repeat(8) { second() }
        org.junit.Assert.assertFalse("Con el GPS callado dijo que estaba vivo", hub.hasLiveFix())
    }

    private fun listeners() = shadowOf(lm).getLocationUpdateListeners(LocationManager.GPS_PROVIDER).size

    @Test fun conGoogle_noSeTocaElChip() {
        hub.start()
        for (t in 1..60) { second(); g(t * 10.0, speed = 10f) }
        assertEquals("Con Google respondiendo pidió además el GPS directo", 0, listeners())
        assertEquals(1, google.starts)
    }

    @Test fun conGoogleDemorado_noSeLeQuitaLaBusqueda() {
        hub.start()
        repeat(55) { second() }
        assertTrue("Canceló a Google mientras buscaba", google.on != null)
        assertEquals("Lo volvió a pedir demasiado pronto", 1, google.starts)
        assertEquals("El respaldo no entró", 1, listeners())
        repeat(10) { second() }
        assertEquals("No lo volvió a pedir al minuto", 2, google.starts)
        g(0.0); assertTrue(hub.location.value != null)
    }

    @Test fun alPrender_muestraDondeQuedoElCarro_yElGpsMandaApenasLlega() {
        hub.start(); for (t in 1..30) { second(); g(1000.0 + t * 10, speed = 10f) }
        hub.stop()
        val again = LocationHub(ApplicationProvider.getApplicationContext(), google).also { hub = it }
        again.start()
        assertTrue("Al prender no mostró la última posición", again.location.value != null && off(1300.0) < 150)
        org.junit.Assert.assertFalse("La guardada no es GPS vivo", again.hasLiveFix())
        second(); g(5000.0)
        assertTrue("El GPS llegó y la flecha quedó a ${off(5000.0).toInt()} m", off(5000.0) < 1)
    }

    @Test fun conPosicionGuardada_elWifiNoLaDana() {
        hub.start(); for (t in 1..15) { second(); g(0.0) }
        hub.stop(); hub = LocationHub(ApplicationProvider.getApplicationContext(), google); hub.start()
        second(); g(80.0, 60.0, acc = 120f)
        assertTrue("El WiFi la movió ${off(0.0).toInt()} m", off(0.0) < 1)
    }

    @Test fun soloWifiYNadaGuardado_almenosMuestraLaZona() {
        hub.start(); second(); g(50.0, acc = 90f)
        assertTrue("Dejó el planeta", hub.location.value != null)
    }
}
