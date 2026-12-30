package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test
import java.util.Random

/** "Debe seguir siempre la línea": viajes simulados por una ruta con esquinas, mirando el carro cuadro por cuadro, como se dibuja. */
class RailTest {
    /** Ruta en escalera: cuadras de 100 m con esquinas de 90 grados. En medio de cada cuadra hay casas y parques. */
    private val corners = (0..24).map { i -> Sim.ll(((i + 1) / 2) * 100.0, (i / 2) * 100.0) }
    private val geo = RouteGeometry(RouteShape.polish(corners).points, emptyList())

    private class Ride(val worst: Double, val rerouted: Boolean, val back: Double, val late: Double)
    private data class Gps(val acc: Float, val dn: Double, val de: Double, val lost: Boolean = false)

    private fun ride(seed: Long, kmh: Double = 40.0, gps: (Int, Random) -> Gps): Ride {
        val r = Random(seed); val align = RouteAlign(geo); val tr = RouteTracker(geo); val lock = RouteLock(); val arrow = ArrowMotion(); val motion = MapMotion()
        val v = kmh / 3.6; var worst = 0.0; var rerouted = false; var back = 0.0; var late = 0.0; var prev = -1.0; val drawn = RouteGeometry(align.line(0.0), emptyList())
        for (s in 1..(geo.total / v - 3).toInt()) {
            val now = s * 1000L; val true0 = geo.at(s * v, 0.0); val g = gps(s, r)
            if (!g.lost) {
                val p = LatLng(true0.snapped.latitude + g.dn / 110_540, true0.snapped.longitude + g.de / 111_000)
                val res = tr.update(p, true0.bearing, g.acc, now, v.toFloat())!!
                rerouted = rerouted || res.leftRoute
                val plan = arrow.plan(now, now + 150, v.toFloat())
                if (lock.onRoute(res.progress)) motion.follow(now + 150, align, align.metersOf(res.progress)!! + plan.meters, 18.0, plan.durationMs)
                else motion.go(now + 150, CarPose(p.latitude, p.longitude, 0.0), 18.0, plan.durationMs)
            }
            for (f in 0..29) { val t = now + 150 + f * 33; if (!motion.ready) continue
                val c = motion.car(t); val here = geo.progress(LatLng(c.lat, c.lng), 0)!!
                worst = maxOf(worst, drawn.progress(LatLng(c.lat, c.lng), 0)!!.offRouteMeters)
                if (prev >= 0) back = maxOf(back, prev - here.along); prev = here.along
                if (s > 6) late = maxOf(late, Math.abs(here.along - v * (t / 1000.0))) }
        }
        return Ride(worst, rerouted, back, late)
    }
    private fun ok(name: String, x: Ride, late: Double = 40.0) {
        assertFalse("$name: recalculó sin haberte salido", x.rerouted)
        assertTrue("$name: el carro se salió ${x.worst.toInt()} m de la línea", x.worst < 1.0)
        assertTrue("$name: quedó a ${x.late.toInt()} m de donde ibas", x.late < late)
    }

    @Test fun gpsNormal_siempreSobreLaLinea() { for (k in 1L..20L) ok("viaje $k", ride(k) { _, r -> Gps(8f, r.nextGaussian() * 4, r.nextGaussian() * 4) }) }
    @Test fun aCualquierVelocidad() { for (v in listOf(15.0, 30.0, 60.0, 80.0)) ok("$v km/h", ride(3, v) { _, r -> Gps(8f, r.nextGaussian() * 4, r.nextGaussian() * 4) }) }
    /** Entre edificios el GPS jura que está bien y te pone a media cuadra, dentro de una casa. */
    @Test fun gpsCorridoVariosSegundos_noSeMeteEnLasCasas() { for (k in 1L..20L) ok("viaje $k", ride(k) { s, r -> if (s % 30 in 10..16) Gps(12f, 50 + r.nextGaussian() * 5, -50 + r.nextGaussian() * 5) else Gps(8f, r.nextGaussian() * 4, r.nextGaussian() * 4) }, 80.0) }
    /** Se calla unos segundos y al volver vas cuadras adelante: llega por la calle, no atravesando la manzana. */
    @Test fun gpsQueSeCalla_vuelvePorLaCalle() { for (k in 1L..20L) { val x = ride(k) { s, r -> Gps(8f, r.nextGaussian() * 4, r.nextGaussian() * 4, s % 25 in 10..15) }
        assertFalse(x.rerouted); assertTrue("Viaje $k: atravesó ${x.worst.toInt()} m por fuera de la línea", x.worst < 1.0) } }
    @Test fun gpsImpreciso_siempreSobreLaLinea() { for (k in 1L..20L) ok("viaje $k", ride(k) { _, r -> Gps(48f, r.nextGaussian() * 25, r.nextGaussian() * 25) }, 120.0) }

