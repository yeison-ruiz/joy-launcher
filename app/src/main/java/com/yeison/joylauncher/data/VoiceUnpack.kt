package com.yeison.joylauncher.data

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Abre el paquete de la voz por pedazos. De corrido tardaba más de diez minutos en la pantalla del carro, y si se apagaba
 * empezaba de cero. El paquete son 162 bloques independientes: con un índice de dónde empieza cada uno se abren varios a
 * la vez, se sabe cuánto falta y, si se corta, sigue donde iba.
 */
class VoiceUnpack(index: List<String>) {
    class Part(val name: String, val at: Long, val size: Long)
    class Block(val from: Long, val to: Long, val at: Long)       // de qué bit a qué bit, y en qué byte de lo ya abierto cae
    val parts = index.filter { it.startsWith("F ") }.map { l -> l.split(' ').let { Part(it[1], it[2].toLong(), it[3].toLong()) } }
    val blocks = index.filter { it.startsWith("B ") }.map { l -> l.split(' ').let { Block(it[1].toLong(), it[2].toLong(), it[3].toLong()) } }

    fun run(pack: File, dir: File, threads: Int, onPercent: (Int) -> Unit) {
        val marks = File(dir, MARKS)
        if (!marks.exists()) { dir.deleteRecursively(); dir.mkdirs(); marks.createNewFile() }
        // La última línea pudo quedar a medias si se apagó escribiendo
        val done = marks.readText().substringBeforeLast('\n', "").lines().mapNotNull { it.toIntOrNull() }.toSet()
        marks.writeText(done.joinToString("") { "$it\n" })      // sin el pedazo de línea, que se pegaría a la siguiente
        for (p in parts) RandomAccessFile(File(dir, p.name), "rw").use { if (it.length() != p.size) it.setLength(p.size) }
        val todo = ConcurrentLinkedQueue(blocks.indices.filter { it !in done }); val n = AtomicInteger(done.size); val fail = AtomicReference<Throwable?>()
        onPercent(n.get() * 100 / blocks.size)
        val crew = List(threads) { Thread {
            try {
                RandomAccessFile(pack, "r").use { src ->
                    while (fail.get() == null) {
                        val i = todo.poll() ?: break
                        write(dir, blocks[i].at, open(src, blocks[i]))
                        synchronized(marks) { marks.appendText("$i\n") }
                        onPercent(n.incrementAndGet() * 100 / blocks.size)
                    }
                }
            } catch (e: Throwable) { fail.compareAndSet(null, e) }
        }.apply { name = "voz-abre-$it"; priority = Thread.MIN_PRIORITY + 1; start() } }
        crew.forEach { it.join() }
        fail.get()?.let { throw it }
        marks.delete()
    }

    /** Un bloque suelto, convertido en un archivo bzip2 completo. Trae su propia suma: si llegó dañado, falla. */
    internal fun open(src: RandomAccessFile, b: Block): ByteArray {
        val first = b.from / 8; val shift = (b.from % 8).toInt(); val bits = b.to - b.from
        val raw = ByteArray(((b.to + 7) / 8 - first).toInt() + 1)
        synchronized(src) { src.seek(first); var k = 0; while (k < raw.size) { val r = src.read(raw, k, raw.size - k); if (r < 0) break; k += r } }
        val out = ByteArray(4 + ((bits + 80 + 7) / 8).toInt())
        "BZh9".forEachIndexed { k, c -> out[k] = c.code.toByte() }
        val full = (bits / 8).toInt(); val rest = (bits % 8).toInt()
        fun at(k: Int) = ((((raw[k].toInt() and 255) shl 8) or (raw.getOrElse(k + 1) { 0 }.toInt() and 255)) ushr (8 - shift)) and 255
        for (k in 0 until full) out[4 + k] = at(k).toByte()
        if (rest > 0) out[4 + full] = (at(full) and (0xFF00 ushr rest) and 255).toByte()
        // Cierre: la marca de fin y la suma del bloque (bytes 6 a 9)
        var p = (4L + full) * 8 + rest
        fun put(v: Long, n: Int) { for (k in n - 1 downTo 0) { if ((v ushr k) and 1L == 1L) out[(p / 8).toInt()] = (out[(p / 8).toInt()].toInt() or (0x80 ushr (p % 8).toInt())).toByte(); p++ } }
        put(0x177245385090L, 48); for (k in 10..13) put((out[k].toInt() and 255).toLong(), 8)
        return BZip2CompressorInputStream(ByteArrayInputStream(out)).use { it.readBytes() }
    }

    private fun write(dir: File, at: Long, data: ByteArray) {
        for (p in parts) {
            val a = maxOf(at, p.at); val b = minOf(at + data.size, p.at + p.size)
            if (a < b) RandomAccessFile(File(dir, p.name), "rw").use { it.seek(a - p.at); it.write(data, (a - at).toInt(), (b - a).toInt()); it.fd.sync() }
        }
    }
    companion object { const val MARKS = "hechos" }
}
