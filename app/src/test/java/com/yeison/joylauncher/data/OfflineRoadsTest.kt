package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Rutas sin internet con la red de verdad, comparadas con un calculador profesional (OSRM). */
class OfflineRoadsTest {
    private class Trip(val name: String, val from: LatLng, val to: LatLng, val km: Double)
    private val trips = listOf(
        Trip("Virginia a Cartago", LatLng(4.899, -75.882), LatLng(4.746, -75.911), 24.4),
        Trip("Quimbaya a Salento", LatLng(4.6235, -75.7625), LatLng(4.6375, -75.5705), 36.3),
        Trip("Calarca a Armenia", LatLng(4.529, -75.645), LatLng(4.535, -75.6757), 6.4),
        Trip("Aeropuerto a ArmNorte", LatLng(4.454, -75.766), LatLng(4.562, -75.652), 19.7),
        Trip("Filandia a SRosa", LatLng(4.6745, -75.6585), LatLng(4.869, -75.6215), 44.3),
        Trip("Pereira a Virginia", LatLng(4.8143, -75.6946), LatLng(4.899, -75.882), 30.9),
        Trip("SRosa a Dosq", LatLng(4.869, -75.6215), LatLng(4.834, -75.672), 9.8),
        Trip("Circasia a Filandia", LatLng(4.618, -75.636), LatLng(4.6745, -75.6585), 19.0),
        Trip("Pijao a Pereira", LatLng(4.3335, -75.7035), LatLng(4.8143, -75.6946), 79.8),
        Trip("Quimbaya a Pijao", LatLng(4.6235, -75.7625), LatLng(4.3335, -75.7035), 51.7),
        Trip("Cuba a Virginia", LatLng(4.804, -75.735), LatLng(4.899, -75.882), 27.6),
        Trip("Calarca a Dosq", LatLng(4.529, -75.645), LatLng(4.834, -75.672), 50.0),
    )
    companion object { private val roads by lazy { File("src/main/assets/vias.red").inputStream().use { OfflineRoads(it) } }; private val places by lazy { File("src/main/assets/sitios.txt").useLines { OfflinePlaces(it) } } }
    private val armenia = LatLng(4.5350, -75.6757)

    @Test fun midenLoMismoQueElCalculadorProfesional() {
        for (t in trips) { val r = roads.route(t.from, t.to)!!; val km = r.meters / 1000.0
            assertTrue("${t.name}: $km vs ${t.km}", abs(km - t.km) / t.km < .05); assertTrue(r.offline)
            assertTrue("${t.name}: ${r.seconds / 60} min", km / (r.seconds / 3600.0) in 14.0..75.0) }
    }
    @Test fun laLinea_esContinua_yLlega() {
        for (t in trips) { val r = roads.route(t.from, t.to)!!
            assertTrue(RouteGeometry.dist(r.points.first(), t.from) < 150); assertTrue(RouteGeometry.dist(r.points.last(), t.to) < 150)
            val g = RouteGeometry(r.points, r.steps); assertTrue(abs(g.total - r.meters) < 30)
            // Cada giro queda sobre la ruta y en orden
            var last = -1; for (s in g.stepIdx) { assertTrue(s >= last); last = s }; for (s in r.steps) assertTrue(r.points.any { RouteGeometry.dist(it, s.start) < 1 }) }
    }
    @Test fun calarcaArmenia_dosRotondas_segundaSalida() {
        val s = roads.route(LatLng(4.5290, -75.6450), armenia)!!.steps.map { it.instruction }
        assertEquals(2, s.count { it.startsWith("En la rotonda, toma la segunda salida hacia Calle 20") }); assertEquals("Gira a la izquierda hacia Calle 18", s[s.size - 2])
        assertTrue(s.last().startsWith("Gira a la izquierda hacia Avenida Guillermo León Valencia"))
    }
    @Test fun andando_noTeDevuelve() {
        // Autopista del Café hacia Pereira: con rumbo norte, la ruta a Armenia no puede arrancar en contravía
        val p = LatLng(4.5952, -75.6411); val to = armenia
        for (h in listOf(10f, 190f)) { val r = roads.route(p, to, h)!!; val b = RouteGeometry.bearing(r.points[0], r.points.first { RouteGeometry.dist(it, r.points[0]) > 15 })
            assertTrue("rumbo $h salió a $b", CameraWatch.gap(h.toDouble(), b.toDouble()) < 60) }
    }
    @Test fun sitiosPegados_yLejos() {
        val near = roads.route(armenia, LatLng(4.5353, -75.6760))!!; assertTrue(near.meters < 1500); assertTrue(near.points.size >= 2)
        assertNull(roads.route(armenia, LatLng(4.65, -74.10)))
    }
    @Test fun esRapido() { roads.route(trips[0].from, trips[0].to); val t0 = System.nanoTime(); roads.route(LatLng(4.2065, -75.7905), LatLng(5.0740, -75.9640)); assertTrue((System.nanoTime() - t0) / 1e9 < 3) }
    @Test fun laVozGrabada_sabeDecirLosGiros() {
        val s = RecordedScript(File("src/main/assets/voz7.lista").readLines().mapTo(HashSet()) { it.substringBefore('|') }); var all = 0; var street = 0
        for (t in trips) for (st in roads.route(t.from, t.to)!!.steps.drop(1)) { val p = s.plan(st.instruction); assertNotNull(st.instruction, p); all++; if (p!!.exact) street++ }
        assertTrue("$street de $all", street * 10 > all * 6)
    }