    @Test fun paradoEnElSemaforo_conElGpsPerdido_noTeSaca() {
        val t = RouteTracker(geo); val r = Random(2)
        for (s in 1..20) t.update(geo.at(s * 10.0, 0.0).snapped, null, 6f, s * 1000L, 10f)
        for (s in 21..80) { val x = t.update(LatLng(geo.at(200.0, 0.0).snapped.latitude + (70 + s + r.nextGaussian() * 9) / 110_540, geo.at(200.0, 0.0).snapped.longitude), null, 12f, s * 1000L, 0f)!!
            assertFalse(x.leftRoute); assertFalse(x.progress.left); assertTrue(RouteLock().onRoute(x.progress)) }
    }

    /** Llega la ruta con el tráfico al día, que empieza donde vas: el carro no puede saltar a los metros de la vieja. */
    @Test fun alRefrescarLaRuta_elCarroNoSeMueve() {
        val old = RouteAlign(geo); val m = MapMotion(); val at = geo.at(900.0, 3.0)
        m.follow(0, old, 890.0, 18.0, 1000); m.follow(1000, old, 900.0, 18.0, 1000); m.car(2000)
        val g2 = RouteGeometry(listOf(at.snapped) + geo.points.drop(at.segIndex + 1), emptyList()); val fresh = RouteAlign(g2)
        assertEquals("El avance de la ruta vieja se lee bien en la nueva", 0.0, fresh.metersOf(at)!!, 2.0)
        m.follow(2000, fresh, fresh.metersOf(at)!! + 10, 18.0, 1000)
        for (t in 2000L..3000L step 33) { val c = m.car(t); assertTrue(RouteGeometry.dist(LatLng(c.lat, c.lng), at.snapped) < 12); assertTrue(g2.progress(LatLng(c.lat, c.lng), 0)!!.offRouteMeters < 6) }
        assertNull("Una ruta que no pasa por aquí no dice nada", RouteAlign(RouteGeometry(listOf(Sim.ll(-900.0, 900.0), Sim.ll(-900.0, 2000.0)), emptyList())).metersOf(at))
    }

    /** La ruta vuelve por la calle de al lado: al refrescarse arranca por el principio, no por el pedazo de regreso. */
    @Test fun rutaQueVuelvePorAlLado_arrancaPorElPrincipio() {
        val g = RouteGeometry(listOf(Sim.ll(0.0, 0.0), Sim.ll(1000.0, 0.0), Sim.ll(1000.0, 25.0), Sim.ll(0.0, 25.0), Sim.ll(0.0, -500.0)), emptyList())
        for (h in listOf(0f, null)) assertTrue(RouteTracker(g).update(Sim.ll(20.0, 16.0), h, 15f, 1000, 8f)!!.progress.along < 60)
    }

    @Test fun siDeVerdadTeSales_seSuelta_yAlVolverSePega() {
        val g = RouteGeometry(listOf(Sim.ll(0.0, 0.0), Sim.ll(500.0, 0.0), Sim.ll(500.0, 3000.0)), emptyList()); val t = RouteTracker(g); val lock = RouteLock()
        for (s in 1..50) assertTrue(lock.onRoute(t.update(Sim.ll(s * 10.0, 0.0), 0f, 6f, s * 1000L, 10f)!!.progress))
        var at = -1; for (s in 51..75) { val x = t.update(Sim.ll(s * 10.0, 0.0), 0f, 6f, s * 1000L, 10f)!!; if (x.leftRoute && at < 0) { at = s - 50; t.rerouted() }; assertEquals(at < 0, lock.onRoute(x.progress)) }
        assertTrue("Tardó $at s", at in 5..12)
        for (s in 76..80) assertTrue(lock.onRoute(t.update(Sim.ll(500.0, 300.0 + (s - 75) * 10), 90f, 6f, s * 1000L, 10f)!!.progress))
    }

