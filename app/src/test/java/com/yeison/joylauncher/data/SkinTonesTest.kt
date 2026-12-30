package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test

class SkinTonesTest {
    private fun lum(c: Int) = listOf(16 to .2126, 8 to .7152, 0 to .0722).sumOf { (s, w) -> val v = (c ushr s and 255) / 255.0; w * if (v <= .03928) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4) }
    private fun contrast(a: Int, b: Int): Double { val x = lum(a) + .05; val y = lum(b) + .05; return maxOf(x, y) / minOf(x, y) }

    @Test fun deDiaYDeNoche_todoSeLee() {
        for ((n, t) in listOf("noche" to SkinTones.NIGHT, "día" to SkinTones.DAY)) {
            for (bg in listOf(t.top, t.mid, t.low)) {
                assertTrue("$n letra ${contrast(t.text, bg)}", contrast(t.text, bg) > 7)
                assertTrue("$n letra suave ${contrast(t.dim, bg)}", contrast(t.dim, bg) > 4.5)
                assertTrue("$n lo que resalta ${contrast(t.accent, bg)}", contrast(t.accent, bg) > 4.5)
                assertTrue("$n alerta ${contrast(t.red, bg)}", contrast(t.red, bg) > 4.5)
            }
            assertTrue("$n botón dorado", contrast(t.ink, t.fill) > 7); assertTrue("$n hora en la barra", contrast(t.text, t.railA) > 7 && contrast(t.text, t.railB) > 7)
        }
    }
    @Test fun laAguja() {
        assertEquals(-135f, SkinTones.needle(0), .1f); assertEquals(0f, SkinTones.needle(60), .1f); assertEquals(135f, SkinTones.needle(120), .1f)
        assertEquals("No se pasa del reloj", 135f, SkinTones.needle(180), .1f)
    }
    @Test fun elDibujoDelClima() {
        assertEquals(SkinTones.Sky(false, false, false, false), SkinTones.sky(0)); assertEquals(SkinTones.Sky(true, false, false, false), SkinTones.sky(3))
        assertTrue(SkinTones.sky(61).wet); assertTrue(SkinTones.sky(45).fog); assertTrue(SkinTones.sky(95).storm && SkinTones.sky(95).wet)
    }
    @Test fun elSolRecorreElArco() {
        assertEquals(0f to true, SkinTones.arc(6 * 60)); assertEquals(.5f to true, SkinTones.arc(12 * 60)); assertEquals(0f to false, SkinTones.arc(18 * 60)); assertEquals(.5f to false, SkinTones.arc(0))
        for (m in 0 until 1440) assertTrue(SkinTones.arc(m).first in 0f..1f)
    }
    @Test fun paraDondeVas() {
        assertEquals("hacia el norte", SkinTones.toward(0f)); assertEquals("hacia el norte", SkinTones.toward(350f)); assertEquals("hacia el oriente", SkinTones.toward(90f))
        assertEquals("hacia el suroccidente", SkinTones.toward(225f)); assertEquals("hacia el occidente", SkinTones.toward(-90f))
    }
    @Test fun lasCurvasDeNivel_caben_yNoPesan() {
        val a = Topo.lines(335f, 84f, 11, listOf(Topo.Peak(.86f, .5f, 90f, 1.5f), Topo.Peak(.38f, 1f, 58f, .6f)))
        assertTrue("Salieron ${a.size / 5} trazos", a.size / 5 in 200..6000); assertEquals(0, a.size % 5)
        for (i in a.indices step 5) assertTrue(a[i] in -1f..346f && a[i + 1] in -1f..95f)
        assertArrayEquals("Siempre salen iguales", a, Topo.lines(335f, 84f, 11, listOf(Topo.Peak(.86f, .5f, 90f, 1.5f), Topo.Peak(.38f, 1f, 58f, .6f))), 0f)
        assertTrue(Topo.lines(104f, 600f, 3, listOf(Topo.Peak(.2f, .8f, 73f, 1.3f))).size / 5 < 9000)
    }
}
