package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** "Sin ruta el carro se sale de la calle": el viaje completo sin ruta, cuadro por cuadro, como se dibuja. */
class StreetWayTest {
    private fun l(vararg q: Pair<Double, Double>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
    private val cross = RoadGraph(listOf(l(0.0 to 0.0, 900.0 to 0.0), l(300.0 to -300.0, 300.0 to 600.0)), Sim.LAT0, Sim.LNG0)

    @Test fun daLaVueltaPorLaEsquina() {
        val w = StreetWay.between(cross, Sim.ll(290.0, 0.0), 0.0, Sim.ll(300.0, 12.0), 90.0)!!
        assertTrue("No pasó por la esquina", w.any { Sim.dist(it, Sim.ll(300.0, 0.0)) < 1 }); assertEquals(22.0, WayRail(w).length, 1.0)
    }
    @Test fun aUnaCalleSinCamino_noInventaUno() {
        val g = RoadGraph(listOf(l(0.0 to 0.0, 900.0 to 0.0), l(0.0 to 45.0, 900.0 to 45.0)), Sim.LAT0, Sim.LNG0)
        assertNull(StreetWay.between(g, Sim.ll(300.0, 0.0), 0.0, Sim.ll(310.0, 45.0), 0.0))
    }
    @Test fun quietoODevueltaCorta_noFalla() {
        assertNotNull(StreetWay.between(cross, Sim.ll(100.0, 0.0), 0.0, Sim.ll(100.0, 0.0), 0.0))
        assertNotNull(StreetWay.between(cross, Sim.ll(100.0, 0.0), 0.0, Sim.ll(92.0, 0.0), 0.0))
    }

    private class Trip(val off: Double, val worst: Double, val spins: Int)
    /** Barrio simulado con GPS malo. [byStreet] = false: como iba antes, en línea recta. @return % de cuadros con el carro fuera de la calle. */
    private fun ride(sigma: Double, byStreet: Boolean): Trip {
        var off = 0; var all = 0; var worst = 0.0; var spins = 0
        for (seed in 1L..12L) {
            val c = City(seed); RoadMatcher.clearAll(); val motion = MapMotion(); val arrow = ArrowMotion(); var t = 0L; var qn = 1e9; var qe = 0.0
            for (f in c.drive(400, sigma)) {
                t += 1000; val p = Sim.ll(f.gn, f.ge)
                if (hypot(f.n - qn, f.e - qe) > 40) { RoadMatcher.addLines(c.around(f.gn, f.ge, 170.0), p.latitude, p.longitude); qn = f.n; qe = f.e }
                val now = t + 150; val moving = f.v > 1.5; val plan = arrow.plan(t, now, f.v.toFloat())
                val m = RoadMatcher.match(p.latitude, p.longitude, f.acc, f.v.toFloat(), f.dir, t) ?: continue
                val (spot, h) = (if (moving) RoadMatcher.ahead(plan.meters) else null) ?: m
                val at = arrow.noReverse(spot, h)
                if (byStreet) { val path = if (motion.ready) motion.car(now).let { RoadMatcher.way(LatLng(it.lat, it.lng), it.heading, at, h) } else null
                    motion.go(now, CarPose(at.latitude, at.longitude, h), 18.0, plan.durationMs, path, true) }
                else motion.go(now, CarPose(at.latitude, at.longitude, h), 18.0, plan.durationMs)
                val g = RoadMatcher.roads!!; var last = motion.car(now).heading
                for (k in 0..19) { val q = motion.car(now + k * 50); val x = g.x(q.lng); val y = g.y(q.lat)
                    val d = g.near(x, y, 60.0).minOfOrNull { e -> val s = e.project(x, y); hypot(e.x(s) - x, e.y(s) - y) } ?: 60.0
                    all++; if (d > 4) off++; worst = maxOf(worst, d); if (RoadGraph.turn(last, q.heading) > 100) spins++; last = q.heading }
            }
        }
        RoadMatcher.clearAll()
        return Trip(100.0 * off / all, worst, spins)
    }

    @Test fun sinRuta_elCarroNuncaPasaPorEncimaDeLasCasas() {
        for (s in listOf(8.0, 14.0, 20.0)) {
            val old = ride(s, false); val now = ride(s, true)
            println("OK? sin ruta, GPS corrido ${s.toInt()} m: fuera de la calle antes ${"%.2f".format(old.off)} % (hasta ${old.worst.toInt()} m), ahora ${"%.2f".format(now.off)} % (hasta ${now.worst.toInt()} m), giros bruscos ${now.spins}")
            assertTrue("Fuera de la calle ${now.off} %, hasta ${now.worst} m", now.off < 0.2 && now.worst < 14); assertTrue("Dio ${now.spins} giros bruscos", now.spins <= 6)
        }
    }
}
