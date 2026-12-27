package com.yeison.joylauncher.data

import com.google.android.gms.maps.model.LatLng
import com.yeison.joylauncher.data.PlaceChoice.Pick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A dónde te lleva cuando dices un nombre. Nace de "Cocora" → un café a 267 km. */
class PlaceChoiceTest {
    private fun p(n: String, addr: String) = Place(n, addr, LatLng(4.5, -75.6))
    private val cafeBogota = p("Kokora café", "Cra. 7 #45-10, Bogotá, Colombia") to 180_000.0

    @Test fun elCasoReal_cocoreSeEntiendeCocora() {
        for (q in listOf("cocore", "Cocore", "cocora", "Kokora", "Cócora", "el Cocora", "valle de cocora", "valle del cocore", "Cocore, Armenia"))
            assertEquals("Con \"$q\"", "Valle de Cocora, Salento, Quindío", PlaceChoice.local(q) ?: PlaceChoice.misheard(q))
    }

    @Test fun unCafeAOtraCiudad_noArrancaSolo() {
        assertTrue(PlaceChoice.decide("cocore", listOf(cafeBogota)) is Pick.Ask)
        assertTrue("Ni aunque el nombre sea igualito", PlaceChoice.decide("kokora café", listOf(cafeBogota)) is Pick.Ask)
    }

    @Test fun siHayUnoAquiConEseNombre_vaAlDeAqui() {
        val aqui = p("Kokora café", "Cl. 10 #14-20, Armenia, Quindío, Colombia")
        assertEquals(Pick.Go(aqui), PlaceChoice.decide("kokora cafe", listOf(cafeBogota, aqui to 3_000.0)))
    }

    @Test fun siNombrasLaCiudad_vaSinPreguntar() {
        val cali = p("Cali", "Cali, Valle del Cauca, Colombia"); assertEquals(Pick.Go(cali), PlaceChoice.decide("cali", listOf(cali to 140_000.0)))
        val aero = p("Aeropuerto El Dorado", "Ac. 26 #103-9, Bogotá, Colombia"); assertEquals(Pick.Go(aero), PlaceChoice.decide("aeropuerto de bogotá", listOf(aero to 170_000.0)))
        assertEquals(Pick.Go(cafeBogota.first), PlaceChoice.decide("kokora café en Bogotá", listOf(cafeBogota)))
    }

    @Test fun cadenaConVariasSedes_laMasCercana() {
        val a = p("Olímpica", "Norte, Armenia"); val b = p("Olímpica Centro", "Centro, Armenia"); val lejos = p("Olímpica", "Medellín, Antioquia")
        assertEquals(Pick.Nearest(listOf(b, a)), PlaceChoice.decide("olimpica", listOf(lejos to 190_000.0, a to 5_000.0, b to 900.0)))
        assertEquals("Dijiste cuál: respeta el orden", Pick.Go(a), PlaceChoice.decide("olimpica del norte", listOf(a to 5_000.0, b to 900.0)))
    }

    @Test fun losPueblosConNombreRepetido_sonLosDeAqui() {
        assertEquals("Córdoba, Quindío", PlaceChoice.local("Córdoba")); assertEquals("Génova, Quindío", PlaceChoice.local("genova"))
        assertEquals("Balboa, Risaralda", PlaceChoice.local("balboa")); assertEquals("La Tebaida, Quindío", PlaceChoice.local("la tebaida"))
    }

    @Test fun noCorrigeLoQueSiEstabaBien() {
        for (q in listOf("cocoa", "olimpica", "bogota", "manizales", "cartago", "restaurante montenegro", "clinica central", "portal del quindio", "unicentro", "cordillera"))
            { assertNull("Cambió \"$q\"", PlaceChoice.local(q)); assertNull("Corrigió \"$q\"", PlaceChoice.misheard(q)) }
    }

    @Test fun sinResultados_oSinGps() {
        assertEquals(Pick.None, PlaceChoice.decide("x", emptyList()))
        val a = p("Parque de la Vida", "Armenia"); assertEquals(Pick.Go(a), PlaceChoice.decide("parque de la vida", listOf(a to null)))
    }
}
