package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import com.yeison.joylauncher.data.RoadRibbon.Busy
import com.yeison.joylauncher.data.RoadRibbon.JAM
import com.yeison.joylauncher.data.RoadRibbon.SLOW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La ruta pintada como carretera: colores en su sitio, sin huecos, y un asfalto que no se resbala. */
class RoadRibbonTest {
    private val blue = RoadRibbon.color("ice")
    private fun whole(l: List<RoadRibbon.Lane>, from: Double, to: Double) {
        assertEquals(from, l.first().from, 1e-6); assertEquals(to, l.last().to, 1e-6)
        l.zipWithNext { a, b -> assertEquals("Hueco o montado", a.to, b.from, 1e-6) }; assertTrue(l.all { it.to > it.from })
    }
    private fun at(l: List<RoadRibbon.Lane>, m: Double) = l.first { m < it.to }.color

    @Test fun sinTrancon_unSoloColor() { assertEquals(listOf(RoadRibbon.Lane(5.0, 900.0, blue)), RoadRibbon.lanes(5.0, 900.0, emptyList(), blue)) }

    @Test fun cadaTrancon_enSuColor_ySinHuecos() {
        val l = RoadRibbon.lanes(10.0, 2000.0, listOf(Busy(900.0, 1200.0, true), Busy(400.0, 900.0, false)), blue); whole(l, 10.0, 2000.0)
        assertEquals(blue, at(l, 200.0)); assertEquals(SLOW, at(l, 650.0)); assertEquals(JAM, at(l, 1050.0)); assertEquals(blue, at(l, 1500.0))
        assertTrue("El cambio debe ir de a poquitos", l.map { it.color }.toSet().size > 9)
    }

    @Test fun casosRaros_noDejanHuecos() {
        whole(RoadRibbon.lanes(0.0, 500.0, listOf(Busy(0.0, 500.0, true)), blue), 0.0, 500.0)
        whole(RoadRibbon.lanes(0.0, 500.0, listOf(Busy(490.0, 800.0, true)), blue), 0.0, 500.0)
        whole(RoadRibbon.lanes(0.0, 500.0, listOf(Busy(100.0, 300.0, true), Busy(200.0, 250.0, false), Busy(300.5, 306.0, false)), blue), 0.0, 500.0)
        assertTrue(RoadRibbon.lanes(499.9, 500.0, emptyList(), blue).isEmpty())
        val rnd = java.util.Random(7)
        repeat(300) { val from = rnd.nextDouble() * 800; whole(RoadRibbon.lanes(from, 1000.0, List(6) { val a = rnd.nextDouble() * 950; Busy(maxOf(a, from), maxOf(a, from) + 5 + rnd.nextDouble() * 200, rnd.nextBoolean()) }, blue), from, 1000.0) }
    }

    @Test fun rutaLarga_noSeLlenaDePedacitos() {
        val l = RoadRibbon.lanes(0.0, 260_000.0, (0 until 200).map { Busy(it * 1300.0 + 100, it * 1300.0 + 500, it % 2 == 0) }, blue)
        whole(l, 0.0, 260_000.0); assertTrue("${l.size} pedazos", l.size < 430)
    }

    @Test fun losColoresDeAjustes_sonDistintos() {
        val c = listOf("ice", "pearl", "mint", "lavender").map { RoadRibbon.color(it) }; assertEquals(4, c.toSet().size)
        assertEquals("#808080", RoadRibbon.mix("#000000", "#FFFFFF", 0.502)); assertNotEquals(JAM, SLOW)
    }

    private fun align(n: Int = 400) = RouteAlign(RouteGeometry((0..n).map { LatLng(4.5 + it * 1e-4, -75.6) }, emptyList()))
    private fun List<LatLng>.length() = zipWithNext { a, b -> RouteGeometry.dist(a, b) }.sum()

