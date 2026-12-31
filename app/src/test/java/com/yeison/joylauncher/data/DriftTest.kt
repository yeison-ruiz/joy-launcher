package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

/**
 * El viaje que grabó la caja negra el 30 de diciembre, imitado: el GPS de la pantalla dice "5 m de error" y va corrido 20, 40 y hasta 80 m,
 * por ratos y parejo. (El viaje de verdad no está aquí porque este código es público.) Se corre todo lo que corre la app: seguidor de
 * calles, avance en la ruta y el carro que se dibuja, cuadro por cuadro.
 */
class DriftTest {
    private class Out(val outside: Double, val near: Double, val falseLeft: Int, val found: List<Int>, val old: Double)

    private fun ride(seed: Long, sigma: Double, route: Boolean, leaveAt: Int = -1): Out {
        val c = City(seed); val fixes = c.drive(360, sigma); RoadMatcher.clearAll()
        val motion = MapMotion(); val arrow = ArrowMotion(); val lock = RouteLock()
        // La ruta es por donde de verdad se maneja; si [leaveAt], en ese segundo la ruta sigue derecho y el carro no
        fun line(from: Int): List<LatLng> {
            val p = ArrayList<LatLng>(); val end = if (leaveAt > from) leaveAt else fixes.size
            for (i in from until end) Sim.ll(fixes[i].n, fixes[i].e).let { if (p.isEmpty() || Sim.dist(p.last(), it) > 1) p += it }
            if (leaveAt > from) { val a = fixes[leaveAt - 1]; val h = Math.toRadians((a.dir ?: 0f).toDouble() + 90); for (k in 1..20) p += Sim.ll(a.n + k * 30 * Math.cos(h), a.e + k * 30 * Math.sin(h)) }
            return p
        }
        var geo = if (route) RouteGeometry(line(0), emptyList()) else null; var tr = geo?.let { RouteTracker(it) }; var al = geo?.let { RouteAlign(it) }
        RoadMatcher.follow(geo)
        var outside = 0; var frames = 0; var near = 0; var secs = 0; var falseLeft = 0; var lastLeft = -99; var at0 = 0.0; val found = ArrayList<Int>(); var qn = 1e9; var qe = 0.0; var rawOut = 0
        for ((i, f) in fixes.withIndex()) {
            val at = i * 1000L; val now = at + 120; val p = Sim.ll(f.gn, f.ge); val v = f.v.toFloat(); val moving = v > 1.5f
            if (hypot(f.gn - qn, f.ge - qe) > 40) { RoadMatcher.addLines(c.around(f.gn, f.ge, 220.0), p.latitude, p.longitude); qn = f.gn; qe = f.ge; al?.update(0.0, RoadMatcher.roads!!) }
            RoadMatcher.follow(geo, at0)
            val m = RoadMatcher.read(p.latitude, p.longitude, 5f, v, f.dir, at)
            val r = if (m != null) tr?.update(m.first, m.second.toFloat(), 5f, at, v, street = true) else tr?.update(p, f.dir, 5f, at, v)
            at0 = r?.progress?.along ?: 0.0
            if (r?.leftRoute == true && i - lastLeft > 12) { lastLeft = i
                if (leaveAt < 0 || i < leaveAt) falseLeft++ else if (found.isEmpty()) found += i - leaveAt
                val from = i; val q = ArrayList<LatLng>(); for (k in from until fixes.size) Sim.ll(fixes[k].n, fixes[k].e).let { if (q.isEmpty() || Sim.dist(q.last(), it) > 1) q += it }
                if (q.size > 2) { geo = RouteGeometry(q, emptyList()); tr = RouteTracker(geo); al = RouteAlign(geo).also { a -> a.update(0.0, RoadMatcher.roads!!) }; RoadMatcher.follow(geo) } else tr!!.rerouted()
            }
            val pr = r?.progress; val plan = arrow.plan(at, now, v); val a = al
            if (lock.onRoute(pr) && a != null) a.metersOf(pr!!)?.let { motion.follow(now, a, (it + plan.meters).coerceAtMost(a.total), 18.0, plan.durationMs) }
            else if (m != null) { val (s, h) = (if (moving) RoadMatcher.ahead(plan.meters) else null) ?: m; val q = arrow.noReverse(s, h)
                motion.go(now, CarPose(q.latitude, q.longitude, h), 18.0, plan.durationMs, if (motion.ready) motion.car(now).let { RoadMatcher.way(LatLng(it.lat, it.lng), it.heading, q, h) } else null, true) }
            if (i < 10 || !motion.ready) continue
            val g = RoadMatcher.roads!!
            fun gap(q: LatLng): Double { val x = g.x(q.longitude); val y = g.y(q.latitude); return g.near(x, y, 80.0).minOfOrNull { e -> val s = e.project(x, y); hypot(e.x(s) - x, e.y(s) - y) } ?: 80.0 }
            var first: CarPose? = null
            for (k in 0..9) { frames++; val q = motion.car(now + k * 100); if (first == null) first = q; if (gap(LatLng(q.lat, q.lng)) > 6) outside++ }
            if (gap(p) > 12) rawOut++
            secs++; val q = first!!; if (Sim.dist(LatLng(q.lat, q.lng), Sim.ll(f.n, f.e)) < 45) near++
        }
        RoadMatcher.clearAll()
        return Out(100.0 * outside / frames, 100.0 * near / secs, falseLeft, found, 100.0 * rawOut / secs)
    }

