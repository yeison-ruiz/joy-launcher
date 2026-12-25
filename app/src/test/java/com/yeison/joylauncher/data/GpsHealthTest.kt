package com.yeison.joylauncher.data

import com.yeison.joylauncher.data.GpsHealth.Action
import com.yeison.joylauncher.data.GpsHealth.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Reportado en el carro (25 dic): "El GPS no manda datos hace 72 s". */
class GpsHealthTest {
    @Test fun distingueLasCausas() {
        assertEquals(State.OK, GpsHealth.state(1000, 1000, 8))
        assertEquals("Mudo", State.SILENT, GpsHealth.state(72_000, 72_000, 0))
        assertEquals("Buscando con poca señal", State.WEAK, GpsHealth.state(72_000, 500, 2))
        assertEquals("Ve satélites y no ubica", State.STUCK, GpsHealth.state(72_000, 500, 9))
    }

    @Test fun trabadoOMudo_seReinicia_sinInsistirACadaRato() {
        assertEquals(Action.RESTART, GpsHealth.action(State.SILENT, 20_000, 999_999))
        assertEquals(Action.NONE, GpsHealth.action(State.SILENT, 20_000, 10_000))
        assertEquals(Action.RESTART, GpsHealth.action(State.STUCK, 40_000, 999_999))
        assertEquals(Action.NONE, GpsHealth.action(State.STUCK, 10_000, 999_999))
    }

    @Test fun conPocaSenal_nuncaSeReinicia() {
        for (t in 0L..600_000L step 5000) assert(GpsHealth.action(State.WEAK, t, 999_999) != Action.RESTART)
        assertEquals(Action.ASSIST, GpsHealth.action(State.WEAK, 20_000, 999_999))
    }

    @Test fun avisoEnElMapa() {
        assertNull(GpsHealth.notice(State.OK, 0))
        assertNull("Un corte de 6 s no molesta", GpsHealth.notice(State.WEAK, 6000))
        assertNotNull(GpsHealth.notice(State.WEAK, 10_000))
        assertNotNull(GpsHealth.notice(State.SILENT, 10_000))
    }
}
