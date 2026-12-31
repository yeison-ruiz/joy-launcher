package com.yeison.joylauncher.data

import android.Manifest
import android.app.Application
import android.location.Location
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.Random

/** Reportado en la calle (26 dic, v1.120): "en ruta se perdía el GPS, se ponía lento y cogía otras rutas". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class GpsLossTest {
    private class Fake : LocationSource {
        var on: ((Location) -> Unit)? = null
        override fun start(onLocation: (Location) -> Unit, onFail: () -> Unit): Boolean { on = onLocation; return true }
        override fun stop() { on = null }
    }
    private val google = Fake()
    private lateinit var hub: LocationHub

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (::hub.isInitialized) hub.stop()   // si no, el anterior sigue pidiendo y se roba las lecturas
        hub = LocationHub(app, google); hub.start()
    }
    private fun second() { ShadowSystemClock.advanceBy(Duration.ofMillis(1000)); shadowOf(Looper.getMainLooper()).idle() }
    private fun g(n: Double, e: Double, acc: Float, speed: Float? = null) = google.on!!(Location("fused").apply {
        val p = Sim.ll(n, e); latitude = p.latitude; longitude = p.longitude; accuracy = acc
        time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        if (speed != null) this.speed = speed
    })
    private fun off(n: Double, e: Double = 0.0) = hub.location.value!!.let { Sim.dist(LatLng(it.latitude, it.longitude), Sim.ll(n, e)) }

    private val straight = (0..3000 step 5).map { Sim.ll(it.toDouble(), 0.0) }
    private fun tracker(pts: List<LatLng> = straight) = RouteTracker(RouteGeometry(pts, emptyList()))

    // ---- La ruta ----

    @Test fun unSoloBrincoAdelante_noCambiaLaRuta() {
        val t = tracker()
        for (n in 10..500 step 10) t.update(Sim.ll(n.toDouble(), 0.0), 0f, 8f)
        t.update(Sim.ll(900.0, 60.0), 0f, 8f)
        for (n in 520..800 step 10) {
            val r = t.update(Sim.ll(n.toDouble(), 2.0), 0f, 8f)!!
            assertFalse("Un brinco del GPS cambió la ruta (a los $n m)", r.leftRoute)
            assertTrue("Quedó perdido a ${r.progress.offRouteMeters.toInt()} m estando en la ruta", r.progress.offRouteMeters < 10)
        }
    }

    @Test fun rafagaDeBrincos_noCambiaLaRuta() {
        val t = tracker()
        for (n in 10..500 step 10) t.update(Sim.ll(n.toDouble(), 0.0), 0f, 8f)
        for (n in 510..560 step 10) assertFalse("Una ráfaga de 6 s cambió la ruta", t.update(Sim.ll(n.toDouble(), 130.0), 0f, 12f)!!.leftRoute)
        for (n in 570..800 step 10) assertFalse(t.update(Sim.ll(n.toDouble(), 0.0), 0f, 8f)!!.leftRoute)
    }

    @Test fun quietoEnUnSemaforo_conElGpsCorrido_noCambiaLaRuta() {
        val t = tracker(); val r = Random(3)
        for (n in 10..500 step 10) t.update(Sim.ll(n.toDouble(), 0.0), 0f, 8f)
        for (s in 1..60) assertFalse("Quieto, a los $s s recalculó", t.update(Sim.ll(500 + r.nextGaussian() * 3, 75 + r.nextGaussian() * 3), null, 15f)!!.leftRoute)
    }

    @Test fun siCogesLaCalleParalela_siRecalcula() {
        val t = tracker()
        for (n in 10..500 step 10) t.update(Sim.ll(n.toDouble(), 0.0), 0f, 8f)
        var at = -1
        for (s in 1..25) if (at < 0 && t.update(Sim.ll(500.0 + s * 10, 90.0), 0f, 8f)!!.leftRoute) at = s
        assertTrue("Tardó $at s", at in 5..14)
    }

    @Test fun alActualizarElTrafico_noAceptaNiUnaCuadraDistinta() {
        val long = (0..12000 step 50).map { Sim.ll(it.toDouble(), 0.0) }
        val block = (0..12000 step 50).map { Sim.ll(it.toDouble(), if (it in 5000..5200) 95.0 else 0.0) }
        val mine = RouteInfo(long, 900, 12000)
        assertSame(mine, RoutePlan.choose(listOf(RouteInfo(block, 880, 12000)), mine, false))
    }

    @Test fun alSalirte_prefiereVolverATuRuta() {
        val mine = RouteInfo(straight, 600, 3000)
        val other = RouteInfo((0..3000 step 25).map { Sim.ll(it.toDouble(), 200.0) }, 590, 3000)
        val back = RouteInfo(listOf(Sim.ll(500.0, 60.0)) + (600..3000 step 25).map { Sim.ll(it.toDouble(), 0.0) }, 620, 3000)
        assertSame("Por 30 s se fue por otro lado", back, RoutePlan.choose(listOf(other, back), mine, true))
        val slow = RouteInfo(back.points, 900, 3000)
        assertSame("Te devolvió aunque se demora 5 min más", other, RoutePlan.choose(listOf(other, slow), mine, true))
    }

    // ---- El GPS ----

    @Test fun conGpsImpreciso_laFlechaNoSeCongela() {
        for (reports in listOf(true, false)) {
            setUp(); val r = Random(5); var n = 0.0; var worst = 0.0
            for (t in 1..70) {
                second(); n += 11
                if (t in 21..50) g(n + r.nextGaussian() * 12, r.nextGaussian() * 12, 48f, if (reports) 11f else null)
                else g(n + r.nextGaussian() * 2, r.nextGaussian() * 2, 6f, if (reports) 11f else null)
                if (t in 6..70) worst = maxOf(worst, off(n))
            }
            assertTrue("Con el GPS impreciso (velocidad reportada: $reports) quedó a ${worst.toInt()} m", worst < 45)
        }
    }

    @Test fun conElGpsCallado8Segundos_laFlechaSigue() {
        var n = 0.0; var worst = 0.0
        for (t in 1..50) { second(); n += 11; if (t !in 21..28) g(n, 0.0, 6f, 11f); if (t > 5) worst = maxOf(worst, off(n)) }
        assertTrue("Quedó a ${worst.toInt()} m", worst < 40)
    }

    @Test fun siElGpsSeCallaDelTodo_laFlechaParaYNoSeVaSola() {
        var n = 0.0
        for (t in 1..20) { second(); n += 11; g(n, 0.0, 6f, 11f) }
        repeat(120) { second() }
        assertTrue("Se fue sola ${off(n).toInt()} m", off(n) < 190)
        assertTrue("Dijo que iba a ${hub.speedKmh.value} km/h", hub.speedKmh.value == 0)
    }

    @Test fun siFrenasConGpsImpreciso_laFlechaPara() {
        for (reports in listOf(true, false)) {
            setUp(); val r = Random(8); var n = 0.0
            for (t in 1..20) { second(); n += 11; g(n, 0.0, 6f, if (reports) 11f else null) }
            for (t in 1..40) { second(); g(n + r.nextGaussian() * 6, r.nextGaussian() * 6, 45f, if (reports) 0f else null) }
            assertTrue("Frenaste y la flecha quedó a ${off(n).toInt()} m (velocidad reportada: $reports)", off(n) < 35)
        }
    }

    @Test fun alVolverElGps_laFlechaQuedaDondeEs() {
        var n = 0.0
        for (t in 1..20) { second(); n += 11; g(n, 0.0, 6f, 11f) }
        repeat(10) { second() }                       // se calló y ahí frenaste
        for (t in 1..6) { second(); g(n + 20, 0.0, 6f, 0f) }
        assertTrue("Quedó a ${off(n + 20).toInt()} m", off(n + 20) < 26)
    }

    // ---- Todo junto ----

    @Test fun viajeCompleto_conHuecosYBrincos_unaSolaRuta() {
        // Calles con cruces, como el centro de Armenia
        val c = listOf(0.0 to 0.0, 600.0 to 0.0, 600.0 to 400.0, 1200.0 to 400.0, 1200.0 to 0.0, 2000.0 to 0.0)
        val pts = ArrayList<Pair<Double, Double>>()
        for (i in 0 until c.size - 1) { val (a, b) = c[i] to c[i + 1]; val d = Math.hypot(b.first - a.first, b.second - a.second); var s = 0.0
            while (s < d) { pts += (a.first + (b.first - a.first) * s / d) to (a.second + (b.second - a.second) * s / d); s += 1.0 } }
        var worst = 0.0; var sum = 0.0; var cnt = 0
        for (seed in 1L..40L) {
            setUp(); val r = Random(seed); val t = tracker(pts.filterIndexed { i, _ -> i % 10 == 0 }.map { Sim.ll(it.first, it.second) })
            var i = 0; var last: Location? = null; var sec = 0
            var badUntil = 0; var mode = 0
            while (i < pts.size - 40) {
                second(); sec++; i += 9; val (n, e) = pts[i]
                if (sec > badUntil + 15 && r.nextInt(12) == 0) { mode = r.nextInt(3); badUntil = sec + if (mode == 2) 2 else 4 + r.nextInt(8) }
                val bad = sec < badUntil
                when {
                    bad && mode == 0 -> {}                                                            // callado
                    bad && mode == 1 -> g(n + r.nextGaussian() * 18, e + r.nextGaussian() * 18, 50f, 9f)      // impreciso
                    bad -> g(n + 110, e + 90, 14f, 9f)                                                 // brinco que dice ser bueno
                    else -> g(n + r.nextGaussian() * 3, e + r.nextGaussian() * 3, 7f, 9f)
                }
                val l = hub.location.value!!
                if (l !== last) {
                    last = l
                    val hd = if (l.speed > 2f && l.hasBearing()) l.bearing else null
                    // Igual que en la app: con la hora y la velocidad de cada lectura
                    val res = t.update(LatLng(l.latitude, l.longitude), hd, l.accuracy, l.elapsedRealtimeNanos / 1_000_000L, l.speed)!!
                    assertFalse("Viaje $seed, segundo $sec (falla $mode): cambió de ruta sin haberte salido", res.leftRoute)
                    val gap = Sim.dist(res.progress.snapped, Sim.ll(n, e)); worst = maxOf(worst, gap); sum += gap; cnt++
                }
            }
        }
        println("OK? flecha: 40 viajes con fallas del GPS: promedio ${"%.1f".format(sum / cnt)} m, peor ${"%.0f".format(worst)} m")
        assertTrue("Promedio ${sum / cnt} m, peor $worst m", sum / cnt < 12 && worst < 130)
    }

    /** Viaje del 31 dic: 6 minutos solo con WiFi, y al volver el GPS caía a 130 m "con 9 m de precisión": la ruta cambió sola. */
    @Test fun alVolverElGps_lasPrimerasLecturasTorcidas_noMuevenElCarro() {
        var n = 0.0
        for (t in 1..30) { second(); n += 8; g(n, 0.0, 6f, 8f) }
        for (t in 1..60) { second(); n += 8; if (t % 6 == 0) g(n, 6.0, 22f, 8f) }      // solo WiFi
        val bad = listOf(130.0, 128.0, 121.0, 112.0, 98.0, 80.0, 60.0, 38.0, 18.0, 4.0)     // vuelve corrido y se va acercando
        for (e in bad) { second(); n += 8; g(n, e, 9f, 8f); assertTrue("Se fue a ${off(n).toInt()} m detrás de una lectura mala", off(n) < 40) }
        for (t in 1..8) { second(); n += 8; g(n, 0.0, 5f, 8f) }
        assertTrue("Después no volvió al GPS bueno: ${off(n).toInt()} m", off(n) < 12)
    }

    @Test fun alVolverElGps_siVieneBien_seLeCreeEnseguida() {
        val b = GpsReturn(); var t = 0L; var y = 4.5
        fun step(ms: Long, m: Double, v: Float?) : Boolean { t += ms; y += m / 110_540; return b.feed(t, y, -75.7, v) }
        repeat(10) { assertTrue(step(1000, 8.0, 8f)) }
        repeat(6) { assertTrue("Las de WiFi no se tocan", step(6300, 60.0, 5f)) }
        var waited = 0; while (!step(1000, 8.0, 8f)) waited++
        assertTrue("Tardó $waited s en creerle a un GPS bueno", waited <= 3)
        repeat(5) { assertTrue(step(6300, 60.0, 5f)) }
        waited = 0; while (!step(1000, 30.0, 8f)) waited++
        assertTrue("Si nunca cuadra tampoco puede quedarse esperando: $waited s", waited <= 16)
        // Quieto en un semáforo o sin velocidad: igual que siempre
        repeat(5) { step(6300, 0.0, 0f) }; waited = 0; while (!step(1000, 0.5, 0f)) waited++
        assertTrue(waited <= 3)
    }
}
