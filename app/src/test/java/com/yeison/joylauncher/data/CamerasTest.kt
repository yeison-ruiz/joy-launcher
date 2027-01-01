package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.cos

/** Cámaras de fotomultas y aviso de velocidad, con la lista de verdad que va en la app. */
class CamerasTest {
    private val data = File("src/main/assets/camaras.txt").useLines { CameraWatch.parse(it) }
    private val cams = data.first; private val zones = data.second
    private val line = cams.single { CameraWatch.meters(it.lat, it.lng, 4.52958, -75.62851) < 20 }      // bajando de La Línea a Calarcá
    private val zone = zones.single()

    /** Un punto a [m] metros de [from] hacia el rumbo [deg]. */
    private fun off(lat: Double, lng: Double, m: Double, deg: Double) = LatLng(lat + m * cos(Math.toRadians(deg)) / 110_540, lng + m * Math.sin(Math.toRadians(deg)) / (111_320 * cos(Math.toRadians(lat))))
    /** Va derecho hacia la cámara y sigue de largo: una lectura por segundo. */
    private fun drive(w: CameraWatch, lat: Double, lng: Double, from: Double, kmh: Int, side: Double = 0.0): List<Pair<Double, CameraWatch.Say>> = ((700 downTo -300 step maxOf(1, (kmh / 3.6).toInt()))).map { d ->
        val p = off(lat, lng, d.toDouble(), from).let { off(it.latitude, it.longitude, side, from + 90) }; d.toDouble() to w.update(p.latitude, p.longitude, ((from + 180) % 360).toFloat(), kmh) }

    @Test fun laLista_estaCompletaYEsSana() {
        assertTrue(cams.size > 400); assertEquals(40, line.limit); assertEquals(60, zone.limit)
        for (c in cams) { assertTrue(c.lat in -4.3..13.7); assertTrue(c.limit == null || c.limit in 20..120); assertTrue(c.sides.all { it in 0..360 }) }
    }

    @Test fun bajandoDeLaLinea_avisaUnaVez_conTiempo_yElLimite() {
        val r = drive(CameraWatch(cams), line.lat, line.lng, line.sides[0].toDouble(), 60)
        val said = r.filter { it.second.voice != null }
        assertEquals(1, said.size); assertTrue("avisó a ${said[0].first} m", said[0].first in 180.0..260.0)
        assertTrue(said[0].second.voice!!, said[0].second.voice!!.matches(Regex("Ojo, cámara de fotomultas en (200|250) metros\\. El límite es 40\\.")))
        assertEquals(40, said[0].second.ahead!!.limit); assertNull(r.last().second.ahead)
    }
    @Test fun masRapido_avisaMasLejos() = assertTrue(drive(CameraWatch(cams), line.lat, line.lng, line.sides[0].toDouble(), 90).first { it.second.voice != null }.first > 300)
    @Test fun subiendo_noAvisa_porqueEsParaElOtroSentido() = assertTrue(drive(CameraWatch(cams), line.lat, line.lng, (line.sides[0] + 180.0) % 360, 50).none { it.second.voice != null })
    @Test fun porLaCalleDeAlLado_noAvisa() = assertTrue(drive(CameraWatch(cams), line.lat, line.lng, line.sides[0].toDouble(), 50, side = 90.0).none { it.second.voice != null })
    @Test fun volviendoAPasar_avisaOtraVez() { val w = CameraWatch(listOf(line)); val s = line.sides[0].toDouble()
        assertEquals(1, drive(w, line.lat, line.lng, s, 50).count { it.second.voice != null }); val far = off(line.lat, line.lng, 1500.0, s + 180); w.update(far.latitude, far.longitude, 90f, 50)
        assertEquals(1, drive(w, line.lat, line.lng, s, 50).count { it.second.voice != null }) }
    @Test fun dosCamarasEnElMismoCruce_unSoloAviso() { val b = off(line.lat, line.lng, 60.0, 270.0)
        assertEquals(1, drive(CameraWatch(listOf(line, line.copy(lat = b.latitude, lng = b.longitude))), line.lat, line.lng, line.sides[0].toDouble(), 50).count { it.second.voice != null }) }
    @Test fun quieto_noHabla_yNoBorraLoQueHabia() { val w = CameraWatch(listOf(line)); val p = off(line.lat, line.lng, 150.0, line.sides[0].toDouble()); val h = ((line.sides[0] + 180) % 360).toFloat()
        assertNotNull(w.update(p.latitude, p.longitude, h, 40).voice); assertEquals(150, w.update(p.latitude, p.longitude, h, 0).ahead!!.meters); assertNull(w.update(p.latitude, p.longitude, null, 40).voice) }

