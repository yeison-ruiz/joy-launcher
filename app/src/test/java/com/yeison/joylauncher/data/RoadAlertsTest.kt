package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Curvas cerradas y lluvia en el camino. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = android.app.Application::class)
class RoadAlertsTest {
    /** Dibuja una vía: "recta 200 m", "curva de radio 20 que gira 90 grados"… con puntos como los manda Google. */
    private class Road { val pts = ArrayList<LatLng>(); var n = 0.0; var e = 0.0; var h = 0.0
        init { pts += Sim.ll(0.0, 0.0) }
        fun straight(m: Double) = apply { n += m * Math.cos(h); e += m * Math.sin(h); pts += Sim.ll(n, e) }
        fun curve(r: Double, deg: Double) = apply { val k = maxOf(2, (Math.abs(deg) / 12).toInt()); val d = Math.toRadians(deg) / k
            repeat(k) { h += d / 2; val c = 2 * r * Math.sin(Math.abs(d) / 2); n += c * Math.cos(h); e += c * Math.sin(h); pts += Sim.ll(n, e); h += d / 2 } }
        fun geo(steps: List<Step> = emptyList()) = RouteGeometry(pts, steps)
    }
    private fun ride(g: RouteGeometry, kmh: Int, busy: Boolean = false, turn: (Double) -> Double = { 1e9 }): List<Pair<Double, String>> {
        val c = CurveCoach(Curves.find(g)); val said = HashSet<String>(); val out = ArrayList<Pair<Double, String>>(); var a = 0.0
        while (a < g.total) { c.update(a, kmh, turn(a), busy, said).voice?.let { out += a to it }; a += kmh / 3.6 }
        return out
    }

    @Test fun encuentraLaCurva_yParaQueLado() {
        val c = Curves.find(Road().straight(400.0).curve(20.0, 100.0).straight(300.0).curve(25.0, -90.0).straight(300.0).geo())
        assertEquals(2, c.size); assertTrue(c[0].right); assertFalse(c[1].right)
        assertTrue("Empieza en ${c[0].from}", c[0].from in 375.0..425.0); assertTrue("Radio ${c[0].radius}", c[0].radius in 12.0..32.0)
        assertTrue("Cómoda a ${c[0].easyKmh}", c[0].easyKmh in 20..36)
    }

    @Test fun curvaSuave_oRecta_noSonNada() {
        assertTrue(Curves.find(Road().straight(300.0).curve(150.0, 80.0).straight(300.0).geo()).isEmpty())
        assertTrue(Curves.find(Road().straight(3000.0).geo()).isEmpty()); assertTrue(Curves.find(Road().straight(20.0).geo()).isEmpty())
        val zig = Road(); repeat(60) { zig.h = if (it % 2 == 0) 0.12 else -0.12; zig.straight(15.0) }
        assertTrue("Confundió una vía torcidita con curvas", Curves.find(zig.geo()).isEmpty())
    }

    @Test fun laEsquinaConGiroAnunciado_noEsCurva() {
        val r = Road().straight(300.0); val corner = r.pts.last(); r.curve(8.0, 90.0).straight(300.0)
        assertTrue(Curves.find(r.geo(listOf(Step("Gira a la derecha", "TURN_RIGHT", corner)))).isEmpty())
    }

    @Test fun siVasRapido_avisaConTiempo_yUnaSolaVez() {
        val s = ride(Road().straight(600.0).curve(20.0, 100.0).straight(400.0).geo(), 70)
        assertEquals(1, s.size); assertTrue(s[0].second, "derecha" in s[0].second && "Bájale" in s[0].second)
        val left = 600 - s[0].first; assertTrue("Avisó a los ${left.toInt()} m", left in 45.0..190.0)
    }

    @Test fun siVasDespacio_noMolesta() = assertTrue(ride(Road().straight(600.0).curve(20.0, 100.0).straight(400.0).geo(), 28).isEmpty())

    @Test fun primeroElGiro_yNuncaEncimaDeOtraVoz() {
        val g = Road().straight(600.0).curve(20.0, 100.0).straight(400.0).geo()
        assertTrue(ride(g, 60, busy = true).isEmpty()); assertTrue(ride(g, 60) { a -> maxOf(0.0, 610 - a) }.isEmpty())
    }

    @Test fun enLaLinea_noHablaEnCadaCurva() {
        val r = Road().straight(500.0); repeat(30) { r.curve(22.0, if (it % 2 == 0) 120.0 else -120.0).straight(60.0) }
        val g = r.geo(); assertTrue("Solo vio ${Curves.find(g).size}", Curves.find(g).size in 26..32)
        val s = ride(g, 45); assertTrue("Habló ${s.size} veces: $s", s.size in 1..4); assertTrue("varias" in s[0].second)
        assertTrue("No avisa si vas muy pasado", ride(g, 70).size > s.size)
    }

    // ---- Lluvia ----
    private val now = 1_798_000_000L / 900 * 900 + 100
    private fun place(vararg mm: Double) = """{"minutely_15":{"time":[${mm.indices.joinToString(",") { (now / 900 * 900 + it * 900).toString() }}],"precipitation":[${mm.joinToString(",")}]}}"""
    private val stops = listOf(0, 20, 40).map { RainAhead.Stop(LatLng(4.5, -75.6), it) }

    @Test fun avisaDondeVaALlover_cuandoTuPases() {
        // Donde estarás en 20 min llueve más tarde (no te toca); donde estarás en 40, sí
        val r = RainAhead.read("[${place(0.0, 0.0, 0.0, 0.0, 0.0)},${place(0.0, 0.0, 0.0, 0.0, 2.0)},${place(0.0, 0.0, 0.0, 0.6, 0.6)}]", stops, now)
        assertNotNull(r); assertEquals(40, r!!.minutes); assertFalse(r.heavy); assertTrue("puede" in RainAhead.phrase(r) && "40 minutos" in RainAhead.phrase(r))
        assertTrue("aguacero" in RainAhead.phrase(RainAhead.Rain(12, true)))
    }

    @Test fun siYaLlueveDondeEstas_oNoVaALlover_seCalla() {
        val dry = place(0.0, 0.0, 0.0, 0.0); val wet = place(1.0, 1.0, 1.0, 1.0)
        assertNull(RainAhead.read("[$wet,$wet,$wet]", stops, now)); assertNull(RainAhead.read("[$dry,$dry,$dry]", stops, now))
        assertNull("Respuesta incompleta", RainAhead.read(dry, stops, now))
    }

    @Test fun preguntaPorLaRuta_sinPasarseDeConsultas() {
        val g = Road().straight(60_000.0).geo()
        val s = RainAhead.stops(g, 0.0, 14.0); assertTrue(s.size in 3..7); assertEquals(0, s.first().minutes); assertTrue(s.last().minutes in 65..76)
        val u = RainAhead.url(s); assertEquals(s.size, u.substringAfter("latitude=").substringBefore("&").split(",").size); assertFalse(" " in u)
        assertTrue("En viaje corto no pregunta", RainAhead.stops(Road().straight(4000.0).geo(), 0.0, 10.0).isEmpty())
    }
}
