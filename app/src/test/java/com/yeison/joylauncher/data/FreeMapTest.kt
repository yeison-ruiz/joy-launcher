package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

/** El mapa libre: estilos completos, carro que no tiembla ni da vueltas, y descargas dentro de las reglas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FreeMapTest {
    private val dir = File("src/main/assets/mapa")
    private val tiles = "https://tiles.openfreemap.org/planet/20261223_001001_pt/{z}/{x}/{y}.pbf"
    private fun style(n: String) = JSONObject(FreeMap.fill(File(dir, "$n.json").readText(), tiles))
    private fun layers(s: JSONObject) = s.getJSONArray("layers").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    @Test fun losDosEstilos_traenTodo_yEnElMismoOrden() {
        val night = layers(style("noche")).map { it.getString("id") }; val day = layers(style("dia")).map { it.getString("id") }
        assertEquals(night, day); assertEquals("Capas repetidas", night.size, night.toSet().size)
        for (id in listOf("c1", "c2", "c3", "c4", "via-piso", "via-carril", "nombres", "negocios", "barrios", "destino", "lugares", "avisos")) assertTrue("Falta $id", id in night)
        assertTrue("La ruta tapa los nombres", night.indexOf("via-pinta") < night.indexOf("nombres"))
        assertTrue("La ruta queda debajo de la calle", night.indexOf("via-pinta") > night.indexOf("c4"))
    }

    private fun JSONObject.width() = getJSONObject("paint").getJSONArray("line-width").let { a -> listOf(4, 6, 8, 10).map { a.getDouble(it) } }

    @Test fun rutaCarretera_capasEnOrden_yElCarrilCabeEntreLasRayas() {
        for (n in listOf("noche", "dia")) {
            val all = layers(style(n)); val ids = all.map { it.getString("id") }; fun l(id: String) = all.first { it.getString("id") == id }
            val order = listOf("sentido", "via-sombra", "via-canto", "via-piso", "via-carril", "via-pinta", "nombres").map { ids.indexOf(it) }
            assertEquals(order.sorted(), order); assertFalse(-1 in order)
            for (q in listOf("via-canto", "via-pinta")) assertEquals("El asfalto y su textura miden lo mismo", l("via-piso").width(), l(q).width())
            // En la textura el carril va de 33 a 63 de 96: el color lo llena sin asomarse por fuera de las rayas
            val road = l("via-piso").width(); val lane = l("via-carril").width()
            for (i in 2..3) assertTrue("Carril ${lane[i]} en ${road[i]}", lane[i] / road[i] in 30 / 96.0..36 / 96.0)
            assertTrue("De lejos el color debe mandar", lane[0] / road[0] > 0.5)
        }
    }

    @Test fun losSemaforosYCamaras_salenSobreLaRuta_peroLosNombresNo() {
        // El motor acomoda primero las capas de arriba: lo que va después de "via-libre" gana el puesto
        val ids = layers(style("noche")).map { it.getString("id") }; val free = ids.indexOf("via-libre")
        for (q in listOf("senales", "camaras", "avisos", "destino")) assertTrue(q, ids.indexOf(q) > free)
        for (q in listOf("nombres", "barrios", "negocios", "sentido")) assertTrue(q, ids.indexOf(q) < free)
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) fun laTexturaDeLaVia_existe_yElCarrilEsTransparente() {
        for (n in listOf("noche", "dia")) {
            val b = android.graphics.BitmapFactory.decodeFile(File(dir, "carretera_$n.png").path, android.graphics.BitmapFactory.Options().apply { inScaled = false }); assertEquals(320, b.width); assertEquals(192, b.height)
            fun alpha(x: Int, y: Int) = b.getPixel(x, y) ushr 24
            assertTrue("El asfalto debe tapar", (0 until 320 step 7).all { alpha(it, 40) > 250 && alpha(it, 150) > 250 })
            assertTrue("El carril debe dejar ver el color", (2 until 60 step 3).all { alpha(it, 96) < 130 })
        }
    }

    @Test fun ningunaCapa_dibujaLetreroPorLetrero() {
        // Con symbol-sort-key el motor hace un dibujo por letrero: el mapa bajaba de 29 a 4 cuadros por segundo
        for (n in listOf("noche", "dia")) for (l in layers(style(n))) assertFalse(l.getString("id"), l.optJSONObject("layout")?.has("symbol-sort-key") == true)
    }

    @Test fun siElMapaVaLento_quitaNegocios_nuncaCalles() {
        val ids = layers(style("noche")).map { it.getString("id") }
        val ok = MapLoad(); repeat(600) { assertFalse(ok.second(22, true)) }; assertTrue(ok.hidden.isEmpty())
        val parked = MapLoad(); repeat(600) { assertFalse(parked.second(0, false)) }; assertEquals(0, parked.level)
        val slow = MapLoad(); repeat(25) { slow.second(5, true) }; assertEquals(1, slow.level); assertEquals(62.0, slow.tilt(62.0), 0.0); repeat(25) { slow.second(5, true) }; assertEquals(2, slow.level); assertEquals(62.0, slow.tilt(62.0), 0.0)
        repeat(200) { slow.second(5, true) }; assertEquals(3, slow.level); assertEquals(54.0, slow.tilt(62.0), 0.0); assertEquals("En 2D no inclina", 0.0, slow.tilt(0.0), 0.0)
        assertTrue(slow.hidden.all { it in ids }); assertTrue(slow.hidden.none { it in listOf("nombres", "barrios", "via-piso", "via-carril", "via-pinta", "c1", "avisos") })
        val better = MapLoad(); repeat(25) { better.second(5, true) }; repeat(300) { better.second(20, true) }; assertEquals("Si mejoró, no quita más", 1, better.level)
    }

    @Test fun cadaCapa_usaUnaFuenteYUnaLetraQueExisten() {
        for (n in listOf("noche", "dia")) {
            val s = style(n); val src = s.getJSONObject("sources")
            for (l in layers(s)) {
                if (l.has("source")) assertTrue("${l.getString("id")} sin datos", src.has(l.getString("source")))
                l.optJSONObject("layout")?.optJSONArray("text-font")?.let { assertTrue(File(dir, "letras/${it.getString(0)}/0-255.pbf").length() > 20_000) }
            }
            assertEquals(tiles, src.getJSONObject("calles").getJSONArray("tiles").getString(0)); assertEquals(14, src.getJSONObject("calles").getInt("maxzoom"))
        }
    }

    @Test fun losIconos_existenEnLaHoja() {
        for (sfx in listOf("", "@2x")) {
            val j = JSONObject(File(dir, "iconos$sfx.json").readText()); val png = java.nio.ByteBuffer.wrap(File(dir, "iconos$sfx.png").readBytes()); val w = png.getInt(16); val h = png.getInt(20)
            for (k in j.keys()) j.getJSONObject(k).let { assertTrue("$k por fuera", it.getInt("x") + it.getInt("width") <= w && it.getInt("y") + it.getInt("height") <= h) }
            val used = HashSet<String>()
            fun walk(a: JSONArray) { for (i in 0 until a.length()) when (val v = a.get(i)) { is JSONArray -> if (v.optString(0) == "literal") v.getJSONArray(1).let { l -> for (x in 0 until l.length()) used += l.getString(x) } else walk(v) } }
            layers(style("noche")).first { it.getString("id") == "negocios" }.getJSONObject("layout").getJSONArray("icon-image").let { walk(it) }
            assertTrue(used.size > 30); for (u in used) assertTrue("Falta el icono $u", j.has(u))
            for (k in listOf("trancon", "lento", "lluvia", "aguacero")) assertTrue("Falta $k", j.has(k)); assertTrue(j.has("flecha") && j.has("flecha_dia"))
        }
    }

    @Test fun letras_enTodosLosRangos_paraQueUnNombreRaroNoTumbeLosDemas() {
        for (f in listOf("joy500", "joy600")) for (s in 0 until 65536 step 256) assertTrue("$f $s", File(dir, "letras/$f/$s-${s + 255}.pbf").exists())
    }

    @Test fun sinDireccionGuardada_usaElCatalogo() {
        val s = JSONObject(FreeMap.source(null)); assertEquals(FreeMap.CATALOG, s.getString("url")); assertFalse(s.has("tiles"))
        assertEquals(tiles, FreeMap.parseTiles("""{"tiles":["$tiles"]}"""))
        assertNull(FreeMap.parseTiles("<html>error</html>")); assertNull(FreeMap.parseTiles("""{"tiles":["http://otro/{z}"]}"""))
    }

    @Test fun fotosDelCarro_estanTodas_yLaMasParecidaSeEscoge() {
        for (a in 0 until 360 step CarFrames.STEP) assertTrue(File(dir, "carro/%03d.webp".format(a)).length() > 1000)
        assertTrue(File(dir, "carro/plano.webp").exists())
        assertEquals("000" to 0f, CarFrames.pick(90.0, 90.0))
        for (h in 0 until 3600) { val (n, r) = CarFrames.pick(h / 10.0, 123.4); assertTrue("Giró $r", abs(r) <= 5.01f); assertTrue(File(dir, "carro/$n.webp").exists()); assertEquals(0.0, Angle.diff(n.toInt() + r + 123.4, h / 10.0), 0.01) }
    }

    @Test fun elCarro_avanzaParejo_sinBrincos() {
        val m = MapMotion(); val at = 4.535; var t = 1000L
        m.go(t, CarPose(at, -75.67, 0.0), 18.0, 1000)
        var prev = m.car(t).lat; var maxStep = 0.0
        for (s in 1..20) {
            m.go(t, CarPose(at + s * 1e-4, -75.67, 0.0), 18.0, 1050)           // ~40 km/h, cada lectura un poco antes de llegar
            repeat(30) { t += 33; val l = m.car(t).lat; assertTrue("Reversó", l >= prev - 1e-12); maxStep = maxOf(maxStep, l - prev); prev = l }
            t += 10
        }
        assertTrue("Brincó ${maxStep * 110540} m", maxStep * 110_540 < 0.55)
    }

    @Test fun giraPorElLadoCorto_ySaltoGrandeEsDeUna() {
        val m = MapMotion(); m.go(0, CarPose(4.5, -75.6, 350.0), 18.0, 1000); m.go(1000, CarPose(4.5001, -75.6, 10.0), 18.0, 1000)
        for (t in 1000L..2000L step 50) { val h = m.car(t).heading; assertTrue("Dio la vuelta: $h", h >= 349.9 || h <= 10.1) }
        assertEquals(10.0, m.viewBearing(2000), 0.01)
        assertTrue("La cámara debe girar más lento", abs(Angle.diff(m.viewBearing(1400), 10.0)) > abs(Angle.diff(m.car(1400).heading, 10.0)))
        m.go(3000, CarPose(4.8, -75.7, 90.0), 17.0, 1000); assertEquals(4.8, m.car(3000).lat, 0.0); assertEquals(17.0, m.zoom(3000), 0.0)
    }

    @Test fun alVolverASeguirte_laCamaraLlegaSuave_yTermina() {
        val a = Cam(4.50, -75.60, 15.0, 0.0, 350.0, 0.0, 0.0, 0.0); val b = Cam(4.51, -75.61, 18.0, 56.0, 20.0, 0.0, 276.0, 24.0)
        val c = CamCatch(a, 0); assertTrue(c.mix(b, 0).near(a)); assertTrue(c.mix(b, 650).near(b)); assertTrue(c.done(650)); assertFalse(c.done(600))
        var z = 15.0; for (t in 0L..650L step 20) { val m = c.mix(b, t); assertTrue(m.zoom >= z); z = m.zoom }
        assertTrue(b.near(b)); assertFalse(b.near(b.copy(bearing = 21.0)))
    }

    @Test fun trancones_unLetreroPorCadaUno_yElQueYaPaso_no() {
        val pts = (0..100).map { LatLng(4.5 + it * 1e-3, -75.6) }; val geo = RouteGeometry(pts, emptyList())       // un punto cada 110 m
        val spans = listOf(TrafficSpan(0, 10, "NORMAL"), TrafficSpan(10, 14, "SLOW"), TrafficSpan(14, 24, "TRAFFIC_JAM"), TrafficSpan(24, 40, "NORMAL"),
            TrafficSpan(40, 41, "TRAFFIC_JAM"), TrafficSpan(41, 60, "NORMAL"), TrafficSpan(60, 66, "SLOW"))
        val s = RoadSigns.traffic(geo, spans, 0.0)
        assertEquals(listOf("trancon", "lento"), s.map { it.icon }); assertEquals("1,6 km", s[0].detail); assertEquals("650 m", s[1].detail)
        assertEquals(4.51, s[0].at.latitude, 1e-6)
        assertEquals("El que ya estás viviendo no sale", listOf("lento"), RoadSigns.traffic(geo, spans, geo.alongAt(12)).map { it.icon })
        assertTrue(RoadSigns.traffic(geo, spans, geo.total).isEmpty())
    }

    @Test fun lluvia_seClavaDondeEmpieza_yDesapareceAlPasar() {
        val pts = (0..300).map { LatLng(4.5 + it * 1e-3, -75.6) }; val geo = RouteGeometry(pts, emptyList())
        val stops = RainAhead.stops(geo, 1000.0, 15.0); val now = 1_800_000_000L
        fun spot(mm: Double) = JSONObject().put("minutely_15", JSONObject().put("time", JSONArray((1..8).map { now + it * 900L })).put("precipitation", JSONArray(List(8) { mm })))
        val rain = RainAhead.read(JSONArray(stops.mapIndexed { i, _ -> spot(if (i >= 3) 2.0 else 0.0) }).toString(), stops, now)!!
        val s = RoadSigns.rain(geo, rain, 1000.0)!!
        assertEquals("aguacero", s.icon); assertEquals(0.0, RouteGeometry.dist(s.at, stops[3].at), 5.0)
        assertNull(RoadSigns.rain(geo, rain, stops[3].meters)); assertNull(RoadSigns.rain(geo, null, 0.0))
    }

    @Test fun siElMapaQuedaArriba_seDaCuenta_yNoSeConfundeAndando() {
        val c = Cam(4.535, -75.68, 18.0, 62.0, 90.0, 0.0, 276.0, 24.0)
        assertTrue("De lejos", c.lost(4.535, -75.68, 12.6)); assertTrue("En otra parte", c.lost(4.545, -75.68, 18.0))
        assertFalse(c.lost(4.535, -75.68, 18.0)); assertFalse("Un cuadro de atraso a 100 km/h", c.lost(4.535 + 3 / 110_540.0, -75.68, 17.98))
    }

    @Test fun descargas_dentroDeLasReglas() {
        val zone = listOf(OfflineMaps.box(4.535, -75.675, 12.0))
        assertEquals("Tu zona va con todo el detalle", 14, OfflineMaps.detail(zone))
        assertTrue(OfflineMaps.tiles(zone, 14) in 80..200)
        // Armenia - Bogotá - Cartagena, un viaje larguísimo
        val far = (0..2000).map { LatLng(4.53 + it * 0.003, -75.67 + it * 0.0002) }
        val boxes = OfflineMaps.corridor(far); val top = OfflineMaps.detail(boxes)
        assertTrue("Baja ${(0..top).sumOf { OfflineMaps.tiles(boxes, it) }}", (0..top).sumOf { OfflineMaps.tiles(boxes, it) } <= OfflineMaps.MAX_TILES)
        assertNotNull(boxes.last().let { b -> far.last().let { it.latitude in b.south..b.north } })
    }
}