    @Test fun conRuta_cuentaPorLaVia_yNoPorLasOtras() {
        // La ruta llega en L: en línea recta no "apunta" a la cámara, pero por la vía sí
        val corner = off(line.lat, line.lng, 120.0, line.sides[0].toDouble()); val start = off(corner.latitude, corner.longitude, 100.0, line.sides[0] + 60.0)
        fun steps(a: LatLng, b: LatLng) = (0..5).map { LatLng(a.latitude + (b.latitude - a.latitude) * it / 5, a.longitude + (b.longitude - a.longitude) * it / 5) }
        val toCam = steps(start, corner) + steps(corner, LatLng(line.lat, line.lng)).drop(1)
        val head = RouteGeometry.bearing(start, corner)
        val s = CameraWatch(listOf(line)).update(start.latitude, start.longitude, head, 50, toCam)
        assertEquals(200, s.ahead!!.meters)
        // Si la ruta se desvía antes, no avisa aunque la cámara esté al frente
        val p = off(line.lat, line.lng, 200.0, line.sides[0].toDouble()); val away = steps(p, off(p.latitude, p.longitude, 400.0, line.sides[0] + 90.0))
        assertNull(CameraWatch(listOf(line)).update(p.latitude, p.longitude, ((line.sides[0] + 180) % 360).toFloat(), 50, away).voice)
    }

    private fun along(path: List<LatLng>): List<Pair<LatLng, Float>> = path.zipWithNext().flatMap { (a, b) -> val n = maxOf(1, (RouteGeometry.dist(a, b) / 14).toInt()); (0 until n).map { LatLng(a.latitude + (b.latitude - a.latitude) * it / n, a.longitude + (b.longitude - a.longitude) * it / n) to RouteGeometry.bearing(a, b) } }
    @Test fun montenegro_laZonaSeAvisaUnaVez_enLosDosSentidos() {
        for (path in listOf(zone.path, zone.path.reversed())) { val w = CameraWatch(cams, zones)
            val r = along(path).map { (p, h) -> w.update(p.latitude, p.longitude, h, 50) }
            assertEquals(listOf("Ojo, zona de fotomultas. El límite es 60."), r.mapNotNull { it.voice }); assertTrue(r.all { it.ahead == CameraWatch.Ahead(null, 60) }) }
        val out = CameraWatch(cams, zones); assertNull(out.update(4.5339, -75.6811, 90f, 40).ahead)        // Armenia, lejos
    }
    @Test fun montenegro_cuandoLaMarcas_mandaLaTuya() {
        val at = zone.path[zone.path.size / 2]; val i = zone.path.size / 2; val h = RouteGeometry.bearing(zone.path[i - 1], at)
        val mine = Camera(at.latitude, at.longitude, 60, listOf(((h + 180) % 360).toInt()), own = true)
        assertEquals(mine.sides, CameraWatch.parse(sequenceOf(CameraWatch.line(mine))).first.single().sides); assertTrue(CameraWatch.parse(sequenceOf(CameraWatch.line(mine))).first.single().own)
        val w = CameraWatch(cams + mine, zones); val said = along(zone.path).mapNotNull { (p, b) -> w.update(p.latitude, p.longitude, b, 50).voice }
        assertEquals(said.toString(), 1, said.size); assertTrue(said[0], said[0].startsWith("Ojo, cámara de fotomultas"))
    }