    @Test fun esquinas() {
        assertEquals("Calle 50" to "Carrera 19", OfflinePlaces.corner("calle 50 con carrera 19")); assertEquals("Carrera 14" to "Calle 21", OfflinePlaces.corner("cra 14 con cl 21")); assertNull(OfflinePlaces.corner("estadio centenario"))
        val c = roads.corner("Calle 21", "Carrera 14", armenia)!!; assertTrue(RouteGeometry.dist(c, armenia) < 1500)
    }
    @Test fun buscarSinInternet() {
        fun first(q: String) = places.search(q, armenia).first()
        assertTrue(RouteGeometry.dist(first("Salento").latLng, LatLng(4.6375, -75.5705)) < 2500); assertTrue(RouteGeometry.dist(first("el aeropuerto el eden").latLng, LatLng(4.4528, -75.7664)) < 3000)
        assertTrue(first("parque del cafe").name.contains("Café", true)); assertTrue(places.search("xyzw qqq", armenia).isEmpty())
        val g = places.nearby("gasolinera", armenia); assertTrue(g.size >= 5); assertTrue(g.zipWithNext().all { (a, b) -> RouteGeometry.dist(a.latLng, armenia) <= RouteGeometry.dist(b.latLng, armenia) + 30 }); assertTrue(g.all { it.address.startsWith("Bomba") })
        assertTrue(places.nearby("farmacias", armenia).isNotEmpty())
        assertTrue(first("terminal de armenia").name, first("terminal de armenia").name.startsWith("Terminal de Transportes")); assertEquals("Terminal de Transportes de Pereira", first("terminal de pereira").name); assertEquals("Parque Nacional del Café", first("parque del café").name); assertEquals("Valle de Cocora", first("valle de cocora").name)
        assertEquals("cafe nono 50 b", OfflineRoads.plain("  Café  Ñoño, #50-B. ")); val t0 = System.nanoTime(); repeat(20) { places.search("terminal de armenia", armenia) }; assertTrue((System.nanoTime() - t0) / 1e6 / 20 < 120)
    }
}

class RoadMarksTest {
    private val all = File("src/main/assets/senales.txt").useLines { RoadMarks.parse(it) }
    private val hump = RoadMark(RoadMark.Kind.HUMP, 4.5350, -75.6757)
    private fun south(m: Double) = 4.5350 - m / 110_540
    @Test fun laLista() { assertTrue(all.count { it.kind == RoadMark.Kind.LIGHT } > 250); assertTrue(all.count { it.kind == RoadMark.Kind.HUMP } > 700); assertTrue(all.all { it.lat in 4.0..5.6 && it.lng in -76.3..-75.3 }) }
    @Test fun seVeYSeDiceUnaVez_siVasRapido() {
        val w = HumpWatch(listOf(hump)); val r = (140 downTo 0 step 12).mapIndexed { i, m -> w.update(south(m.toDouble()), -75.6757, 0f, 45, 100_000L + i * 1000) }
        assertEquals(listOf("Policía acostado adelante."), r.mapNotNull { it.voice }); assertTrue(r.count { it.ahead != null } >= 5); assertNull(r.last().ahead)
    }
    @Test fun despacio_soloSeVe_yQuieto_nada() { val w = HumpWatch(listOf(hump)); val s = w.update(south(50.0), -75.6757, 0f, 28, 0); assertNull(s.voice); assertEquals(50, s.ahead!!.meters); assertNull(w.update(south(50.0), -75.6757, 0f, 5, 0).ahead) }
    @Test fun barrioLlenoDeResaltos_noSeVuelveCansón() { val l = (0..9).map { hump.copy(lat = 4.5350 + it * 60 / 110_540.0) }; val w = HumpWatch(l)
        assertEquals(1, (0..40).count { i -> w.update(south(100.0 - i * 12), -75.6757, 0f, 43, 50_000L + i * 900).voice != null }) }
    @Test fun elDeLaOtraCalle_oElDeAtras_noCuenta() { val w = HumpWatch(listOf(hump)); assertNull(w.update(south(60.0), -75.6757 + 30 / 111_000.0, 0f, 45, 0).ahead); assertNull(w.update(south(60.0), -75.6757, 180f, 45, 0).ahead) }
    @Test fun aviso() { val n = RoadNotice.of(null, false, 42, 60, HumpWatch.Ahead(80, false))!!; assertEquals("Policía acostado", n.title); assertEquals("A 80 m", n.detail)
        assertTrue(RoadNotice.of(null, true, 75, 60, HumpWatch.Ahead(80, false))!!.red) }       // ir pasado importa más
    @Test fun porVoz() {
        for (s in listOf("aquí hay un policía acostado", "marca un resalto", "hay un policía acostado aquí")) assertTrue(s, CommandParser.parse(s) is Command.MarkHump)
        for (s in listOf("quita el policía acostado", "ya no hay resalto")) assertTrue(s, CommandParser.parse(s) is Command.RemoveHump)
        assertTrue(CommandParser.parse("aquí hay una cámara") is Command.MarkCamera)
        val s = RecordedScript(File("src/main/assets/voz7.lista").readLines().mapTo(HashSet()) { it.substringBefore('|') })
        for (t in listOf("Ojo, batea adelante.", "Policía acostado adelante.", "Listo, guardé el policía acostado. Te aviso la próxima vez", "Listo, quité ese policía acostado", "No tengo policías acostados cerca de aquí")) assertTrue(t, s.plan(t)?.exact == true)
    }
}