    @Test fun conGpsCorrido_elCarroNoSeSaleDeLaCalle() {
        for (route in listOf(false, true)) for (s in listOf(15.0, 28.0)) {
            val o = (1L..12L).map { ride(it, s, route) }
            println("OK? ${if (route) "con ruta" else "sin ruta"}, GPS corrido ~${s.toInt()} m: fuera de la calle ${"%.2f".format(o.map { it.outside }.average())} % (el GPS solo: ${o.map { it.old }.average().toInt()} %), en su sitio ${o.map { it.near }.average().toInt()} %, recalculó sin deber ${o.sumOf { it.falseLeft }}")
            assertTrue("Fuera de la calle: ${o.map { it.outside }}", o.map { it.outside }.average() < 0.5)
            if (route) { assertTrue("Recalculó sin deber: ${o.map { it.falseLeft }}", o.sumOf { it.falseLeft } <= (if (s < 20) 2 else 30)); assertTrue("En su sitio ${o.map { it.near }}", o.map { it.near }.average() > (if (s < 20) 95 else 78)) }
        }
    }

    @Test fun siCogesPorOtraCalle_seDaCuentaPronto() {
        val o = (1L..14L).map { ride(it, 20.0, true, 150) }; val t = o.flatMap { it.found }.sorted()
        println("OK? desvío: se dio cuenta en ${t.size} de ${o.size}, en ${t} s, falsos antes ${o.sumOf { it.falseLeft }}")
        assertTrue("$t", t.size >= 12 && t[t.size / 2] <= 10); assertTrue(o.map { it.outside }.average() < 0.6)
    }

    /** El segundo viaje grabado: en doble calzada el GPS caía del otro lado y el carro se iba por la contravía. */
    @Test fun dobleCalzada_vaPorLaSuya() {
        fun l(vararg q: Pair<Double, Double>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
        for (seed in 1L..10L) {
            RoadMatcher.clearAll(); val r = java.util.Random(seed)
            // Dos calzadas a 11 m, con retornos cada 200 m; se va hacia el norte por la del oriente
            val lines = (0 until 10).flatMap { k -> listOf(l(k * 200.0 to 11.0, (k + 1) * 200.0 to 11.0), l((k + 1) * 200.0 to 0.0, k * 200.0 to 0.0), l(k * 200.0 to 0.0, k * 200.0 to 11.0)) }
            val single = lines.indices.filterTo(HashSet()) { it % 3 != 2 }
            var wrong = 0; var all = 0
            for (t in 0..95) {
                val n = 20 + t * 10.0; val off = -30 * Math.sin(t / 30.0)      // se corre hasta 30 m hacia la otra calzada
                val p = Sim.ll(n + r.nextGaussian() * 2, 11 + off + r.nextGaussian() * 2)
                if (t % 5 == 0) RoadMatcher.addLines(lines, p.latitude, p.longitude, single)
                val m = RoadMatcher.read(p.latitude, p.longitude, 5f, 10f, (r.nextGaussian() * 6).toFloat().mod(360f), t * 1000L) ?: continue
                if (t > 5) { all++; if (Sim.east(m.first) < 6 || RoadGraph.turn(m.second, 0.0) > 90) wrong++ }
            }
            assertTrue("Viaje $seed: $wrong de $all en contravía", all > 80 && wrong <= 3)
        }
        RoadMatcher.clearAll()
    }
}
