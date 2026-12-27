package com.yeison.joylauncher.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Aviso de cansancio: a las dos horas de verdad, sin molestar en trayectos cortos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class DriveTimeTest {
    private val t0 = 1_798_000_000_000L
    private val min = 60_000L

    /** Maneja [mins] minutos desde [from]. Devuelve en qué minutos avisó. */
    private fun DriveTime.go(from: Long, mins: Int, hour: Int = 10, kmh: (Int) -> Int = { 60 }): List<Int> {
        val out = ArrayList<Int>()
        for (s in 0 until mins * 60 step 5) if (tick(from + s * 1000L, kmh(s), hour)) { out += s / 60; told() }
        return out
    }

    @Test fun avisaALasDosHoras_yDespuesCada45Minutos() = assertEquals(listOf(120, 165, 210), DriveTime().go(t0, 230))

    @Test fun deNoche_avisaAntes() = assertEquals(90, DriveTime().go(t0, 100, hour = 23).first())

    @Test fun enLaCiudad_noMolesta() {
        val d = DriveTime(); var t = t0
        repeat(8) { assertTrue(d.go(t, 40).isEmpty()); t += 40 * min; d.go(t, 20) { 0 }; t += 20 * min }
    }

    @Test fun semaforosYTrancones_noSonDescanso() {
        val at = DriveTime().go(t0, 130) { s -> if (s % 300 < 120) 0 else 40 }       // 2 min quieto cada 5
        assertTrue("Avisó: $at", at.size == 1 && at[0] in 118..124)
    }

    @Test fun parar15Minutos_reiniciaLaCuenta() {
        val d = DriveTime(); d.go(t0, 110); d.go(t0 + 110 * min, 16) { 0 }
        assertTrue(d.go(t0 + 126 * min, 100).isEmpty())
    }

    @Test fun tanquear5Minutos_noLaReinicia() {
        val d = DriveTime(); d.go(t0, 100); d.go(t0 + 100 * min, 5) { 0 }
        assertEquals(1, d.go(t0 + 105 * min, 30).size)
    }

    @Test fun siApagasYPrendes_seAcuerda() {
        val c = ApplicationProvider.getApplicationContext<Application>()
        DriveTime().apply { go(t0, 110); save(c) }
        assertEquals("Apagado 5 minutos", 1, DriveTime.load(c).go(t0 + 115 * min, 20).size)
        assertTrue("Apagado toda la noche", DriveTime.load(c).go(t0 + 600 * min, 60).isEmpty())
    }

    @Test fun siElInternetCorrigeLaHora_noInventaCansancio() {
        val d = DriveTime(); d.go(t0, 10)
        assertTrue(d.go(t0 - 3 * 60 * min, 60).isEmpty()); assertTrue(DriveTime().apply { go(t0, 10) }.go(t0 + 90L * 24 * 60 * min, 60).isEmpty())
    }

    @Test fun nuncaAvisaParqueado() { val d = DriveTime(DriveTime.State(3 * 60 * min, t0, t0)); assertFalse(d.tick(t0 + 5000, 0, 10)) }

    @Test fun loQueDice() {
        fun p(m: Int, h: Int, told: Int = 0) = DriveTime(DriveTime.State(m * min, told = told)).phrase(h)
        assertEquals("Llevas 2 horas manejando. ¿Paramos por un tinto?", p(120, 10))
        assertEquals("Llevas una hora y media manejando. ¿Paramos a descansar un momento?", p(90, 23))
        assertEquals("Llevas 3 horas y media manejando sin descansar. ¿Paramos por un tinto?", p(210, 15, 2))
    }
}
