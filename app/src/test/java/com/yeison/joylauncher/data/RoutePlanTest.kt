package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random

/** "Cuando está en la ruta no se inventará otras rutas de imprevisto". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RoutePlanTest {
    private fun route(pts: List<LatLng>, sec: Int = 600) = RouteInfo(pts, sec, 3000)
    private fun straight(from: Int, to: Int) = (from..to step 25).map { Sim.ll(it.toDouble(), 0.0) }
    private val mine = route(straight(0, 3000))
    /** Igual, pero con un desvío de una cuadra (el 10 % del camino). */
    private val detour = route(straight(500, 1500) + (1525..1775 step 25).map { Sim.ll(it.toDouble(), 90.0) } + straight(1800, 3000), 500)

    @Test fun alRefrescarElTrafico_noCambiaDeCamino() {
        assertSame("Aceptó un desvío", mine, RoutePlan.choose(listOf(detour), mine, false))
        assertSame("Sin internet", mine, RoutePlan.choose(emptyList(), mine, false))
    }

    @Test fun laMismaRutaMasCorta_siSeActualiza() {
        val ahead = route(straight(800, 3000), 450)
        assertSame(ahead, RoutePlan.choose(listOf(detour, ahead), mine, false))
    }

    @Test fun soloCambiaSiTeSaliste() {
        assertSame(detour, RoutePlan.choose(listOf(detour), mine, true))
    }

    @Test fun andandoPorLaRuta_nuncaDiceQueTeSaliste() {
        val t = RouteTracker(RouteGeometry(mine.points, emptyList())); val r = Random(9)
        var n = 0.0
        while (n < 2900) {
            n += 12
            val jump = if (r.nextInt(15) == 0) 90.0 else 0.0   // brincos sueltos del GPS
            val res = t.update(Sim.ll(n + r.nextGaussian() * 5, jump + r.nextGaussian() * 6), 0f, 8f)!!
            assertFalse("A los ${n.toInt()} m recalculó sin haberte salido", res.leftRoute)
        }
    }

    @Test fun trasUnCorteDelGps_sigueEnLaMismaRuta() {
        // Puntos cada 5 m: 120 tramos son solo 600 m; el corte fue de 1,2 km
        val pts = (0..3000 step 5).map { Sim.ll(it.toDouble(), 0.0) }
        val t = RouteTracker(RouteGeometry(pts, emptyList()))
        for (n in 10..300 step 10) t.update(Sim.ll(n.toDouble(), 0.0), 0f, 5f, n * 100L)
        for (n in 1500..1700 step 10) {
            val res = t.update(Sim.ll(n.toDouble(), 3.0), 0f, 5f, n * 100L)!!   // a 10 m/s, el corte duró 2 minutos
            assertFalse("Después del corte recalculó estando en la ruta", res.leftRoute)
            assertTrue(res.progress.offRouteMeters < 10)
        }
    }

    @Test fun siTeSalesDeVerdad_recalculaPronto() {
        val t = RouteTracker(RouteGeometry(mine.points, emptyList()))
        for (n in 10..500 step 10) t.update(Sim.ll(n.toDouble(), 0.0), 0f, 5f)
        var at = -1
        for (s in 1..20) if (at < 0 && t.update(Sim.ll(500.0, s * 10.0), 90f, 5f)!!.leftRoute) at = s
        assertTrue("Tardó $at s en darse cuenta", at in 5..12)
    }

    @Test fun conGpsMalo_noRecalcula() {
        val t = RouteTracker(RouteGeometry(mine.points, emptyList()))
        for (s in 1..30) assertFalse(t.update(Sim.ll(500.0, 100.0), 0f, 80f)!!.leftRoute)
    }

    @Test fun elAvisoDelGiro_noSeRepiteAlRefrescar() {
        val a = Step("Gira", "TURN_LEFT", Sim.ll(700.0, 0.0))
        assertEquals(RoutePlan.stepKey(a), RoutePlan.stepKey(a.copy(instruction = "Gira a la izquierda")))
        assertNotEquals(RoutePlan.stepKey(a), RoutePlan.stepKey(a.copy(start = Sim.ll(900.0, 0.0))))
    }
}
