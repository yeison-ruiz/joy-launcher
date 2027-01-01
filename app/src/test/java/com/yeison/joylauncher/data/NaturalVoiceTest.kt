package com.yeison.joylauncher.data

import com.yeison.joylauncher.VoiceSound
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

/** La voz natural (la 7): lo que lee, lo que baja y lo que guarda. */
class NaturalVoiceTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun says(raw: String, vararg pieces: String) = assertEquals(pieces.toList(), VoiceText.pieces(raw))

    @Test fun lasCallesYLosNumeros_vanEnPalabras() {
        says("En 300 metros, Gira a la derecha por la Carrera 14", "En trescientos metros,", "Gira a la derecha por la Carrera catorce")
        says("Gira a la derecha hacia C. 50\nHay peajes", "Gira a la derecha hacia Calle cincuenta.", "Hay peajes")
        says("toma la 2.ª salida en dirección a Av. Bolívar/Cl. 21N", "toma la segunda salida en dirección a Avenida Bolívar Calle veintiuno norte")
        says("Te faltan 21 minutos y 9,4 kilómetros. Llegas a las 10:42\u202Fp.\u00A0m.", "Te faltan veintiún minutos y nueve coma cuatro kilómetros.", "Llegas a las diez y cuarenta y dos de la noche")
        says("Llegas a las 1:30 p. m.", "Llegas a las una y media de la tarde")
        says("31 grados y 100 %", "treinta y un grados y cien por ciento")
        says("Son $25.000 y 1 minutos", "Son veinticinco mil pesos y un minuto")
        assertEquals("un millón doscientos mil", VoiceText.number(1_200_000)); assertEquals("quinientos uno", VoiceText.number(501)); assertEquals("cien", VoiceText.number(100))
    }

    @Test fun hablaComoAca_noComoEnEspana() {
        for ((a, b) in listOf("En trescientos metros," to "En tresientos metros,", "Gira a la izquierda" to "Gira a la isquierda", "Cerca de la plaza" to "Serca de la plasa", "Zapatería, once y quince" to "Sapatería, onse y quinse",
            "en dirección a la calle doce" to "en direcsión a la calle dose", "excelente manejo" to "exselente manejo", "piscina" to "pisina", "Carrera catorce con Chicó" to "Carrera catorse con Chicó", "a la derecha, casa cinco" to "a la derecha, casa sinco"))
            assertEquals(b, VoiceText.latin(a))
    }

    @Test fun siTocaLaDeAndroid_esLatina_noLaDeEspana() {
        val all = listOf(false to "ES", true to "US", false to "US", false to "AR", false to "CO", true to "ES")
        assertEquals(listOf(false to "CO", false to "US", false to "AR", false to "ES", true to "US", true to "ES"), all.sortedBy { VoicePick.rank(it.first, it.second) })
    }

    @Test fun lasRespuestasDelMapa_empiezanCorto_yLoRepetidoYaEstaListo() {
        val p = VoiceText.pieces("Encontré 5. El más cerca es Restaurante La Fogata, a 350 m. ¿A cuál vamos?"); val ready = VoiceText.COMMON.flatMap(VoiceText::pieces).map { it.lowercase() }.toSet()
        assertEquals("Encontré cinco.", p.first()); assertTrue(p.first().lowercase() in ready); assertTrue(p.last().lowercase() in ready); assertTrue(VoiceText.pieces(VoiceText.FILL).single().lowercase() in ready)
        val largo = VoiceText.pieces("Solo encontré Panadería La Espiga de Oro, y queda bastante lejos de donde estás ahora mismo, así que si es ese tócalo en la lista")
        assertTrue("$largo", largo.size > 1 && largo.all { it.length <= 90 })
    }

    @Test fun laRespuestaDeUnaBusqueda_laDiceLaNatural_aunEnUnaPantallaLenta() {
        val c = VoiceCache(File(tmp.root, "voz/dicho")); c.rhythm = 1.8f       // como el emulador, donde se rendía
        val p = VoiceText.pieces("Encontré 5. El más cerca es Restaurante La Fogata, a 350 m. ¿A cuál vamos?")
        assertTrue(c.worthWaiting(p, 9_000)); c.rhythm = 6f; assertFalse("No puede esperar para siempre", c.worthWaiting(p, 9_000))
    }

    @Test fun nuncaQuedaUnaCifraNiUnSimboloRaro() {
        val r = java.util.Random(7); val bits = listOf("Calle ", "Cra. ", "#", " km", " m, ", "°", "%", ":", ".", ",", "😀", "\n", "/", "ª", "$", "En ", " metros, ", "a. m.", "N", "-", "(", "ñandú ")
        repeat(3000) { val s = (0..r.nextInt(9)).joinToString("") { if (r.nextBoolean()) r.nextInt(100_000).toString() else bits[r.nextInt(bits.size)] }
            for (p in VoiceText.pieces(s)) assertTrue("«$s» → «$p»", p.none { it.isDigit() } && p.length <= 160 && p.any { it.isLetter() }) }
        assertTrue(VoiceText.pieces("😀 123".take(2)).isEmpty())
    }

    @Test fun lasFrasesComunes_seReconocenCuandoSeDicen() {
        val ready = VoiceText.COMMON.flatMap(VoiceText::pieces).map { it.lowercase() }.toSet()
        for (s in listOf("En 180 metros, Gira", "En 500 metros, Gira")) assertTrue(s, VoiceText.pieces(s).first().lowercase() in ready)
        for (s in listOf("Recalculando ruta", "Llegamos. Viaje completado.", "Curva cerrada a la izquierda. Bájale.", "Buenas noches, Yeison. ¿Qué hacemos hoy?")) assertTrue(s, VoiceText.pieces(s).all { it.lowercase() in ready })
    }

    @Test fun siSeCorta_sigueDondeIba() {
        val data = ByteArray(300_000) { (it * 31).toByte() }; val asked = ArrayList<String?>(); var cut = true
        val s = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        Thread { while (!s.isClosed) runCatching { s.accept().use { x ->
            var range: String? = null; val r = x.getInputStream().bufferedReader()
            while (true) { val l = r.readLine() ?: break; if (l.isEmpty()) break; if (l.startsWith("Range:", true)) range = l.substringAfter(':').trim() }
            asked += range; val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0; val o = x.getOutputStream()
            o.write("HTTP/1.1 ${if (from > 0) 206 else 200} OK\r\nContent-Length: ${data.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
            if (cut) { cut = false; o.write(data, from, 120_000) } else o.write(data, from, data.size - from)
            o.flush(); x.shutdownOutput()
        } } }.apply { isDaemon = true; start() }
        try {
            val f = File(tmp.root, "voz.parte"); val url = "http://127.0.0.1:${s.localPort}/v"
            assertTrue(runCatching { VoicePack.fetch(url, f, 300_000) {} }.isFailure); val got = f.length(); assertTrue(got in 1..299_999)
            VoicePack.fetch(url, f, 300_000) {}
            assertArrayEquals(data, f.readBytes()); assertEquals("bytes=$got-", asked.last())
        } finally { s.close() }
    }

    /** Un paquete de mentiras con varios bloques, y su índice buscado bit por bit. */
    private fun pack(data: ByteArray): Pair<File, List<String>> {
        val b = ByteArrayOutputStream(); BZip2CompressorOutputStream(b, 9).use { it.write(data) }; val z = b.toByteArray()
        val f = File(tmp.root, "voz.parte").apply { writeBytes(z) }
        val starts = ArrayList<Long>(); var end = 0L; var w = 0L
        for (k in 0 until z.size * 8) { w = ((w shl 1) or ((z[k / 8].toInt() shr (7 - k % 8)) and 1).toLong()) and 0xFFFFFFFFFFFFL; if (w == 0x314159265359L) starts += k - 47L; if (w == 0x177245385090L) end = k - 47L }
        val u = VoiceUnpack(emptyList()); var at = 0L
        val lines = starts.mapIndexed { i, s -> val t = starts.getOrElse(i + 1) { end }; val n = java.io.RandomAccessFile(f, "r").use { u.open(it, VoiceUnpack.Block(s, t, 0)).size }; "B $s $t $at".also { at += n } }
        assertTrue("Son ${starts.size} bloques", starts.size >= 3); assertEquals(data.size.toLong(), at)
        return f to listOf("F a.onnx 512 1300000", "F voice.bin 1300512 ${data.size - 1300512}") + lines
    }
    private val data = ByteArray(2_900_000).also { java.util.Random(5).nextBytes(it); for (i in it.indices) if (i % 3 == 0) it[i] = 7 }

    @Test fun abreElPaquetePorPedazos_yQuedaIgualito() {
        val (f, index) = pack(data); val to = File(tmp.root, "nuevo"); val seen = java.util.Collections.synchronizedList(ArrayList<Int>())
        VoiceUnpack(index).run(f, to, 3) { seen += it }
        assertArrayEquals(data.copyOfRange(512, 1_300_512), File(to, "a.onnx").readBytes()); assertArrayEquals(data.copyOfRange(1_300_512, data.size), File(to, "voice.bin").readBytes())
        assertEquals(100, seen.max()); assertEquals(setOf("a.onnx", "voice.bin"), to.list()!!.toSet())
    }

    @Test fun siApaganElCarroAbriendola_sigueDondeIba() {
        val (f, index) = pack(data); val to = File(tmp.root, "nuevo"); var n = 0
        assertTrue(runCatching { VoiceUnpack(index).run(f, to, 1) { if (++n == 3) error("se apagó") } }.isFailure)
        File(to, VoiceUnpack.MARKS).appendText("1")       // línea a medias
        val seen = ArrayList<Int>(); VoiceUnpack(index).run(f, to, 1) { seen += it }
        assertTrue("Empezó de cero: $seen", seen.first() > 0)
        assertArrayEquals(data.copyOfRange(512, 1_300_512), File(to, "a.onnx").readBytes()); assertArrayEquals(data.copyOfRange(1_300_512, data.size), File(to, "voice.bin").readBytes())
    }

    @Test fun siLlegoDanada_seDaCuenta() {
        val (f, index) = pack(data); java.io.RandomAccessFile(f, "rw").use { it.seek(f.length() / 2); it.write(ByteArray(50)) }
        assertTrue(runCatching { VoiceUnpack(index).run(f, File(tmp.root, "nuevo"), 2) {} }.isFailure)
    }

    @Test fun elIndiceDeVerdad_cubreTodo() {
        val u = VoiceUnpack(File("src/main/assets/voz7.indice").readLines())
        assertEquals(162, u.blocks.size); assertEquals(VoicePack.FILES.toSet(), u.parts.map { it.name }.toSet()); assertEquals(0L, u.blocks.first().at)
        assertTrue(u.blocks.zipWithNext().all { (a, b) -> a.to == b.from && a.at < b.at }); assertTrue(u.blocks.last().to <= VoicePack.BYTES * 8)
    }

    @Test fun loGuardadoSaleAlInstante_yNoLlenaLaMemoria() {
        val c = VoiceCache(File(tmp.root, "voz/dicho"), max = 100_000)
        assertFalse(c.has("Listo")); c.put("Listo", ByteArray(1000) { 1 }); assertTrue(c.has("listo")); assertEquals(1000, c.get("LISTO")!!.size)
        assertEquals(0L, c.startsIn(listOf("Listo"))); c.rhythm = 2f; assertTrue("Se queda callada en la mitad", c.startsIn(listOf("Listo", "Gira a la derecha por la Carrera catorce")) > 2500); assertTrue(c.startsIn(listOf("Gira a la derecha por la Carrera catorce")) in 4000..9000)
        assertNull("Dice media frase", c.whole(listOf("Listo", "Otra"))); c.put("Otra", ByteArray(500)); assertEquals(1500 + VoiceCache.PAUSE, c.whole(listOf("Listo", "Otra"))!!.size)
        repeat(300) { c.put("frase $it", ByteArray(1000)) }
        assertTrue(File(tmp.root, "voz/dicho").listFiles()!!.sumOf { it.length() } <= 101_000)
    }

    @Test fun conPocaMemoria_noSeCarga_yLaMusicaSigue() {
        val mb = 1024 * 1024L
        assertTrue(VoiceRoom.fits(900 * mb, 180 * mb)); assertFalse(VoiceRoom.fits(450 * mb, 180 * mb))
        assertFalse(VoiceRoom.letGo(60_000, 600 * mb, 180 * mb)); assertTrue(VoiceRoom.letGo(60_000, 250 * mb, 180 * mb)); assertTrue(VoiceRoom.letGo(800_000, 900 * mb, 180 * mb))
        assertFalse("La suelta mientras habla", VoiceRoom.letGo(5_000, 100 * mb, 180 * mb))
    }

    @Test fun enAjustes_siempreDiceQuePasa_yQueTocar() {
        fun s(ready: Boolean, busy: Boolean, text: String = "", chosen: Boolean = true, on: Boolean = false, tried: Boolean = false) = NaturalVoice.of(ready, busy, text, chosen, on, tried)
        assertEquals(NaturalVoice.GET, s(false, false)); assertEquals(NaturalVoice.COMING, s(false, true, "Bajando: 40 %"))
        assertEquals(NaturalVoice.WAITING, s(false, true, "Esperando internet para seguir bajando")); assertEquals(NaturalVoice.WAITING, s(false, true, "Falta espacio: libera unos 400 MB"))
        assertEquals(NaturalVoice.OFF, s(true, false, chosen = false)); assertEquals(NaturalVoice.OPENING, s(true, false))
        assertEquals(NaturalVoice.ON, s(true, false, on = true)); assertEquals(NaturalVoice.FAILED, s(true, false, tried = true))
        for (v in NaturalVoice.values()) assertTrue("$v queda sin explicación", v.say("Bajando: 40 %", 1.2f, "").isNotBlank())
        assertTrue(NaturalVoice.ON.say("", 1.25f, "poca memoria libre (300 MB)").let { "ritmo 1," in it && "poca memoria" in it })
    }

    @Test fun quitaLosSilencios_yDejaElMismoVolumen() {
        val x = FloatArray(44_100 * 2); for (i in 30_000 until 60_000) x[i] = 0.2f * Math.sin(i / 20.0).toFloat()
        val p = VoiceSound.pcm(x); assertEquals(30_000 + 44_100 * 135 / 1000, p.size / 2, 200)
        var top = 0; for (i in 0 until p.size / 2) top = maxOf(top, Math.abs((p[2 * i].toInt() and 255) or (p[2 * i + 1].toInt() shl 8)))
        assertTrue("$top", top in 29_500..30_300); assertEquals(0, VoiceSound.pcm(FloatArray(100)).size)
    }
    private fun assertEquals(a: Int, b: Int, d: Int) = assertTrue("$a vs $b", Math.abs(a - b) <= d)
}
