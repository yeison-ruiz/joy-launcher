package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test

class JoySceneTest {
    private fun h(h: Int, m: Int = 0) = JoyScene.at(h * 60 + m)

    @Test fun cadaHora_suLuz() {
        assertEquals(JoyScene.NIGHT, h(0)); assertEquals(JoyScene.NIGHT, h(4, 30)); assertEquals(JoyScene.NIGHT, h(23, 59))
        assertEquals(JoyScene.DAWN, h(6)); assertEquals(JoyScene.DAY, h(12)); assertEquals(JoyScene.SUNSET, h(18)); assertEquals(JoyScene.NIGHT, h(20))
        assertEquals(h(0), JoyScene.at(1440)); assertEquals(h(23), JoyScene.at(-60))
    }
    @Test fun laLuzCambiaDeAPoquitos_nuncaDeGolpe() {
        fun far(a: Int, b: Int) = listOf(16, 8, 0).maxOf { Math.abs((a ushr it and 255) - (b ushr it and 255)) }
        for (m in 0 until 1440) assertTrue("minuto $m", far(JoyScene.at(m).sky, JoyScene.at(m + 1).sky) <= 40 && far(JoyScene.at(m).disc, JoyScene.at(m + 1).disc) <= 40)
        // y no se repinta cada minuto
        assertEquals(JoyScene.at(17 * 60), JoyScene.at(17 * 60 + 4))
    }
    @Test fun lasLetrasSiempreSeLeen() {
        fun lum(c: Int) = listOf(16 to .2126, 8 to .7152, 0 to .0722).sumOf { (s, w) -> val v = (c ushr s and 255) / 255.0; w * if (v <= .03928) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4) }
        fun contrast(a: Int, b: Int): Double { val x = lum(a) + .05; val y = lum(b) + .05; return maxOf(x, y) / minOf(x, y) }
        for (m in 0 until 1440 step 5) { val p = JoyScene.at(m)
            assertTrue("texto a las $m", contrast(-1, p.sky) > 7); assertTrue("texto sobre el monte $m", contrast(-1, p.mid) > 4.5)
            assertTrue("micrófono $m", contrast(p.mic, p.disc) > 5); assertTrue("JOY $m", contrast(p.accent, p.sky) > 4.5) }
    }
    @Test fun elPaisajeEmpataAlRepetirse() { for (x in 0..1200 step 50) { assertEquals(JoyScene.hill(x.toFloat()), JoyScene.hill(x + JoyScene.LOOP), .01f); assertEquals(JoyScene.edge(x.toFloat()), JoyScene.edge(x + JoyScene.LOOP), .01f) } }

    @Test fun seIluminaElBotonDeLoQuePediste() {
        assertEquals(0, JoyScene.chip("Vamos para la casa")); assertEquals(0, JoyScene.chip("llévame a casa"))
        assertEquals(1, JoyScene.chip("dónde hay gasolina")); assertEquals(1, JoyScene.chip("quiero tanquear"))
        assertEquals(2, JoyScene.chip("Llévame a un restaurante")); assertEquals(2, JoyScene.chip("quiero comer"))
        assertEquals(-1, JoyScene.chip("vamos al Estadio Centenario")); assertEquals(-1, JoyScene.chip("Casablanca")); assertEquals(-1, JoyScene.chip(""))
    }
    @Test fun laBarraNoTapaElCarro_niLaTarjeta() {
        // Su celular: el mapa mide 796 y la tarjeta 350
        val s = JoyScene.start(350f, 796f); assertTrue(s >= 796 / 2f + 44); assertTrue(796 - 14 - s >= JoyScene.MIN_BAR)
        // La pantalla del carro: caben los 400 de siempre
        assertTrue(940 - 14 - JoyScene.start(350f, 940f) >= 400)
        // Con la tarjeta ancha, manda la tarjeta
        assertEquals(528f, JoyScene.start(500f, 900f), .1f)
    }
    @Test fun siLaPantallaNoDa_elPaisajeSeQueda() {
        val ok = SceneLoad(); repeat(400) { assertFalse(ok.frame(.033f)) }
        val lenta = SceneLoad(); repeat(30) { lenta.frame(.12f) }; assertTrue(lenta.tired); assertTrue(lenta.frame(.01f))
        val tropiezo = SceneLoad(); repeat(200) { tropiezo.frame(if (it % 10 == 0) .2f else .033f) }; assertFalse(tropiezo.tired)
    }
}
