package com.yeison.joylauncher.media

import android.media.session.PlaybackState
import com.yeison.joylauncher.media.MusicBar.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicBarTest {
    // Pantalla del carro (1024x600) con distintas densidades, y celular; ya sin la barra lateral
    private val maps = listOf(930f to 600f, 840f to 540f, 750f to 392f, 674f to 450f, 589f to 400f, 418f to 300f)

    @Test fun sinRuta_noTapaBotonesNiCalle() {
        for ((w, h) in maps) {
            val s = MusicBar.space(w, h, navigating = false, streetShown = true, musicShown = true)
            val buttonsLeft = w - MusicBar.MARGIN - MusicBar.BUTTONS
            assertTrue("En $w la barra tapa los botones", MusicBar.MARGIN + s.bar <= buttonsLeft + 0.01f)
            if (s.bar > 0 && s.street > 0)
                assertTrue("En $w la barra tapa la calle", MusicBar.MARGIN + s.bar + MusicBar.GAP <= buttonsLeft - s.street + 0.01f)
        }
    }

    @Test fun enRuta_noTapaLaTarjetaDelViaje() {
        for ((w, h) in maps) {
            val s = MusicBar.space(w, h, navigating = true, streetShown = false, musicShown = true)
            if (s.bar == 0f) continue
            val bottom = MusicBar.MARGIN + MusicBar.BANNER_HEIGHT + MusicBar.GAP + MusicBar.COMPACT_HEIGHT
            val overX = MusicBar.MARGIN + s.bar > w - MusicBar.MARGIN - MusicBar.TRIP_WIDTH
            val overY = bottom > h - MusicBar.MARGIN - MusicBar.TRIP_HEIGHT
            assertFalse("En ${w}x$h la música tapa la tarjeta del viaje", overX && overY)
        }
    }

    @Test fun enLaPantallaDelCarro_cabeCompleta() {
        val s = MusicBar.space(930f, 600f, false, true, true)
        assertEquals(340f, s.bar, 0.01f); assertEquals(240f, s.street, 0.01f)
    }

    @Test fun siNoCabe_noSeMuestra() {
        assertEquals(0f, MusicBar.space(380f, 300f, false, false, true).bar, 0f)
        assertEquals(0f, MusicBar.space(930f, 600f, true, false, false).bar, 0f)
    }

    @Test fun ocupaMenosDel4PorCientoDelMapa() {
        assertTrue(MusicBar.WIDTH * MusicBar.HEIGHT / (930f * 600f) < 0.04f)
    }

    @Test fun modos() {
        assertEquals(Mode.ASK_ACCESS, MusicBar.mode(false, "", false))
        assertEquals(Mode.IDLE, MusicBar.mode(true, "", false))
        assertEquals(Mode.FULL, MusicBar.mode(true, "Canción", false))
        assertEquals(Mode.COMPACT, MusicBar.mode(true, "Canción", true))
        assertEquals("En ruta sin música no estorba", Mode.HIDDEN, MusicBar.mode(true, "", true))
        assertEquals("En ruta no pide permisos", Mode.HIDDEN, MusicBar.mode(false, "", true))
    }

    @Test fun alCambiarDeCancion_elBotonNoParpadea() {
        assertTrue(MusicBar.isSounding(PlaybackState.STATE_BUFFERING))
        assertTrue(MusicBar.isSounding(PlaybackState.STATE_SKIPPING_TO_NEXT))
        assertFalse(MusicBar.isSounding(PlaybackState.STATE_PAUSED))
        assertFalse(MusicBar.isSounding(null))
    }

    @Test fun escogeLaAppQueSuena() {
        assertEquals(-1, MusicBar.pick(emptyList(), -1))
        assertEquals(1, MusicBar.pick(listOf(false, true), 0))
        assertEquals("En pausa no cambia de app", 1, MusicBar.pick(listOf(false, false), 1))
        assertEquals("Con dos sonando se queda en la actual", 1, MusicBar.pick(listOf(true, true), 1))
        assertEquals(0, MusicBar.pick(listOf(false, false), -1))
    }

    @Test fun avanceDeLaCancion() {
        assertEquals(15_000, MusicBar.position(10_000, 1000, 1f, true, 6000, 200_000))
        assertEquals("En pausa no avanza", 10_000, MusicBar.position(10_000, 1000, 1f, false, 6000, 200_000))
        assertEquals("No pasa del final", 200_000, MusicBar.position(199_000, 0, 1f, true, 60_000, 200_000))
        assertEquals(0, MusicBar.position(-5, 0, 1f, false, 0, 200_000))
    }

    @Test fun caratulaLiviana() {
        assertEquals(128 to 128, MusicBar.artSize(640, 640))
        assertEquals(128 to 72, MusicBar.artSize(1280, 720))
        assertEquals("No agranda las pequeñas", 64 to 64, MusicBar.artSize(64, 64))
    }
}
