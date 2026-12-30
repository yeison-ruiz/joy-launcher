package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random

/** La flecha sobre la ruta trazada. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RouteTest {
    private val rnd = Random(11)

    /** Ruta que sube 600 m, da la vuelta y regresa por la calle paralela a 20 m. */
    private fun uRoute(): Pair<RouteGeometry, Int> {
        val pts = mutableListOf<LatLng>()
        for (n in 0..600 step 25) pts += Sim.ll(n.toDouble(), 0.0)
        val turn = pts.size - 1
        pts += Sim.ll(600.0, 20.0)
        for (n in 575 downTo 0 step 25) pts += Sim.ll(n.toDouble(), 20.0)
        return RouteGeometry(pts, emptyList()) to turn
    }

    @Test fun rutaQueRegresaPorLaParalela_noSeSaltaAlRegreso() {
        val (g, turn) = uRoute()
        var lastSeg = 0
        var n = 0.0
        while (n < 560) {
            n += 10
            // GPS con error y corrido hacia la calle del regreso
            val p = Sim.ll(n + rnd.nextGaussian() * 4, 6 + rnd.nextGaussian() * 4)
            val pr = g.progress(p, lastSeg, 0f)!!
            assertTrue("A los ${n.toInt()} m la flecha saltó a la calle del regreso", pr.segIndex < turn)
            assertTrue("La flecha se devolvió en la ruta", pr.segIndex >= lastSeg - 3)
            lastSeg = pr.segIndex
        }
    }

    @Test fun alEmpezar_tomaElTramoCorrecto() {
        val (g, turn) = uRoute()
        // Primera lectura (lastSeg = 0 busca en toda la ruta), a 300 m, entre las dos calles
        val pr = g.progress(Sim.ll(300.0, 9.0), 0, 0f)!!
        assertTrue("Arrancó pegada a la calle del regreso", pr.segIndex < turn)
    }

    @Test fun loQueFalta_vaBajando() {
        val (g, _) = uRoute()
        var lastSeg = 0
        var prev = Double.MAX_VALUE
        var n = 0.0
        while (n < 550) {
            n += 12
            val pr = g.progress(Sim.ll(n + rnd.nextGaussian() * 3, rnd.nextGaussian() * 3), lastSeg, 0f)!!
            assertTrue("La distancia que falta subió ${(pr.remainingMeters - prev).toInt()} m", pr.remainingMeters <= prev + 15)
            prev = pr.remainingMeters; lastSeg = pr.segIndex
        }
    }

    @Test fun distanciaFueraDeRuta_bienMedida() {
        val (g, _) = uRoute()
        val pr = g.progress(Sim.ll(200.0, -50.0), 0, null)!!
        assertEquals(50.0, pr.offRouteMeters, 2.0)
    }

    private fun prog(off: Double) = Progress(0, Sim.ll(0.0, 0.0), off, 0.0, -1, 0.0, 0f)

    @Test fun brincosSueltos_noSueltanLaFlechaDeLaRuta() {
        val lock = RouteLock()
        val offs = listOf(5.0, 80.0, 10.0, 90.0, 70.0, 8.0, 120.0, 65.0, 75.0, 12.0)
        for (o in offs) assertTrue("Un brinco de ${o.toInt()} m soltó la flecha", lock.onRoute(prog(o)))
    }

    @Test fun mismaLectura_noSeCuentaDosVeces() {
        val lock = RouteLock()
        val p = prog(100.0)
        repeat(10) { assertTrue(lock.onRoute(p)) }
    }

    @Test fun lejosPeroSinConfirmar_sigueEnLaLinea_yConfirmado_seSuelta() {
        val lock = RouteLock()
        repeat(12) { assertTrue("El GPS corrido la sacó de la ruta", lock.onRoute(prog(80.0 + it * 5))) }
        assertFalse("Saliste de la ruta y la flecha siguió pegada", lock.onRoute(prog(150.0).copy(left = true)))
        assertTrue("Volviste a la ruta y no se pegó", lock.onRoute(prog(10.0))); assertFalse(lock.onRoute(null))
    }
}
