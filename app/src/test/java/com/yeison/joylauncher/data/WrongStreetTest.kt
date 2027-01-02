package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test

/** El 1 de enero el carro se quedó amarrado a una calle a 100 m del GPS. Nombres y calles inventados: los viajes reales no se suben. */
class WrongStreetTest {
    private fun l(vararg q: Pair<Double, Double>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
    private fun off(p: com.google.android.gms.maps.model.LatLng, e: Double) = RouteGeometry.dist(p, com.google.android.gms.maps.model.LatLng(p.latitude, Sim.ll(0.0, e).longitude))

    /** Dos calles paralelas a [gap] metros, sin esquina cerca. Arranca con el GPS en la mala y a los 6 s se acomoda en la buena. */
    private fun stuck(gap: Double): Int {
        RoadMatcher.clearAll(); val o = Sim.ll(0.0, 0.0)
        RoadMatcher.addLines(listOf(l(-300.0 to 0.0, 1200.0 to 0.0), l(-300.0 to gap, 1200.0 to gap)), o.latitude, o.longitude)
        for (s in 0..40) { val p = Sim.ll(s * 9.0, if (s < 6) gap else 4.0); val m = RoadMatcher.match(p.latitude, p.longitude, 5f, 9f, 0f, 100_000L + s * 1000L)
            if (s >= 6 && m != null && off(m.first, 0.0) < 10) return s - 6 }
        return 99
    }
    @Test fun calleEquivocadaLejos_laSueltaRapido() { for (g in listOf(80.0, 100.0, 130.0)) stuck(g).let { assertTrue("a $g m tardó $it s", it <= 8) } }

    @Test fun gpsCorridoMediaCuadra_sigueEnTuCalle() {
        RoadMatcher.clearAll(); val o = Sim.ll(0.0, 0.0)
        RoadMatcher.addLines(listOf(l(-300.0 to 0.0, 1200.0 to 0.0), l(-300.0 to 70.0, 1200.0 to 70.0)), o.latitude, o.longitude)
        for (s in 0..60) { val p = Sim.ll(s * 9.0, minOf(s * 2.0, 30.0)); val m = RoadMatcher.match(p.latitude, p.longitude, 5f, 9f, 0f, 100_000L + s * 1000L)!!; assertTrue("se pasó en $s", off(m.first, 0.0) < 10) }
    }

    private val north = RouteGeometry((0..1500 step 10).map { Sim.ll(it.toDouble(), 0.0) }, emptyList())
    /** Va 200 m por la ruta y coge otra calle. Segundos hasta darse cuenta. */
    private fun leave(heading: Float, at: (Int) -> Pair<Double, Double>): Int {
        val t = RouteTracker(north); for (s in 0..20) Sim.ll(s * 10.0, 0.0).let { t.update(it, 0f, 5f, 1000L + s * 1000, 10f, street = true) }
        for (s in 1..40) { val (n, e) = at(s); if (t.update(Sim.ll(n, e), heading, 5f, 21_000L + s * 1000, 10f, street = true)!!.leftRoute) return s }
        return 99
    }
    @Test fun volteasteEnUnaEsquina_seDaCuentaDeUna() { val s = leave(90f) { 200.0 to it * 10.0 }; assertTrue("$s s", s <= 6) }
    @Test fun porLaParalela_esperaPeroNoTeIgnora() { val s = leave(0f) { 200.0 + it * 10 to 70.0 }; assertTrue("$s s", s in 6..10) }
    @Test fun brincoCortoALaParalela_noCambiaLaRuta() { assertEquals(99, leave(0f) { if (it in 3..7) 200.0 + it * 10 to 70.0 else 200.0 + it * 10 to 0.0 }) }
}
