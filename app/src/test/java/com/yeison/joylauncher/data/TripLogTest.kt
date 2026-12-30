package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** La caja negra: que grabe, y que no cuente de dónde sales ni a dónde llegas. */
@RunWith(RobolectricTestRunner::class)
class TripLogTest {
    private fun p(n: Double, e: Double = 0.0) = Sim.ll(n, e)
    private fun fix(k: String, n: Double, e: Double = 0.0) = TripLog.line(k, n.toLong(), arrayOf(p(n, e).latitude, p(n, e).longitude, 5f))
    private fun pack(vararg n: Double) = TripLog.pack(n.map { doubleArrayOf(p(it).latitude, p(it).longitude) })
    private fun places(l: List<String>) = l.flatMap { s -> Regex("""(-?\d+\.\d{6})[,;](-?\d+\.\d{6})""").findAll(s).map { com.google.android.gms.maps.model.LatLng(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) } }

    @Test fun borraDeDondeSalesYADondeLlegas() {
        val l = listOf("H,0,1.154,0", "R,1," + pack(0.0, 100.0, 500.0, 1500.0, 2500.0, 2900.0, 3000.0), "S,2,0," + pack(10.0, 90.0), "S,2,0," + pack(400.0, 480.0), "S,3,1," + pack(1000.0, 1100.0)) +
            (0..300).flatMap { val n = it * 10.0; listOf(fix("f", n), fix("L", n), fix("C", n)) } + listOf(fix("f", 3000.0), "X,9")
        val out = TripTrim.trim(l)!!
        val seen = places(out); assertTrue(seen.size > 100)
        for (q in seen) assertTrue("Quedó un punto a ${Sim.north(q).toInt()} m", Sim.north(q) in 299.0..2701.0)
        assertTrue(out.first().startsWith("H")); assertEquals(2, out.count { it.startsWith("S") }); assertEquals(1, out.count { it.startsWith("R") })
    }
    @Test fun siElDestinoNoSeAlcanza_tampocoSale() {
        val l = listOf("R,1," + pack(0.0, 1000.0, 2000.0, 5000.0, 8800.0, 9000.0)) + (0..200).map { fix("f", it * 10.0) }
        assertTrue(places(TripTrim.trim(l)!!.filter { it.startsWith("R") }).all { Sim.north(it) < 8701 })
    }
    @Test fun muyCorto_noHayNadaQueMandar() {
        assertNull(TripTrim.trim((0..25).map { fix("f", it * 10.0) })); assertNull(TripTrim.trim(emptyList())); assertNull(TripTrim.trim(listOf("H,0", "X,1", "basura", ",,,")))
    }
    @Test fun grabaYSigueDespuesDeApagar() {
        val c = RuntimeEnvironment.getApplication()
        TripLog.start(c); assertTrue(TripLog.on)
        for (i in 0..150) TripLog.add("f", p(i * 10.0).latitude, p(i * 10.0).longitude, 5f)
        TripLog.stop(c); assertFalse(TripLog.on)
        val f = TripLog.export(c)!!; assertTrue(f.readLines().size > 60); assertTrue(TripLog.has(c))
        TripLog.add("f", 1.0, 1.0); assertFalse(TripLog.export(c)!!.readText().contains("1.000000"))
        TripLog.resume(c); assertFalse("Se prendió sola después de pararla", TripLog.on)
    }
    @Test fun elCelularLoBaja_soloConElCodigo() {
        val c = RuntimeEnvironment.getApplication(); val f = java.io.File(c.cacheDir, "v.txt").apply { writeText("hola") }
        val s = TripShare(f); val a = s.start()
        println("OK? \"direccion\" $a · ${s.trouble} · " + java.net.NetworkInterface.getNetworkInterfaces().toList().joinToString { it.name + it.inetAddresses.toList() })
        assertNotNull("No dio dirección: ${s.trouble}", a); a!!
        fun get(path: String) = java.net.Socket(a.substringBefore(':'), a.substringAfter(':').substringBefore('/').toInt()).use { k -> k.getOutputStream().write("GET $path HTTP/1.1\r\n\r\n".toByteArray()); k.getInputStream().bufferedReader().readText() }
        assertTrue(get("/" + a.substringAfter('/')).endsWith("hola")); assertTrue(get("/").startsWith("HTTP/1.1 404")); assertTrue(get("/99999").startsWith("HTTP/1.1 404")); s.stop()
    }
}