    @Test fun pasado_saleALosDosSegundos_noParpadea_yHablaUnaVez() {
        val o = OverSpeed(); fun t(v: Int, l: Int? = 60) = o.tick(v, l)
        assertFalse(t(62).show); assertFalse(t(70).show); assertTrue(t(70).show)
        val spoken = List(6) { t(70) }.count { it.speak }; assertEquals(1, spoken)
        assertTrue(t(61).show); assertTrue(t(59).show); assertTrue(t(62).show); assertTrue(t(60).show); assertFalse(t(58).show)
        assertFalse(t(64).show); assertFalse(t(59).show); assertFalse(t(64).show)                            // un brinco del GPS no lo prende
        t(90); t(90); assertTrue(t(90).show); assertFalse(t(90, null).show)                                   // otra calle sin dato
    }
    @Test fun loQueSeLee() {
        assertNull(RoadNotice.of(null, false, 50, 60)); assertNull(RoadNotice.of(null, true, 50, null)); assertNull(RoadNotice.of(null, true, 59, 60))
        assertEquals("Vas a 74", RoadNotice.of(null, true, 74, 60)!!.title); assertTrue(RoadNotice.of(null, true, 74, 60)!!.red)
        val c = RoadNotice.of(CameraWatch.Ahead(300, 40), false, 38, 60)!!; assertEquals("Cámara a 300 m", c.title); assertEquals(40, c.limit); assertFalse(c.red)
        assertEquals("Vas a 62. Bájale a 40", RoadNotice.of(CameraWatch.Ahead(300, 40), false, 62, 60)!!.detail)
    }

    @Test fun losLimitesGuardados_salenSinInternet() {
        File("src/main/assets/limites.txt").useLines { SpeedLimit.load(it) }
        val m = zone.path.size / 2; val a = zone.path[m]; val h = RouteGeometry.bearing(zone.path[m - 1], a)
        assertEquals(60, SpeedLimit.savedAt(a.latitude, a.longitude, h)); assertNull(SpeedLimit.savedAt(5.0, -74.0, 0f))
    }

    @Test fun porVoz() {
        for (s in listOf("aquí hay una cámara", "hay una cámara de fotomultas aquí", "marca una cámara", "aquí hay una fotomulta", "guarda esta cámara")) assertTrue(s, CommandParser.parse(s) is Command.MarkCamera)
        for (s in listOf("quita la cámara", "ya no hay cámara aquí", "borra esa cámara")) assertTrue(s, CommandParser.parse(s) is Command.RemoveCamera)
        for (s in listOf("descarga el mapa del Quindío", "guarda el mapa de Quindío y Risaralda")) assertTrue(s, CommandParser.parse(s) is Command.DownloadPlaces)
        assertTrue(CommandParser.parse("descarga el mapa") is Command.DownloadMap); assertFalse(CommandParser.parse("abre la cámara") is Command.MarkCamera)
    }
    @Test fun todoLoDiceLaVoz7() {
        val keys = File("src/main/assets/voz7.lista").readLines().mapTo(HashSet()) { it.substringBefore('|') }; val s = RecordedScript(keys)
        for (m in listOf(null, 50, 100, 150, 200, 250, 300, 350, 400, 450, 500)) for (l in listOf(null, 20, 30, 40, 50, 60, 70, 80, 90, 100)) CameraWatch.phrase(m, l).let { assertTrue(it, s.plan(it)?.exact == true) }
        for (t in listOf("Ojo, zona de fotomultas. El límite es 60.", "Listo, guardé la cámara. Te aviso la próxima vez", "Listo, quité esa cámara", "No tengo cámaras cerca de aquí", "Descargando el mapa de Quindío y Risaralda. Te aviso cuando termine", "Listo: Quindío y Risaralda guardados sin internet", "Quindío y Risaralda ya están guardados")) assertTrue(t, s.plan(t)?.exact == true)
        // La intro completa, a cualquier hora
        for (m in Greeting.Moment.values()) for (d in 0..2) assertTrue(s.plan(Greeting.hello(m, "Yeison", d) + " ¿Qué hacemos hoy?")!!.exact)
    }

    @Test fun elMapaDeLosDepartamentos_cabeEnLasReglas() {
        for ((n, b) in OfflineMaps.PLACES) { val t = (0..14).sumOf { OfflineMaps.tiles(listOf(b), it) }; assertTrue("$n $t", t in 500..OfflineMaps.MAX_TILES); assertEquals(14, OfflineMaps.detail(listOf(b))) }
        for ((a, g) in listOf(4.53 to -75.67, 4.81 to -75.69, 4.57 to -75.75, 4.64 to -75.57, 5.31 to -75.99)) assertTrue(OfflineMaps.inPlaces(a, g))
        assertFalse(OfflineMaps.inPlaces(4.65, -74.1))
    }
}
