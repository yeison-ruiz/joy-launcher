package com.yeison.joylauncher.data

import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.Random

/**
 * El filtro del GPS con lecturas simuladas como las de la pantalla del carro:
 * una por segundo, con error, y SIN velocidad (la pantalla no la reporta).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GpsFilterTest {
    private lateinit var hub: LocationHub
    private val rnd = Random(7)

    @Before fun setUp() {
        hub = LocationHub(ApplicationProvider.getApplicationContext())
    }

    /** Manda una lectura un segundo después de la anterior. */
    private fun feed(n: Double, e: Double, acc: Float = 5f, speed: Float? = null): LatLng? {
        ShadowSystemClock.advanceBy(Duration.ofMillis(1000))
        val ll = Sim.ll(n, e)
        val loc = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = ll.latitude; longitude = ll.longitude; accuracy = acc
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            if (speed != null) this.speed = speed
        }
        hub.listener.onLocationChanged(loc)
        return hub.location.value?.let { LatLng(it.latitude, it.longitude) }
    }

    /** Error del GPS que se va corriendo poco a poco, como el de verdad (no salta al azar). */
    private inner class Drift(private val step: Double) {
        var n = 0.0; var e = 0.0
        fun next(): Pair<Double, Double> {
            n = 0.85 * n + rnd.nextGaussian() * step
            e = 0.85 * e + rnd.nextGaussian() * step
            return n to e
        }
    }

    @Test fun carroQuieto_laFlechaNoBaila() {
        val d = Drift(2.0)
        var first: LatLng? = null
        var moves = 0
        var last: LatLng? = null
        var worst = 0.0
        repeat(300) {   // 5 minutos parqueado
            val (dn, de) = d.next()
            val p = feed(dn, de) ?: return@repeat
            if (first == null) first = p
            if (last != null && Sim.dist(p, last!!) > 0.5) moves++
            worst = maxOf(worst, Sim.dist(p, first!!))
            last = p
        }
        assertTrue("Quieto la flecha se movió $moves veces (máximo 4)", moves <= 4)
        assertTrue("Quieto la flecha se alejó ${worst.toInt()} m (máximo 20)", worst <= 20.0)
    }

    @Test fun alArrancar_laFlechaSeMueveDeUna() {
        val d = Drift(1.5)
        repeat(30) { val (dn, de) = d.next(); feed(dn, de) }
        val parked = hub.location.value!!.let { LatLng(it.latitude, it.longitude) }
        // Arranca: 2 m/s² hasta 10 m/s (36 km/h), hacia el norte
        var pos = 0.0; var v = 0.0
        var movedAt = -1
        for (t in 1..25) {
            v = minOf(10.0, v + 2.0); pos += v
            val (dn, de) = d.next()
            val p = feed(pos + dn, de)!!
            if (movedAt < 0 && Sim.dist(p, parked) >= 5.0) movedAt = t
            if (t == 25) {
                val lag = Sim.dist(p, Sim.ll(pos, 0.0))
                assertTrue("Andando, la flecha va ${lag.toInt()} m atrás de donde estás (máximo 20)", lag < 20.0)
            }
        }
        assertTrue("La flecha tardó $movedAt s en arrancar (máximo 4)", movedAt in 1..4)
    }

    @Test fun andando_sinBrincos() {
        var pos = 0.0
        var last: LatLng? = null
        var maxJump = 0.0
        var errSum = 0.0; var count = 0
        for (t in 1..90) {
            pos += 12.0   // 43 km/h
            val p = feed(pos + rnd.nextGaussian() * 4, rnd.nextGaussian() * 4) ?: continue
            if (last != null) maxJump = maxOf(maxJump, Sim.dist(p, last!!))
            if (t > 10) { errSum += Sim.dist(p, Sim.ll(pos, 0.0)); count++ }
            last = p
        }
        assertTrue("Andando, la flecha brincó ${maxJump.toInt()} m de una (máximo 30)", maxJump <= 30.0)
        assertTrue("Error promedio ${(errSum / count).toInt()} m (máximo 12)", errSum / count <= 12.0)
    }

    @Test fun unBrincoDelGps_seIgnora() {
        var pos = 0.0
        for (t in 1..40) {
            pos += 12.0
            val bad = t == 20
            val p = feed(pos, if (bad) 300.0 else 0.0)!!
            val err = Sim.dist(p, Sim.ll(pos, 0.0))
            assertTrue("En el segundo $t la flecha quedó a ${err.toInt()} m (brinco no ignorado)", err < 40.0)
        }
    }

    @Test fun semaforo_paraYArrancaSinBailar() {
        var pos = 0.0; var moves = 0
        for (t in 1..20) { pos += 10.0; feed(pos, 0.0) }
        val d = Drift(2.0)
        var last: LatLng? = null
        repeat(60) {   // un minuto en el semáforo
            val (dn, de) = d.next()
            val p = feed(pos + dn, de)!!
            if (last != null && Sim.dist(p, last!!) > 0.5) moves++
            last = p
        }
        assertTrue("En el semáforo la flecha se movió $moves veces (máximo 4)", moves <= 4)
    }
}
