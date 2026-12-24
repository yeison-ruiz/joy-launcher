package com.yeison.joylauncher.data

import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random
import kotlin.math.abs

/** La flecha pegada a la calle cuando no hay ruta. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RoadMatcherTest {
    private val rnd = Random(3)

    private fun street(vararg nePairs: Pair<Double, Double>): List<DoubleArray> =
        nePairs.map { (n, e) -> Sim.ll(n, e).let { doubleArrayOf(it.latitude, it.longitude) } }

    @Before fun setUp() {
        RoadMatcher.clearAll()
        // Dos calles paralelas norte-sur a 30 m, y una que las cruza en n = 300
        RoadMatcher.addLines(listOf(
            street(-200.0 to 0.0, 1200.0 to 0.0),
            street(-200.0 to 30.0, 1200.0 to 30.0),
            street(300.0 to -200.0, 300.0 to 230.0),
        ), Sim.LAT0, Sim.LNG0)
    }

    @Test fun andando_noSeSaltaALaParalela() {
        var n = 0.0; var t = 0L
        while (n < 900) {
            n += 10; t += 1000
            val p = Sim.ll(n + rnd.nextGaussian() * 5, 8 + rnd.nextGaussian() * 6)
            val m = RoadMatcher.match(p.latitude, p.longitude, 6f, 10f, 0f, t)!!.first
            if (abs(n - 300) > 35) {
                val e = Sim.east(m)
                assertTrue("A los ${n.toInt()} m la flecha se pasó a otra calle (quedó a ${e.toInt()} m)", abs(e) < 3)
            }
        }
    }

    @Test fun quieto_noCambiaDeCalle() {
        var t = 0L
        RoadMatcher.match(Sim.ll(500.0, 6.0).latitude, Sim.ll(500.0, 6.0).longitude, 5f, 0f, null, t)
        repeat(120) {
            t += 1000
            val p = Sim.ll(500 + rnd.nextGaussian() * 3, 6 + rnd.nextGaussian() * 3)
            val m = RoadMatcher.match(p.latitude, p.longitude, 5f, 0f, null, t)!!.first
            assertTrue("Quieto la flecha cambió de calle", abs(Sim.east(m)) < 3)
        }
    }
}
