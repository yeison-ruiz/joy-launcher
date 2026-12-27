package com.yeison.joylauncher.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los pueblitos del camino: que cuente al llegar, una vez, y nunca cansón. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class TownsTest {
    private val t0 = 1_798_000_000_000L
    private val day = 24 * 3_600_000L
    private val salento = Towns.all.first { it.name == "Salento" }

    /** Entra desde el sur (o sale) en línea recta, una lectura cada 3 s. */
    private fun TownTeller.pass(t: Town, at: Long, kmh: Int = 50, from: Double = -4000.0, to: Double = 4000.0, free: Boolean = true, known: List<Departure.Spot> = emptyList()): List<String> {
        val out = ArrayList<String>(); var m = from; var now = at; val step = kmh / 3.6 * 3 * Math.signum(to - from)
        while (if (to > from) m < to else m > to) { update(now, t.lat + m / 110_540.0, t.lng, kmh, free, known)?.let { out += it }; m += step; now += 3000 }
        return out
    }

    @Test fun losDatosEstanBien() {
        assertEquals(18, Towns.all.size); assertEquals(18, Towns.all.map { it.name }.toSet().size)
        for (t in Towns.all) {
            assertTrue("${t.name} quedó fuera de Quindío y Risaralda", t.lat in 4.1..5.5 && t.lng in -76.1..-75.5)
            assertTrue(t.stories.isNotEmpty())
            for (s in t.stories) { assertTrue("Muy largo (${s.length}): $s", s.length in 40..190); assertTrue("No dice qué pueblo es: $s", t.name.split(" ").first() in s) }
        }
        for (a in Towns.all) for (b in Towns.all) if (a !== b) {
            val d = Departure.dist(a.lat, a.lng, b.lat, b.lng); assertTrue("${a.name} y ${b.name} se confunden: ${d.toInt()} m", d > maxOf(a.radius, b.radius)) }
    }

    @Test fun alLlegar_cuentaUnaVez() { val s = TownTeller().pass(salento, t0); assertEquals(listOf(salento.stories[0]), s) }

    @Test fun siPasasCadaSemana_noRepite_yAlMesCuentaOtraCosa() {
        val t = TownTeller(); t.pass(salento, t0)
        assertTrue(t.pass(salento, t0 + 7 * day).isEmpty()); assertTrue(t.pass(salento, t0 + 14 * day).isEmpty())
        assertEquals(listOf(salento.stories[1]), t.pass(salento, t0 + 30 * day))
    }

    @Test fun deSalida_oPrendiendoElCarroAhi_noCuenta() {
        assertTrue(TownTeller().pass(salento, t0, from = 300.0).isEmpty()); assertTrue(TownTeller().pass(salento, t0, from = -900.0).isEmpty())
    }

    @Test fun dondeVivesOTienesALosTuyos_seCalla() =
        assertTrue(TownTeller().pass(salento, t0, known = listOf(Departure.Spot("Mi suegra", "", salento.lat + 0.004, salento.lng))).isEmpty())

    @Test fun conUnGiroOCurvaCerca_espera() {
        val t = TownTeller(); assertTrue(t.pass(salento, t0, to = -1500.0, free = false).isEmpty())
        assertEquals("No lo contó cuando se desocupó", 1, t.pass(salento, t0 + 200_000, from = -1500.0, to = 0.0).size)
    }

    @Test fun enTrancon_oLejos_noHabla() {
        assertTrue(TownTeller().pass(salento, t0, kmh = 8).isEmpty()); assertNull(Towns.near(4.45, -75.55))
    }

    @Test fun seAcuerdaAunqueApagues() {
        val c = ApplicationProvider.getApplicationContext<Application>()
        TownTeller().apply { pass(salento, t0); save(c) }
        assertTrue(TownTeller.load(c).pass(salento, t0 + day).isEmpty())
        assertEquals(1, TownTeller.load(c).pass(Towns.all.first { it.name == "Santa Rosa de Cabal" }, t0 + day).size)
    }
}
