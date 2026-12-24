package com.yeison.joylauncher.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RoadQueryPolicyTest {
    @Test fun parqueadoSinCalles_insiste() {
        val p = RoadQueryPolicy()
        assertTrue(p.shouldQuery(0, Sim.LAT0, Sim.LNG0, 0))
        p.queried(0, Sim.LAT0, Sim.LNG0)
        assertFalse(p.shouldQuery(500, Sim.LAT0, Sim.LNG0, 0))
        assertTrue("Parqueado y sin calles, no volvió a pedirlas", p.shouldQuery(1500, Sim.LAT0, Sim.LNG0, 0))
    }

    @Test fun conCalles_noRecargaLaPantalla() {
        val p = RoadQueryPolicy()
        p.queried(0, Sim.LAT0, Sim.LNG0)
        assertFalse(p.shouldQuery(5000, Sim.LAT0, Sim.LNG0, 50))
        val near = Sim.ll(20.0, 0.0); val far = Sim.ll(60.0, 0.0)
        assertFalse(p.shouldQuery(5000, near.latitude, near.longitude, 50))
        assertTrue("Avanzó 60 m y no pidió calles", p.shouldQuery(5000, far.latitude, far.longitude, 50))
    }

    @Test fun parqueado_cuandoLleganLasCalles_laFlechaSePega() {
        RoadMatcher.clearAll()
        val g = Sim.ll(100.0, 8.0)
        assertTrue(RoadMatcher.match(g.latitude, g.longitude, 4f, 0f, null, 0) == null)
        val a = Sim.ll(0.0, 0.0); val b = Sim.ll(300.0, 0.0)
        RoadMatcher.addLines(listOf(listOf(doubleArrayOf(a.latitude, a.longitude), doubleArrayOf(b.latitude, b.longitude))), g.latitude, g.longitude)
        val m = RoadMatcher.match(g.latitude, g.longitude, 4f, 0f, null, 3000)
        assertTrue("Llegaron las calles y la flecha no se pegó", m != null && Math.abs(Sim.east(m.first)) < 1)
    }
}
