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
    private fun feed(n: Double, e: Double, acc: Float = 5f, speed: Float? = null, chip: Float? = null): LatLng? {
        ShadowSystemClock.advanceBy(Duration.ofMillis(1000))
        // Velocidad del chip GPS, como llega en los datos crudos (en nudos)
        if (chip != null) hub.onNmea("\$GPRMC,000000,A,0432.03,N,07540.86,W,%.3f,,231226,,,A".format(java.util.Locale.US, chip / 0.514444f))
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

    // ---------- Con la velocidad del chip GPS ----------

    /** El chip marca algo de velocidad una vez (para que la app confíe en él) y luego para. */
    private fun warmChip() { var p = -100.0; repeat(5) { p += 10.0; feed(p, 0.0, chip = 10f) } }

    @Test fun conChip_quietoNoBaila() {
        warmChip()
        val d = Drift(2.0)
        var moves = 0; var last: LatLng? = null
        repeat(300) {
            val (dn, de) = d.next()
            val p = feed(dn, de, chip = 0f)!!
            if (it > 3 && last != null && Sim.dist(p, last!!) > 0.5) moves++
            last = p
        }
        assertTrue("Con chip, quieto, la flecha se movió $moves veces (máximo 2)", moves <= 2)
    }

    @Test fun conChip_trancon_avanzaParejo() {
        warmChip()
        repeat(20) { feed(0.0, 0.0, chip = 0f) }
        var pos = 0.0; var stuck = 0; var last: LatLng? = null
        for (t in 1..60) {   // a 1,5 m/s (5 km/h), con error del GPS
            pos += 1.5
            val p = feed(pos + rnd.nextGaussian() * 2, rnd.nextGaussian() * 2, chip = 1.5f)!!
            if (t > 3 && last != null && Sim.dist(p, last!!) < 0.3) stuck++
            if (t > 10) {
                val lag = Sim.dist(p, Sim.ll(pos, 0.0))
                assertTrue("En trancón la flecha va ${lag.toInt()} m atrás (máximo 8)", lag < 8.0)
            }
            last = p
        }
        assertTrue("En trancón la flecha se quedó pegada $stuck segundos (máximo 3)", stuck <= 3)
    }

    @Test fun conChip_arrancaAlSegundo() {
        warmChip()
        repeat(20) { feed(0.0, 0.0, chip = 0f) }
        val parked = hub.location.value!!.let { LatLng(it.latitude, it.longitude) }
        var pos = 0.0; var v = 0.0; var movedAt = -1
        for (t in 1..10) {
            v = minOf(10.0, v + 2.0); pos += v
            val p = feed(pos, 0.0, chip = v.toFloat())!!
            if (movedAt < 0 && Sim.dist(p, parked) >= 1.0) movedAt = t
        }
        assertTrue("Con chip la flecha tardó $movedAt s en arrancar (máximo 2)", movedAt in 1..2)
    }

    @Test fun chipQueSiempreMandaCero_seUsaLaCalculada() {
        // Este chip nunca marca velocidad: no se le cree y la flecha igual sigue el carro
        var pos = 0.0; var p: LatLng? = null
        for (t in 1..40) { pos += 10.0; p = feed(pos, 0.0, chip = 0f) }
        val lag = Sim.dist(p!!, Sim.ll(pos, 0.0))
        assertTrue("Con chip en cero la flecha quedó ${lag.toInt()} m atrás", lag < 20.0)
    }

    @Test fun sinChip_trancon_igualAvanza() {
        repeat(20) { feed(0.0, 0.0) }
        var pos = 0.0; var p: LatLng? = null
        for (t in 1..60) { pos += 2.5; p = feed(pos + rnd.nextGaussian() * 2, rnd.nextGaussian() * 2) }
        val lag = Sim.dist(p!!, Sim.ll(pos, 0.0))
        assertTrue("Sin chip, en trancón la flecha quedó ${lag.toInt()} m atrás (máximo 25)", lag < 25.0)
    }

    @Test fun chipSeQuedaPegadoEnCero_laFlechaSigueAlCarro() {
        warmChip()
        var pos = -50.0; var p: LatLng? = null
        for (t in 1..40) { pos += 10.0; p = feed(pos, 0.0, chip = 0f) }
        val lag = Sim.dist(p!!, Sim.ll(pos, 0.0))
        assertTrue("Chip pegado en 0: la flecha quedó ${lag.toInt()} m atrás (máximo 20)", lag < 20.0)
    }

    @Test fun alFrenar_seSigueConfiandoEnElChip() {
        warmChip()
        var pos = -50.0
        for (t in 1..20) { pos += 12.0; feed(pos, 0.0, chip = 12f) }
        repeat(30) { feed(pos, 0.0, chip = 0f) }
        assertTrue("Una frenada normal hizo desconfiar del chip", hub.chipTrusted)
    }
}
