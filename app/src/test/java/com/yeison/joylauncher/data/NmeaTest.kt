package com.yeison.joylauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NmeaTest {
    @Test fun rmc_valido() {
        // 10 nudos = 5,14 m/s
        assertEquals(5.144f, Nmea.speedMs("\$GPRMC,123519,A,4807.038,N,01131.000,E,010.0,084.4,230394,003.1,W*6A")!!, 0.01f)
        assertEquals(0f, Nmea.speedMs("\$GNRMC,123519.00,A,0432.03,N,07540.86,W,0.000,,231226,,,A*7B")!!, 0.001f)
    }
    @Test fun rmc_sinSenal_seIgnora() {
        assertNull(Nmea.speedMs("\$GPRMC,123519,V,,,,,,,230394,,,N*53"))
    }
    @Test fun vtg_kmh() {
        assertEquals(10f, Nmea.speedMs("\$GPVTG,054.7,T,034.4,M,005.5,N,036.0,K,A*48")!!, 0.01f)
    }
    @Test fun vtg_noValido_seIgnora() {
        assertNull(Nmea.speedMs("\$GPVTG,,T,,M,,N,,K,N*2C"))
    }
    @Test fun otrasFrases_noTraenVelocidad() {
        assertNull(Nmea.speedMs("\$GPGGA,123519,4807.038,N,01131.000,E,1,08,0.9,545.4,M,46.9,M,,*47"))
        assertNull(Nmea.speedMs("basura"))
        assertNull(Nmea.speedMs(""))
    }

    @Test fun rmc_posicion() {
        val p = Nmea.position(Sim.rmc(120.0, -80.0, 5f))!!
        val w = Sim.ll(120.0, -80.0)
        assertEquals(w.latitude, p.first, 1e-6); assertEquals(w.longitude, p.second, 1e-6)
        assertNull(Nmea.position("\$GPRMC,123519,V,,,,,,,230394,,,N*53"))
        assertNull(Nmea.position("\$GPVTG,054.7,T,034.4,M,005.5,N,036.0,K,A*48"))
        assertNull(Nmea.position(""))
    }
}
