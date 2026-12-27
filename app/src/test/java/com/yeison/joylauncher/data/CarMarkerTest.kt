package com.yeison.joylauncher.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** El sedán blanco 3D: que el modelo esté sano y liviano, y que vuelva la flecha si la pantalla no puede. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CarMarkerTest {
    private val file = listOf(File("src/main/assets/joy_sedan.glb"), File("app/src/main/assets/joy_sedan.glb")).first { it.exists() }
    private val buf = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    private val jsonLen = buf.getInt(12)
    private val json = JSONObject(String(file.readBytes(), 20, jsonLen))
    private val bin = 20 + jsonLen + 8
    private fun prims() = json.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private fun acc(i: Int) = json.getJSONArray("accessors").getJSONObject(i)
    private fun start(i: Int) = bin + json.getJSONArray("bufferViews").getJSONObject(acc(i).getInt("bufferView")).getInt("byteOffset")
    private fun name(p: JSONObject) = json.getJSONArray("materials").getJSONObject(p.getInt("material")).getString("name")
    private fun bound(p: JSONObject, k: String, axis: Int) = acc(p.getJSONObject("attributes").getInt("POSITION")).getJSONArray(k).getDouble(axis)

    @Test fun elArchivoEstaCompleto() {
        assertEquals(0x46546C67, buf.getInt(0)); assertEquals(2, buf.getInt(4)); assertEquals(file.length().toInt(), buf.getInt(8))
        for (p in prims()) {
            val n = acc(p.getJSONObject("attributes").getInt("POSITION")).getInt("count")
            val idx = p.getInt("indices"); val s = start(idx)
            for (i in 0 until acc(idx).getInt("count")) assertTrue("Punto inexistente en ${name(p)}", (buf.getShort(s + i * 2).toInt() and 0xffff) < n)
            val v = start(p.getJSONObject("attributes").getInt("NORMAL"))
            for (i in 0 until n) { val l = (0..2).sumOf { a -> buf.getFloat(v + i * 12 + a * 4).toDouble().let { it * it } }; assertTrue("Luz dañada en ${name(p)}: $l", l in 0.98..1.02) }
        }
    }

    @Test fun esLiviano() {
        assertTrue("Pesa ${file.length() / 1024} KB", file.length() < 250 * 1024)
        val tri = prims().sumOf { acc(it.getInt("indices")).getInt("count") / 3 }
        assertTrue("Tiene $tri triángulos", tri < 10_000)
        assertFalse("Trae fotos pegadas", json.has("images"))
    }

    @Test fun tamanoDeCarro_yMiraParaAdelante() {
        val ps = prims().filter { !name(it).startsWith("sombra") }
        fun size(a: Int) = ps.maxOf { bound(it, "max", a) } - ps.minOf { bound(it, "min", a) }
        assertTrue("Largo ${size(2)}", size(2) in 4.2..4.8); assertTrue("Ancho ${size(0)}", size(0) in 1.7..2.3); assertTrue("Alto ${size(1)}", size(1) in 1.1..1.6)
        assertTrue("Flota o está enterrado", Math.abs(ps.minOf { bound(it, "min", 1) }) < 0.05)
        // Igual que el modelo anterior: luces blancas hacia +Z, rojas hacia -Z. Al revés el carro iría en reversa.
        assertTrue(ps.any { name(it) == "luz_blanca" && bound(it, "min", 2) > 1.5 })
        assertTrue(ps.any { name(it) == "luz_roja" && bound(it, "max", 2) < -1.5 })
    }

    @Test fun esSimetrico_yTraeTodasSusPartes() {
        for (n in listOf("pintura", "vidrio", "llanta", "rin", "placa", "luz_blanca", "luz_roja", "sombra0"))
            assertTrue("Falta: $n", prims().any { name(it) == n })
        for (p in prims()) assertEquals("${name(p)} quedó de un solo lado", -bound(p, "min", 0), bound(p, "max", 0), 0.02)
    }

    private fun MarkerChoice.run(secs: Int, fps: Int, moving: Boolean = true) = repeat(secs) { second(fps, moving) }

    @Test fun siVaFluido_seQuedaElCarrito() { val m = MarkerChoice(); m.run(3600, 22); assertTrue(m.car) }

    @Test fun quietoOCargando_noLoQuita() {
        val m = MarkerChoice(); m.run(600, 1, moving = false); m.run(MarkerChoice.WARM_UP, 3); m.run(300, 20)
        assertTrue(m.car)
    }

    @Test fun siElCarritoLoPoneLento_vuelveLaFlecha() {
        val m = MarkerChoice(); m.run(30, 7); assertFalse("Siguió con el carrito a 7 cuadros", m.car)
        m.run(30, 20); m.run(600, 5)
        assertFalse(m.car); assertTrue(m.settledOnArrow)
        assertFalse("Al volver a prender lo intentó otra vez", MarkerChoice(startWithCar = false).car)
    }

    @Test fun siLaFlechaVaIgualDeLenta_noEraElCarrito() {
        val m = MarkerChoice(); m.run(30, 8); m.run(30, 8)
        assertTrue(m.car); assertFalse(m.settledOnArrow)
        m.run(600, 8); assertTrue("Se quedó cambiando de uno a otro", m.car)
    }

    @Test fun conTodoPrendidoYLento_primeroLasLuces() {
        val m = MarkerChoice(withLights = true, smooth = true); m.run(30, 8)
        assertFalse(m.lights); assertFalse("Culpó al suavizado sin probar sin luces", m.tooSmooth); assertTrue(m.car)
        m.run(600, 20); assertFalse(m.tooSmooth); assertTrue(m.car)
    }

    @Test fun conSuavizadoFluido_noTocaNada() { val m = MarkerChoice(smooth = true); m.run(3600, 20); assertTrue(m.car); assertFalse(m.tooSmooth) }

    @Test fun suavizadoLento_seQuitaPrimeroEl_yNoDescartaElCarrito() {
        val m = MarkerChoice(smooth = true); m.run(30, 7); m.run(30, 20)
        assertTrue(m.tooSmooth); assertFalse("Descartó el carrito por culpa del suavizado", m.keepArrow)
        val next = MarkerChoice(smooth = false); next.run(600, 18); assertTrue(next.car); assertFalse(next.tooSmooth)
    }

    @Test fun lentoTambienSinSuavizado_siGuardaLaFlecha() { val m = MarkerChoice(); m.run(30, 7); m.run(30, 20); assertTrue(m.keepArrow); assertFalse(m.tooSmooth) }
}
