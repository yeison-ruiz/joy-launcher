package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test

class SkinTonesTest {
    private fun lum(c: Int) = listOf(16 to .2126, 8 to .7152, 0 to .0722).sumOf { (s, w) -> val v = (c ushr s and 255) / 255.0; w * if (v <= .03928) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4) }
    private fun contrast(a: Int, b: Int): Double { val x = lum(a) + .05; val y = lum(b) + .05; return maxOf(x, y) / minOf(x, y) }

    @Test fun aTodaHora_lasTarjetasSeLeen() {
        for (m in 0 until 1440 step 5) { val p = JoyScene.at(m); val t = SkinTones.of(p)
            for (bg in listOf(t.panel, t.hill, t.low)) assertTrue("letra clara a las ${m / 60}:${m % 60} da ${contrast(SkinTones.CREAM, bg)}", contrast(SkinTones.CREAM, bg) > 4.5)
            assertTrue("letra suave a las ${m / 60}:${m % 60} da ${contrast(t.dim, t.panel)}", contrast(t.dim, t.panel) > 3.5)
            assertTrue("la hora sobre la barra lateral a las ${m / 60}", contrast(SkinTones.CREAM, p.sky) > 5) }
    }
    @Test fun laAguja() {
        assertEquals(-135f, SkinTones.needle(0), .1f); assertEquals(0f, SkinTones.needle(60), .1f); assertEquals(135f, SkinTones.needle(120), .1f)
        assertEquals("No se pasa del reloj", 135f, SkinTones.needle(180), .1f)
    }
    @Test fun elDibujoDelClima() {
        assertEquals(SkinTones.Sky(false, false, false, false), SkinTones.sky(0)); assertEquals(SkinTones.Sky(true, false, false, false), SkinTones.sky(3))
        assertTrue(SkinTones.sky(61).wet); assertTrue(SkinTones.sky(45).fog); assertTrue(SkinTones.sky(95).storm && SkinTones.sky(95).wet)
    }
}
