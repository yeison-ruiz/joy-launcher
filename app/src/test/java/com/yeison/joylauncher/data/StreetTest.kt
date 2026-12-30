package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/** Reportado manejando en Armenia (27 dic, v1.128). */
class StreetTest {
    // ---- "Sin ruta el carrito brinca mucho, no va por la misma calle" ----

    private class Score(val wrong: Double, val jumps: Double)
    private fun ride(sigma: Double, seeds: LongRange = 1L..20L, dir: Boolean = true): Score {
        var wrong = 0; var all = 0; var jumps = 0
        for (seed in seeds) {
            val c = City(seed); RoadMatcher.clearAll(); var t = 0L; var qn = 1e9; var qe = 0.0; var prev: Pair<Double, Double>? = null
            for (f in c.drive(600, sigma)) {
                t += 1000; val p = Sim.ll(f.gn, f.ge)
                if (hypot(f.n - qn, f.e - qe) > 40) { RoadMatcher.addLines(c.around(f.gn, f.ge, 170.0), p.latitude, p.longitude); qn = f.n; qe = f.e }
                val m = RoadMatcher.match(p.latitude, p.longitude, f.acc, f.v.toFloat(), if (dir) f.dir else null, t)
                if (t < 15_000) continue
                all++
                if (m == null) { wrong++; prev = null; continue }
                val s = Sim.north(m.first) to Sim.east(m.first)
                if (hypot(s.first - f.n, s.second - f.e) > 35) wrong++
                prev?.let { if (hypot(it.first - s.first, it.second - s.second) > f.v * 1.6 + 22) jumps++ }; prev = s
            }
        }
        RoadMatcher.clearAll()
        val n = seeds.count()
        println("OK? \"calles\" GPS corrido ${sigma.toInt()} m: en otra calle ${"%.1f".format(100.0 * wrong / all)} %, brincos cada 10 min ${"%.1f".format(jumps.toDouble() / n)}")
        return Score(100.0 * wrong / all, jumps.toDouble() / n)
    }

    @Test fun gpsNormal_ningunBrinco() { val r = ride(8.0); assertTrue("${r.wrong} % en otra calle, ${r.jumps} brincos", r.wrong < 0.3 && r.jumps < 0.4) }
    @Test fun gpsMalo_casiNuncaCambiaDeCalle() { val r = ride(14.0); assertTrue("${r.wrong} % en otra calle, ${r.jumps} brincos", r.wrong < 1.0 && r.jumps < 1.0) }
    @Test fun gpsMuyMalo_siguePorTuCalle() { val r = ride(20.0); assertTrue("${r.wrong} % en otra calle, ${r.jumps} brincos", r.wrong < 3.5 && r.jumps < 2.0) }

