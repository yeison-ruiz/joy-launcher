package com.yeison.joylauncher.data

import android.app.Application
import android.location.Location
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.Random

/** Reportado en el carro (26 dic): "la flecha se mueve, pero va muy lento, no es en tiempo real". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class RealTimeTest {
    private class Fake : LocationSource {
        var on: ((Location) -> Unit)? = null
        override fun start(onLocation: (Location) -> Unit, onFail: () -> Unit): Boolean { on = onLocation; return true }
        override fun stop() {}
    }
    private class Out(val avg: Double, val worst: Double, val back: Double, val oldAvg: Double)

    /**
     * Recorrido completo: el GPS entrega cada segundo la posición de hace [late] ms, sin velocidad y con error.
     * Cada 0,1 s compara la flecha DIBUJADA con dónde está el carro de verdad.
     */
    private fun drive(acc: Float, noise: Double, late: Int = 500, skipS: Int = 12, secs: Int = 90, speedAt: (Double) -> Double): Out {
        val app = ApplicationProvider.getApplicationContext<Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val google = Fake(); val hub = LocationHub(app, google); hub.start()
        val pts = (0..3000 step 20).map { Sim.ll(it.toDouble(), 0.0) }
        val tracker = RouteTracker(RouteGeometry(pts, emptyList())); val motion = ArrowMotion(); val r = Random(2)
        val truth = ArrayList<Double>(); var pos = 0.0
        var from = 0.0; var to = 0.0; var t0 = 0; var dur = 1000L
        var oFrom = 0.0; var oTo = 0.0
        var sum = 0.0; var oSum = 0.0; var n = 0; var worst = 0.0; var back = 0.0; var prev = 0.0
        var dn = 0.0; var last: Location? = null
        fun drawn(tick: Int) = from + (to - from) * ((tick - t0) * 100.0 / dur).coerceIn(0.0, 1.0)
        fun oldDrawn(tick: Int) = oFrom + (oTo - oFrom) * ((tick - t0) / 10.0).coerceIn(0.0, 1.0)
        for (tick in 0 until secs * 10) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(100))
            pos += speedAt(tick / 10.0) * 0.1; truth += pos
            if (tick % 10 == 0 && tick * 100 >= late) {
                dn = 0.85 * dn + r.nextGaussian() * noise
                val p = Sim.ll(truth[tick - late / 100] + dn, r.nextGaussian() * noise)
                google.on!!(Location("fused").apply {
                    latitude = p.latitude; longitude = p.longitude; accuracy = acc
                    time = System.currentTimeMillis(); elapsedRealtimeNanos = (SystemClock.elapsedRealtime() - late) * 1_000_000L
                })
                val l = hub.location.value
                if (l != null && l !== last) {
                    last = l
                    val pr = tracker.update(LatLng(l.latitude, l.longitude), null, l.accuracy)!!.progress
                    val plan = motion.plan(l.elapsedRealtimeNanos / 1_000_000L, SystemClock.elapsedRealtime(), l.speed)
                    val a = drawn(tick); val b = oldDrawn(tick)
                    val spot = motion.noReverse(ArrowMotion.walk(pts, pr.segIndex, pr.snapped, plan.meters).first, 0.0)
                    from = a; to = Sim.north(spot); oFrom = b; oTo = Sim.north(pr.snapped); t0 = tick; dur = plan.durationMs
                }
            }
            val d = drawn(tick)
            if (tick > skipS * 10) {
                val e = Math.abs(d - pos); sum += e; n++; worst = maxOf(worst, e); back = maxOf(back, prev - d)
                oSum += Math.abs(oldDrawn(tick) - pos)
            }
            prev = d
        }
        return Out(sum / n, worst, back, oSum / n).also { println("OK? flecha: promedio ${"%.1f".format(it.avg)} m, peor ${"%.1f".format(it.worst)} m; sin adelantar: ${"%.1f".format(it.oldAvg)} m") }
    }

    @Test fun a40porHora_vaEnTiempoReal() {
        val o = drive(8f, 1.0) { 11.0 }
        assertTrue("La flecha va en promedio a ${o.avg} m del carro (máximo 6)", o.avg < 6)
        assertTrue("Peor momento: ${o.worst} m", o.worst < 16)
    }

    @Test fun a80porHora_vaEnTiempoReal() {
        val o = drive(8f, 1.0) { 22.0 }
        assertTrue("Promedio ${o.avg} m (máximo 9)", o.avg < 9)
    }

    @Test fun conPrecisionDe20m_a25porHora_noSeQuedaQuieta() {
        val o = drive(20f, 1.5) { 7.0 }
        assertTrue("Promedio ${o.avg} m (máximo 8), peor ${o.worst}", o.avg < 8 && o.worst < 25)
    }

    @Test fun trancon_a8porHora_avanzaSinBrincos() {
        // Arranca normal y cae en trancón
        val o = drive(8f, 0.6, skipS = 20) { t -> if (t < 12) 10.0 else 2.3 }
        assertTrue("Promedio ${o.avg} m, peor ${o.worst} m", o.avg < 7 && o.worst < 20)
    }

    @Test fun alFrenar_noSePasaNiEchaReversa() {
        val o = drive(8f, 0.5, secs = 60) { t -> when { t < 30 -> 14.0; t < 35 -> 14.0 - 2.8 * (t - 30); else -> 0.0 } }
        assertTrue("Al frenar quedó a ${o.worst} m", o.worst < 26)
        assertTrue("Echó reversa ${o.back} m de un golpe", o.back < 2.5)
    }

    @Test fun caminar_porLaRuta_sigueLasCurvas() {
        val pts = listOf(Sim.ll(0.0, 0.0), Sim.ll(100.0, 0.0), Sim.ll(100.0, 80.0))
        val (p, h) = ArrowMotion.walk(pts, 0, Sim.ll(90.0, 0.0), 30.0)
        assertTrue(Sim.dist(p, Sim.ll(100.0, 20.0)) < 0.5 && Math.abs(h - 90) < 2)
        val (e, _) = ArrowMotion.walk(pts, 1, Sim.ll(100.0, 70.0), 50.0)
        assertTrue("Se pasó del final de la ruta", Sim.dist(e, Sim.ll(100.0, 80.0)) < 0.5)
        val (b, _) = ArrowMotion.walk(pts, 0, Sim.ll(50.0, 0.0), 20.0, forward = false)
        assertTrue(Sim.dist(b, Sim.ll(30.0, 0.0)) < 0.5)
    }

    @Test fun sinRuta_adelantaPorLaCalle_sinSalirse() {
        RoadMatcher.clearAll()
        fun s(vararg a: Pair<Double, Double>) = a.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
        RoadMatcher.addLines(listOf(s(0.0 to 0.0, 100.0 to 0.0, 100.0 to 200.0)), Sim.LAT0, Sim.LNG0)
        var t = 0L
        for (n in 40..90 step 10) { t += 1000; val g = Sim.ll(n.toDouble(), 3.0); RoadMatcher.match(g.latitude, g.longitude, 5f, 10f, 0f, t) }
        val p = RoadMatcher.ahead(25.0)!!.first
        assertTrue("Se salió de la calle: ${Sim.north(p)}, ${Sim.east(p)}", Sim.dist(p, Sim.ll(100.0, 15.0)) < 2)
    }
}
