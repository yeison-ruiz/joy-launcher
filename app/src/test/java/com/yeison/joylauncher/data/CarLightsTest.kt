package com.yeison.joylauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.Random
import java.util.TimeZone

/** Sedán vivo: luz roja al frenar, farolas de noche, y qué se apaga si la pantalla se pone lenta. */
class CarLightsTest {
    /** El GPS da una velocidad por segundo; la app mira 4 veces por segundo. Devuelve si estuvo prendida en cada segundo. */
    private fun drive(speeds: List<Double>, noise: Double = 0.0, seed: Long = 1): List<Boolean> {
        val b = BrakeSense(); val r = Random(seed)
        return speeds.mapIndexed { s, v ->
            val k = if (v <= 0.5) 0 else (v + r.nextGaussian() * noise).toInt().coerceAtLeast(2)
            (0 until 4).map { q -> b.update(s * 1000L + q * 250L, k) }.last()
        }
    }
    private fun steady(v: Double, n: Int) = List(n) { v }

    @Test fun alFrenar_prendeRapido() {
        val on = drive(steady(50.0, 10) + (1..8).map { 50.0 - it * 6 })
        assertFalse("Prendida sin frenar", on.take(10).any { it })
        assertTrue("Se demoró: $on", on.drop(10).take(3).any { it })
        assertTrue("Parpadeó en plena frenada: $on", on.drop(13).all { it })
    }

    @Test fun aVelocidadPareja_noPrende_aunqueElGpsBaile() {
        for (seed in 1L..30L) for (v in listOf(25.0, 45.0, 80.0)) {
            val on = drive(steady(v, 120), 1.0, seed).count { it }
            assertTrue("A $v km/h prendió $on veces en 2 minutos (viaje $seed)", on <= 4)
        }
    }

    @Test fun soltandoElAcelerador_noPrende() = assertFalse(drive(steady(60.0, 5) + (1..20).map { 60 - it * 1.8 }).any { it })

    @Test fun enElSemaforo_sigueFrenado_yAlArrancarSeApaga() {
        val on = drive(steady(40.0, 5) + listOf(32.0, 24.0, 15.0, 7.0) + steady(0.0, 30) + listOf(9.0, 16.0, 24.0, 30.0))
        assertTrue(on.subList(10, 38).all { it }); assertFalse("Arrancó frenado: $on", on.takeLast(4).any { it })
    }

    @Test fun parqueado_seApagaSola() {
        assertFalse(drive(steady(20.0, 5) + listOf(12.0, 5.0) + steady(0.0, 60)).last())
        assertFalse("Prendida sin haber andado", drive(steady(0.0, 20)).any { it })
    }

    @Test fun conElGpsPerdido_noInventaFrenadas() {
        val b = BrakeSense(); for (i in 0..20) b.update(i * 250L, 50)
        assertFalse((21..60).any { b.update(it * 250L, 0, sure = false) })
        assertFalse("Al volver el GPS quieto", (61..80).any { b.update(it * 250L, 0) })
    }

    // ---- Farolas ----
    private fun armenia(h: Int, m: Int = 0, month: Int = 11) = GregorianCalendar(TimeZone.getTimeZone("America/Bogota")).apply { set(2026, month, 27, h, m, 0) }.timeInMillis
    private fun lamps(t: Long) = Sun.lampsOn(t, 4.534, -75.681)

    @Test fun enArmenia_prendenAlAnochecer_yApaganAlAmanecer() {
        assertFalse(lamps(armenia(12))); assertFalse(lamps(armenia(17, 20))); assertFalse(lamps(armenia(7)))
        assertTrue(lamps(armenia(18, 40))); assertTrue(lamps(armenia(23))); assertTrue(lamps(armenia(5)))
    }

    @Test fun elSolSubeYBajaDondeEs() {
        assertTrue(Sun.altitude(armenia(12, 0, 2), 4.534, -75.681) > 80)     // marzo, casi encima
        assertTrue(Sun.altitude(armenia(0), 4.534, -75.681) < -60)
    }

    @Test fun conElRelojMalo_noPrendeDeDia() = assertFalse(lamps(1_600_000_000_000L))

    // ---- Si la pantalla se pone lenta ----
    private fun MarkerChoice.run(secs: Int, fps: Int) = repeat(secs) { second(fps, true) }

    @Test fun primeroSeApaganLasLuces_yElCarritoSeQueda() {
        val m = MarkerChoice(withLights = true); assertTrue(m.lights)
        m.run(30, 8); assertFalse(m.lights); assertTrue("Quitó el carrito antes que las luces", m.car)
        m.run(600, 20); assertTrue(m.car); assertFalse(m.lights)
    }

    @Test fun siSinLucesSigueLento_vuelveLaFlecha() {
        val m = MarkerChoice(withLights = true); m.run(30, 7); m.run(30, 7); assertFalse(m.car)
        m.run(30, 20); assertTrue(m.settledOnArrow)
    }

    @Test fun siVaFluido_todoPrendido() { val m = MarkerChoice(withLights = true); m.run(3600, 22); assertTrue(m.car && m.lights) }
    @Test fun conFlecha_noHayLuces() = assertEquals(false, MarkerChoice(startWithCar = false, withLights = true).lights)

    // ---- Ondas y tamaño (reportado: "la ondita no sale bien" y "en 2D el carro se ve muy grande") ----

    @Test fun laOnda_esSuave_ySaleDebajoDelCarro() {
        val f = (0L until Wave.PERIOD step 40).map { Wave.at(it) }
        assertTrue("Empieza por fuera del carro", f.first().radiusDp < 30); assertTrue("No sobresale del carro", f.maxOf { it.radiusDp } > 80)
        for (i in 1 until f.size) {
            assertTrue("Pega un brinco de brillo en el cuadro $i", Math.abs(f[i].alpha - f[i - 1].alpha) < 0.05)
            if (f[i].alpha > 0) { assertTrue("Se encoge", f[i].radiusDp >= f[i - 1].radiusDp); assertTrue("Brinca", f[i].radiusDp - f[i - 1].radiusDp < 5) }
        }
        assertEquals("Se corta en seco al repetir", 0.0, f.last().alpha, 0.0)
        for (i in 1 until f.size) if (f[i].radiusDp < f[i - 1].radiusDp) assertEquals("Se ve encogerse", 0.0, f[i].alpha, 0.0)
    }

    @Test fun en2D_elCarroEsMasPequeno_yRespetaTuAjuste() {
        assertEquals(18f, CarSize.of(18f, true)); assertTrue(CarSize.of(18f, false) in 7f..10f)
        assertTrue(CarSize.of(24f, false) > CarSize.of(18f, false))
    }
}
