package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test

class SongWaveTest {
    @Test fun `cada cancion tiene siempre las mismas ondas`() {
        assertArrayEquals(SongWave.bars("One In A Million", 46), SongWave.bars("One In A Million", 46), 0f)
        assertFalse(SongWave.bars("One In A Million", 46).contentEquals(SongWave.bars("La tierra del olvido", 46)))
    }

    @Test fun `las rayitas nunca se salen ni desaparecen`() {
        for (t in listOf("", "a", "Canción con ñ y 🎵", "x".repeat(300))) for (n in listOf(0, 1, 2, 30, 90)) {
            val b = SongWave.bars(t, n); assertEquals(n, b.size)
            assertTrue(b.all { it in SongWave.MIN..1f }); if (n > 0) assertEquals(1f, b.max(), 1e-6f)
        }
    }

    @Test fun `no quedan planas`() {
        for (t in listOf("One In A Million", "Provenza", "Rebelión", "Hotel California")) SongWave.bars(t, 46).let { assertTrue(t, it.max() - it.min() > .4f) }
    }

    @Test fun `se llenan con el avance`() {
        assertEquals(0, SongWave.filled(0f, 40)); assertEquals(1, SongWave.filled(.001f, 40)); assertEquals(20, SongWave.filled(.5f, 40))
        assertEquals(39, SongWave.filled(.999f, 40)); assertEquals(40, SongWave.filled(1f, 40))
        assertEquals(0, SongWave.filled(Float.NaN, 40)); assertEquals(0, SongWave.filled(.5f, 0)); assertEquals(1, SongWave.filled(.5f, 1))
        assertTrue((0..100).map { SongWave.filled(it / 100f, 40) }.zipWithNext().all { (a, b) -> b >= a })
    }
}