    @Test fun unaParalelaSinEsquina_nuncaSeLaRoba() {
        RoadMatcher.clearAll()
        fun l(vararg q: Pair<Double, Double>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
        RoadMatcher.addLines(listOf(l(0.0 to 0.0, 1500.0 to 0.0), l(0.0 to 45.0, 1500.0 to 45.0)), Sim.LAT0, Sim.LNG0)
        var t = 0L
        for (n in 20..1400 step 10) { t += 1000
            val drift = if (n in 400..700) 32.0 else 3.0      // 30 segundos con el GPS encima de la otra
            val p = Sim.ll(n.toDouble(), drift); val m = RoadMatcher.match(p.latitude, p.longitude, 18f, 10f, 0f, t)!!.first
            assertTrue("A los $n m se pasó a la paralela", abs(Sim.east(m)) < 5) }
        RoadMatcher.clearAll()
    }

    @Test fun siVolteas_volteaContigo() {
        RoadMatcher.clearAll()
        fun l(vararg q: Pair<Double, Double>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
        RoadMatcher.addLines(listOf(l(0.0 to 0.0, 900.0 to 0.0), l(300.0 to -300.0, 300.0 to 600.0)), Sim.LAT0, Sim.LNG0)
        var t = 0L; var late = 0
        for (i in 1..80) { t += 1000; val s = i * 8.0; val (n, e) = if (s < 300) s to 0.0 else 300.0 to s - 300
            val p = Sim.ll(n + 5, e - 6); val m = RoadMatcher.match(p.latitude, p.longitude, 10f, 8f, if (s < 300) 0f else 90f, t)!!.first
            if (Sim.dist(m, Sim.ll(n, e)) > 25) late++ }
        assertTrue("Demoró $late s en voltear", late <= 3); RoadMatcher.clearAll()
    }

    // ---- "Iba por la calle 50 y me tiró por la 39, normalito, como si fuera por ahí" ----

    /** La ruta voltea en 500; tú sigues derecho. */
    private val turning = RouteGeometry((0..500 step 5).map { Sim.ll(it.toDouble(), 0.0) } + (5..3000 step 5).map { Sim.ll(500.0, it.toDouble()) }, emptyList())
    private fun straightOn(acc: (Int) -> Float, blind: Boolean = false): Int {
        val t = RouteTracker(turning); val r = java.util.Random(4)
        for (i in 1..50) t.update(Sim.ll(i * 10.0, 0.0), 0f, 8f, i * 1000L, 10f)
        for (i in 51..140) { val a = acc(i); val s = if (a > 30) 12.0 else 3.0
            if (t.update(Sim.ll(i * 10.0 + r.nextGaussian() * s, r.nextGaussian() * s), 0f, a, i * 1000L, 10f, blind)!!.leftRoute) return i - 50 }
        return -1
    }

    @Test fun teSalesConElGpsImpreciso_siSeDaCuenta() { val s = straightOn({ 48f }); assertTrue("Siguió por la otra calle ($s)", s in 8..24) }
    @Test fun gpsQueVaYViene_tambienSeDaCuenta() { val s = straightOn({ if (it % 5 == 0) 9f else 45f }); assertTrue("Siguió por la otra calle ($s)", s in 6..24) }
    @Test fun gpsBueno_seDaCuentaRapido() { val s = straightOn({ 8f }); assertTrue("$s s", s in 5..12) }
    @Test fun aCiegas_noInventaQueTeSaliste() = assertEquals(-1, straightOn({ 45f }, blind = true))

    @Test fun impreciso_peroSobreLaRuta_noRecalcula() {
        for (seed in 1L..30L) { val t = RouteTracker(turning); val r = java.util.Random(seed)
            for (i in 1..200) { val s = i * 10.0; val (n, e) = if (s < 500) s to 0.0 else 500.0 to s - 500
                assertFalse("Recalculó sin haberte salido", t.update(Sim.ll(n + r.nextGaussian() * 25, e + r.nextGaussian() * 25), null, 50f, i * 1000L, 10f)!!.leftRoute) } }
    }

    // ---- "En la curva dibuja como un triángulo", "por la calle que no es" ----

    private fun maxTurn(p: List<LatLng>) = (1 until p.size - 1).maxOf { RoadGraph.turn(RouteGeometry.bearing(p[it - 1], p[it]).toDouble(), RouteGeometry.bearing(p[it], p[it + 1]).toDouble()) }

    @Test fun lasEsquinasSalenRedondas_ySinPicos() {
        val raw = listOf(0.0 to 0.0, 294.0 to 0.0, 303.0 to 0.0, 294.0 to 1.0, 294.0 to 150.0, 294.0 to 150.2, 400.0 to 260.0).map { Sim.ll(it.first, it.second) }
        val r = RouteShape.polish(raw)
        assertTrue("Quedó un quiebre de ${maxTurn(r.points).toInt()}°", maxTurn(r.points) < 20)
        assertEquals(raw.first(), r.points.first()); assertEquals(raw.last(), r.points.last())
        for (p in r.points) assertTrue("Se salió de la calle", (0 until raw.size - 1).minOf { RouteGeometry.segDist(p, raw[it], raw[it + 1]).first } < 7)
        assertEquals(raw.size, r.index.size); for (i in 1 until r.index.size) assertTrue(r.index[i] >= r.index[i - 1])
        for (i in raw.indices) assertTrue("El tráfico quedó corrido", Sim.dist(raw[i], r.points[r.index[i]]) < 16)
    }

    @Test fun rutasCortas_noFallan() {
        for (k in 0..3) { val raw = (0 until k).map { Sim.ll(it * 0.1, 0.0) }; assertEquals(k, RouteShape.polish(raw).index.size) }
    }

    @Test fun laRutaQuedaCentradaEnLaCalleDibujada() {
        fun l(vararg q: Pair<Double, Double>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
        val g = RoadGraph(listOf(l(-100.0 to 0.0, 600.0 to 0.0), l(300.0 to -200.0, 300.0 to 700.0), l(150.0 to -200.0, 150.0 to 200.0)), Sim.LAT0, Sim.LNG0)
        val google = RouteShape.polish(listOf(0.0 to -8.0, 294.0 to -8.0, 294.0 to 600.0).map { Sim.ll(it.first, it.second) }).points
        val a = RouteAlign(RouteGeometry(google, emptyList()))
        for (m in 0..800 step 70) a.update(m.toDouble(), g)
        val line = a.line(0.0)
        for (p in line) { val n = Sim.north(p); val e = Sim.east(p)
            assertTrue("Quedó a un lado de la calle (n ${n.toInt()}, e ${e.toInt()})", minOf(abs(e), abs(n - 300)) < 5) }
        val mid = line.filter { Sim.north(it) in 60.0..240.0 }; assertTrue(mid.all { abs(Sim.east(it)) < 1.5 }); assertTrue("No pasa por la esquina", line.minOf { Sim.dist(it, Sim.ll(300.0, 0.0)) } < 8)
        assertTrue("El corrimiento dejó un quiebre", maxTurn(line) < 25)
    }

    /** Una vía de conjunto con curvas: Google la trae corrida y con ondas, y al lado hay otra vía y un parqueadero. */
    private fun winding(shift: Double, wave: Double, k: Double = 1.0): Pair<RouteAlign, (LatLng) -> Double> {
        fun road(s: Double) = s to 45 * sin(s / 70) * k
        val street = (0..60).map { road(it * 10.0) }
        fun l(q: List<Pair<Double, Double>>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
        val g = RoadGraph(listOf(l(street), l(street.map { it.first + 4 to it.second + 24 }), l(listOf(road(200.0), 205.0 to road(200.0).second - 40)), l(listOf(road(330.0), 322.0 to road(330.0).second + 35))), Sim.LAT0, Sim.LNG0)
        val google = (0..75).map { i -> val s = i * 8.0; road(s).let { Sim.ll(it.first + wave * sin(s / 9), it.second + shift + wave * sin(s / 13)) } }
        val a = RouteAlign(RouteGeometry(RouteShape.polish(google).points, emptyList()))
        for (m in 0..600 step 40) a.update(m.toDouble(), g)
        val pts = street.map { Sim.ll(it.first, it.second) }
        return a to { p: LatLng -> (0 until pts.size - 1).minOf { RouteGeometry.segDist(p, pts[it], pts[it + 1]).first } }
    }

    @Test fun viaDeConjuntoConCurvas_laLineaVaPorLaCalle_noPorElAnden() {
        for (shift in listOf(0.0, 6.0, -6.0, 9.0, -9.0)) for (wave in listOf(0.0, 2.0)) {
            val (a, off) = winding(shift, wave); val line = a.line(0.0)
            val body = line.filter { Sim.north(it) in 20.0..560.0 }; val worst = body.maxOf { off(it) }
            assertTrue("Corrida $shift, ondas $wave: quedó a ${"%.1f".format(worst)} m", worst < 1.6)
            assertTrue("Ondas en la línea: ${maxTurn(body).toInt()}°", maxTurn(body) < 25)
        }
    }

    @Test fun avenidaDeDosCalzadas_vaPorLaQueVaEnTuSentido() {
        fun l(vararg q: Pair<Double, Double>) = q.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }
        // Subiendo se va por la derecha (oriente, e = 12); la otra calzada (e = 0) baja. Google viene corrido hacia la contraria
        val g = RoadGraph(listOf(l(-50.0 to 12.0, 700.0 to 12.0), l(700.0 to 0.0, -50.0 to 0.0)), Sim.LAT0, Sim.LNG0, setOf(0, 1))
        for (e in listOf(3.0, 6.0, 12.0)) {
            val a = RouteAlign(RouteGeometry((0..60).map { Sim.ll(it * 10.0, e) }, emptyList())); a.update(0.0, g)
            assertTrue("Google en $e: quedó en contravía", a.line(0.0).all { abs(Sim.east(it) - 12) < 1.0 })
        }
        // Una vía mal marcada no debe sacar la ruta de la única calle que hay
        val only = RoadGraph(listOf(l(700.0 to 0.0, -50.0 to 0.0)), Sim.LAT0, Sim.LNG0, setOf(0))
        val a = RouteAlign(RouteGeometry((0..60).map { Sim.ll(it * 10.0, 5.0) }, emptyList())); a.update(0.0, only)
        assertTrue(a.line(0.0).all { abs(Sim.east(it)) < 1.0 })
    }

    // ---- "Se ve toda chueca, como si la hubiera hecho un niño de primaria" ----

    /** El peor quiebre en [span] metros, y cuánto cambia de lado la línea (suma de curvas a un lado y al otro, en grados por 100 m). */
    private fun crooked(p: List<LatLng>, span: Double = 10.0): Pair<Double, Double> {
        val g = RouteGeometry(p, emptyList()); val h = (0..((g.total - span) / 2.5).toInt()).map { val m = it * 2.5; RouteGeometry.bearing(g.at(m, 0.0).snapped, g.at(m + span / 2, 0.0).snapped).toDouble() to RouteGeometry.bearing(g.at(m + span / 2, 0.0).snapped, g.at(m + span, 0.0).snapped).toDouble() }
        return h.maxOf { RoadGraph.turn(it.first, it.second) } to h.sumOf { RoadGraph.turn(it.first, it.second) } / h.size * 100 / span
    }
    /** Como llega de Google: redondeado a cinco decimales (más de un metro) y con puntos muy juntos. */
    private fun google(p: List<Pair<Double, Double>>, r: java.util.Random) = p.map { (n, e) -> Sim.ll(n + r.nextGaussian() * .8, e + r.nextGaussian() * .8).let { LatLng(Math.round(it.latitude * 1e5) / 1e5, Math.round(it.longitude * 1e5) / 1e5) } }

    @Test fun calleCasiRecta_saleDerechita() {
        for (seed in 1L..20L) for (drawn in listOf(false, true)) {
            val r = java.util.Random(seed)
            // La Calle 49: casi recta, con una curva muy abierta. El mapa la trae en pedazos rectos de 40 m, torcidos un metro
            fun road(s: Double) = s to 14 * sin(s / 160)
            val a = RouteAlign(RouteGeometry(google((0..60).map { road(it * 9.0 + r.nextDouble() * 5) }, r), emptyList()))
            if (drawn) { val street = (0..14).map { road(it * 40.0) }.map { Sim.ll(it.first, it.second + r.nextGaussian()) }.map { doubleArrayOf(it.latitude, it.longitude) }; a.update(0.0, RoadGraph(listOf(street), Sim.LAT0, Sim.LNG0)) }
            val line = a.line(20.0, 500.0); val (worst, total) = crooked(line)
            assertTrue("Viaje $seed, calle dibujada $drawn: quiebre de ${"%.1f".format(worst)}°", worst < 5.0)
            assertTrue("Viaje $seed, calle dibujada $drawn: culebrea ${"%.1f".format(total)}° cada 100 m", total < 22)
            for (p in line) assertTrue("Se salió de la calle", abs(Sim.east(p) - road(Sim.north(p)).second) < 3.2)
        }
    }
    @Test fun laEsquinaSigueSiendoEsquina() {
        for (seed in 1L..10L) { val r = java.util.Random(seed)
            val a = RouteAlign(RouteGeometry(google((0..20).map { it * 10.0 to 0.0 } + (1..20).map { 200.0 to it * 10.0 }, r), emptyList())); val line = a.line(0.0)
            assertTrue("Cortó la esquina", line.minOf { Sim.dist(it, Sim.ll(200.0, 0.0)) } < 7); assertTrue("Quedó en punta: ${maxTurn(line).toInt()}°", maxTurn(line) < 25)
            for (p in line) assertTrue("Se metió a la manzana", minOf(abs(Sim.east(p)), abs(Sim.north(p) - 200)) < 6) }
    }
    @Test fun elCarroMiraParaDondeVaLaLinea_yNuncaSeDevuelve() {
        val r = java.util.Random(5); val a = RouteAlign(RouteGeometry(google((0..60).map { it * 9.0 to 14 * sin(it * 9.0 / 160) } + (1..30).map { 540.0 to 14 * sin(540.0 / 160) + it * 8 }, r), emptyList()))
        val g = RouteGeometry(a.line(0.0), emptyList()); var prev = -1.0; var h = a.at(0.0).heading
        for (i in 0..700) { val c = a.at(i.toDouble()); val p = g.progress(LatLng(c.lat, c.lng), 0)!!
            assertTrue("A ${p.offRouteMeters} m de la línea", p.offRouteMeters < .3); assertTrue("Se devolvió", p.along >= prev - .05); prev = p.along
            assertTrue("Giró de golpe en $i", RoadGraph.turn(c.heading, h) < 16); h = c.heading }
    }

    @Test fun elCarroVaSobreLaMismaLinea() {
        val (a, off) = winding(8.0, 2.0)
        val geo = RouteGeometry(a.line(0.0), emptyList())
        for (m in 60..500 step 7) { val p = a.line(m.toDouble()).first(); assertTrue("Carro a ${off(p)} m de la calle", off(p) < 1.6); assertTrue(geo.progress(p, 0)!!.offRouteMeters < 2.5) }
    }

    @Test fun sinCallesEnMemoria_laRutaNoSeMueve() {
        val pts = (0..1000 step 50).map { Sim.ll(it.toDouble(), 0.0) }; val a = RouteAlign(RouteGeometry(pts, emptyList()))
        assertFalse(a.update(0.0, RoadGraph(emptyList(), Sim.LAT0, Sim.LNG0))); assertEquals(pts[4], a.place(pts[4], 200.0))
    }

    @Test fun rutaLarga_noRecargaLaPantalla() {
        val pts = (0..20_000).map { Sim.ll(it * 12.0, 200 * sin(it / 40.0)) }; val geo = RouteGeometry(pts, (0..150).map { Step("", "", pts[it * 130]) })
        val line = RouteAlign(geo).line(0.0); assertTrue("${line.size} puntos", line.size < 9000); assertEquals(pts.last(), line.last())
        for (i in 0..150) assertEquals("La maniobra $i quedó corrida", it(i), geo.stepIdx[i])
    }
    private fun it(i: Int) = i * 130
}