    @Test fun elAsfaltoDeAtras_empiezaSiempreEnElMismoPunto() {
        val a = align(); val t = RoadTrail(); val first = t.advance(a, 60.0).second.first(); var m = 60.0
        while (m < 330) { m += 11; val (s, past) = t.advance(a, m); assertEquals(m, s, 1e-9); assertEquals("Se corrió el comienzo", first, past.first()); assertEquals(0.0, RouteGeometry.dist(past.last(), a.line(m, m + 50).first()), 0.5) }
        assertTrue(past(t, a, m).zipWithNext { p, q -> q.latitude > p.latitude }.all { it })
    }
    private fun past(t: RoadTrail, a: RouteAlign, m: Double) = t.advance(a, m).second

    @Test fun siElGpsSeDevuelveUnPelo_laViaNoSeDobla_ySiBrincaLejosEmpiezaDeNuevo() {
        val a = align(); val t = RoadTrail(); t.advance(a, 300.0); val (s, p) = t.advance(a, 292.0); assertEquals(300.0, s, 0.0)
        assertTrue(p.zipWithNext { x, y -> y.latitude > x.latitude }.all { it })
        assertTrue(t.advance(a, 1500.0).second.length() < 60); assertTrue(t.advance(a, 100.0).second.length() < 60)
    }

    @Test fun rutaRefrescada_conservaLaViaDeAtras_rutaNuevaNo() {
        val t = RoadTrail(); val a = align(); t.advance(a, 60.0); t.advance(a, 250.0); val before = t.advance(a, 400.0).second
        val fresh = RouteAlign(RouteGeometry((36..400).map { LatLng(4.5 + it * 1e-4, -75.6) }, emptyList()))      // la misma calle, arrancando cerca del carro
        val along = fresh.find(a.at(400.0), 2.0)!!; assertEquals(before.first(), t.advance(fresh, along).second.first())
        val other = RouteAlign(RouteGeometry((0..400).map { LatLng(4.6, -75.6 + it * 1e-4) }, emptyList())); assertTrue(t.advance(other, 10.0).second.all { it.latitude > 4.59 })
    }

    @Test fun enViajeLargo_atrasNoSeAcumula() {
        val a = align(4000); val t = RoadTrail(); var m = 0.0; while (m < 40_000) { m += 12; assertTrue(t.advance(a, m).second.length() < 400) }
        assertTrue("Cortó donde todavía se ve", t.advance(a, m).second.length() > 190)
    }

    @Test fun lasFlechas_quedanClavadas_aunqueAvances_yMiranParaDondeVas() {
        val a = align(); val one = RoadRibbon.arrows(a, 100.0); val two = RoadRibbon.arrows(a, 137.0)
        assertTrue(one.size in 12..18); assertTrue(one.all { kotlin.math.abs(Angle.diff(it.heading, 0.0)) < 1 })
        val shared = two.dropLast(1).filter { it.lat < one.last().lat + 1e-9 }; assertTrue(shared.size > 10)
        for (q in shared) assertTrue("Se corrió una flecha", one.any { RouteGeometry.dist(LatLng(it.lat, it.lng), LatLng(q.lat, q.lng)) < 0.1 })
        assertTrue(RoadRibbon.arrows(a, a.total).size <= 1)
    }

    @Test fun enLaEsquina_noVaFlecha() {
        val pts = RouteShape.polish((0..60).map { LatLng(4.5 + it * 1e-4, -75.6) } + (1..60).map { LatLng(4.506, -75.6 + it * 1e-4) }).points
        val a = RouteAlign(RouteGeometry(pts, emptyList())); val corner = LatLng(4.506, -75.6)
        val l = RoadRibbon.arrows(a, 300.0); assertTrue(l.size > 8); assertTrue(l.none { RouteGeometry.dist(LatLng(it.lat, it.lng), corner) < 6 })
    }

    @Test fun mirarAtras_noMueveLaCurvaPorDondeVaElCarro() {
        val a = align(); a.line(500.0); val was = a.at(560.0); a.behind(100.0, 300.0); assertEquals(was, a.at(560.0)); assertTrue(a.behind(5.0, 5.2).isEmpty())
    }
}
