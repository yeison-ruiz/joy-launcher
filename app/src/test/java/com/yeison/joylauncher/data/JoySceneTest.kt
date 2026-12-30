package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test

class JoySceneTest {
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
    @Test fun siLaPantallaNoDa_elMicrofonoSeQuedaQuieto() {
        val ok = SceneLoad(); repeat(400) { assertFalse(ok.frame(.033f)) }
        val lenta = SceneLoad(); repeat(30) { lenta.frame(.12f) }; assertTrue(lenta.tired); assertTrue(lenta.frame(.01f))
        val tropiezo = SceneLoad(); repeat(200) { tropiezo.frame(if (it % 10 == 0) .2f else .033f) }; assertFalse(tropiezo.tired)
    }
}