    // ---- La app se cerró manejando (30 dic): la ruta iba a un punto y volvía justo al mismo ----
    private fun meters(vararg q: Pair<Double, Double>) = q.map { (x, y) -> LatLng(4.55 + y / 110_540.0, -75.66 + x / (111_320.0 * Math.cos(Math.toRadians(4.55)))) }
    private fun List<LatLng>.sane() = all { it.latitude.isFinite() && it.longitude.isFinite() && it.latitude in 4.0..5.0 && it.longitude in -76.0..-75.0 }
    private fun along(p: List<LatLng>) = DoubleArray(p.size).also { for (i in 1 until p.size) it[i] = it[i - 1] + RouteGeometry.dist(p[i - 1], p[i]) }

    @Test fun `ir y volver al mismo punto no cierra la app`() {
        val p = meters(0.0 to 0.0, 40.0 to 0.0, 48.0 to 0.0, 40.0 to 0.0, 40.0 to 60.0, 40.0 to 120.0)
        assertTrue(RouteShape.polish(p).points.sane())
        val t = Track.of(p, along(p)); assertNotNull(t); assertTrue(t!!.line(t.from, t.to).sane())
        val a = RouteAlign(RouteGeometry(p, emptyList())); assertTrue(a.line(0.0).sane())
        var m = 0.0; while (m < a.total) { val c = a.at(m); assertTrue(c.lat.isFinite() && c.lng.isFinite() && c.heading.isFinite()); m += 1 }
    }

    @Test fun `cinco mil rutas raras y ninguna cierra la app`() {
        val r = java.util.Random(172)
        repeat(5000) { n ->
            val q = ArrayList<Pair<Double, Double>>(); q += 0.0 to 0.0; var h = 0.0
            repeat(2 + r.nextInt(30)) {
                val (x, y) = q.last()
                when (r.nextInt(8)) {
                    0 -> q += x to y                                                      // repetido
                    1 -> if (q.size > 1) q += q[q.size - 2]                               // se devuelve al mismo punto
                    2 -> if (q.size > 3) q += q[q.size - 3]
                    3 -> { h += Math.PI; q += x + 9 * Math.sin(h) to y + 9 * Math.cos(h) } // pico
                    4 -> q += x + r.nextDouble() * .5 to y                               // casi encimado
                    else -> { if (r.nextInt(3) == 0) h += (r.nextInt(3) - 1) * Math.PI / 2; val d = 1 + r.nextDouble() * 90; q += x + d * Math.sin(h) to y + d * Math.cos(h) }
                }
            }
            if (q.size < 2) return@repeat                     // la app no dibuja una ruta de un solo punto
            val p = meters(*q.toTypedArray())
            assertTrue("polish $n", RouteShape.polish(p).points.sane())
            Track.of(p, along(p))?.let { t -> assertTrue("curva $n", t.line(t.from, t.to).sane()) }
            val a = RouteAlign(RouteGeometry(p, emptyList()))
            if (n % 5 == 0) a.update(0.0, RoadGraph(listOf(q.map { (x, y) -> doubleArrayOf(4.55 + (y + 4) / 110_540.0, -75.66 + (x + 3) / 110_970.0) }), 4.55, -75.66))
            assertTrue("ruta $n", a.line(0.0).sane()); assertTrue("ruta $n", a.line(a.total / 3, a.total / 2).sane())
            for (k in 0..20) a.at(a.total * k / 20).let { assertTrue("carro $n", it.lat.isFinite() && it.lng.isFinite() && it.heading.isFinite()) }
        }
    }
}
