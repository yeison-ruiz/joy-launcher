package com.yeison.joylauncher.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * La voz 7 ya grabada. La pantalla del carro tarda 9 segundos en inventar cada segundo de voz: aquí solo la reproduce.
 * Este objeto decide con qué grabaciones se arma una frase; lo que no está grabado (nombres de sitios) se dice de otra forma.
 */
class RecordedScript(private val keys: Set<String>) {
    /** [clips]: claves en orden. [exact]: dice lo mismo que se pidió; si no, quitó un nombre. */
    class Take(val clips: List<String>, val exact: Boolean)

    fun plan(raw: String): Take? {
        val text = raw.replace("la IA", "la inteligencia artificial")
        whole(text)?.let { return it }
        val out = ArrayList<String>(); var exact = true; var turn = false; var missing = false
        for (s in VoiceText.clean(text).split(Regex("(?<=[.!?;:])\\s+")).filter { s -> s.any { it.isLetter() } }) {
            val t = one(s)
            if (t == null) { missing = true; continue }
            out += t.first; exact = exact && t.second != LOSSY; if (t.second == TURN || t.second == LOSSY_TURN) turn = true
            if (t.second == LOSSY_TURN) exact = false
        }
        if (out.isEmpty() || (missing && !turn)) return null      // en un giro, lo de más ("hay peajes") se puede callar
        return Take(out, exact && !missing)
    }

    /** Respuestas que traen un nombre: se dicen sin él. */
    private fun whole(t: String): Take? {
        fun r(vararg c: String) = Take(c.toList(), false)
        fun has(p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(t)
        return when {
            has("^Mensaje de |^.{1,40} dice: ") -> null
            has("^Listo, vamos: ") -> r("listo vamos para allá")
            has("^Vamos a la .+ más cercana") -> Take(listOf("vamos a la más cercana") + dist(t).let { if (it == null) emptyList() else listOf("está a", it) } + "si quieres otra escógela en la lista", false)
            has("^Vamos (a|para) ") && key(VoiceText.clean(t)) !in keys -> r("listo vamos para allá")
            has("^No encontré la app ") -> r("no encontré esa aplicación")
            has("^No encontré .+ cerca") -> r("no encontré eso cerca de aquí")
            has("^No encontré (?!una? ruta|un modelo)") -> r("no encontré esa música")
            has("^Solo encontré ") -> Take(listOf("solo encontré uno") + dist(t).let { if (it == null) emptyList() else listOf("queda a", it) } + "si es ese tócalo en la lista", false)
            has("^Todavía no tengo guardado ") -> r("ese lugar todavía no está guardado", "cuando estés allá di guarda aquí")
            has("^(Listo, )?guardé (?!la cámara|el policía)") -> Take(listOf("listo quedó guardado") + if (has("llévame")) listOf("cuando quieras me dices que te lleve") else emptyList(), false)
            has("^¿Qué le respondo") -> r("qué le respondo")
            has("^Listo, le respondí") -> r("listo ya le respondí")
            has("^Hay una versión nueva") -> r("hay una versión nueva", "toca actualizar")
            has("^Llegaste a ") -> r("llegaste a tu destino", "buen viaje")
            has("^Encontré una ruta \\d+ min") -> Take(listOf("encontré una ruta más rápida te ahorras") + minutes(Regex("\\d+").find(t)!!.value.toInt()) + "di oye joy cámbiala", true)
            has("^Hay más tráfico adelante") -> Regex("\\d+").find(t)?.let { Take(listOf("hay más tráfico adelante llegarías más tarde unos") + minutes(it.value.toInt()), true) }
            else -> null
        }?.takeIf { it.clips.all(keys::contains) }
    }

    private fun one(s: String): Pair<List<String>, Int>? {
        val k = key(s)
        if (k in keys) return listOf(k) to FULL
        // "En 300 metros, gira…"
        Regex("^En (.{2,60}?(?:metros|kilómetros?)), (.+)$", RegexOption.IGNORE_CASE).find(s)?.let { m ->
            val d = dist(m.groupValues[1])?.let { "en $it" }?.takeIf { it in keys } ?: return@let
            val rest = one(m.groupValues[2]) ?: return@let
            return (listOf(d) + rest.first) to if (rest.second == FULL) TURN else rest.second
        }
        Regex("^en (.+(?:metros|kilómetros?))$").find(k)?.let { m -> dist(m.groupValues[1])?.let { return listOf("en $it") to FULL } }
        Regex("^(ojo cámara de fotomultas) en (.+ metros)$").find(k)?.let { m -> dist(m.groupValues[2])?.let { return listOf(m.groupValues[1], "en $it") to FULL } }
        Regex("^(.+) minutos?$").find(k)?.let { m -> value(m.groupValues[1])?.let { return minutes(it) to FULL } }
        Regex("^son (.+) minutos?$").find(k)?.let { m -> value(m.groupValues[1])?.let { return (listOf("son") + minutes(it)) to FULL } }
        Regex("^te faltan (.+) minutos? y (.+)$").find(k)?.let { m -> val n = value(m.groupValues[1]); val d = dist(m.groupValues[2])
            if (n != null && d != null) return (listOf("te faltan") + minutes(n) + d) to FULL }
        Regex("^llegas a las? (\\p{L}+) (.+?) (de la \\p{L}+)$").find(k)?.let { m ->
            val h = if (m.groupValues[1] == "una") "llegas a la una" else "llegas a las " + m.groupValues[1]
            listOf(h, m.groupValues[2], m.groupValues[3]).let { if (it.all(keys::contains)) return it to FULL } }
        Regex("^encontré (.+)$").find(k)?.let { m -> value(m.groupValues[1])?.let { return listOf("encontré veinte") to LOSSY } }
        if (k.startsWith("el más cerca es ")) return (dist(k.substringAfterLast(" a ", ""))?.let { listOf("el más cerca está a", it) } ?: emptyList()) to LOSSY
        return turn(k)
    }

    /** Un giro de Google, escrito como sea, se reconoce por lo que manda hacer y por la calle. */
    private fun turn(k: String): Pair<List<String>, Int>? {
        val p = plain(k); val side = when { "derecha" in p -> "derecha"; "izquierda" in p -> "izquierda"; else -> null }
        fun has(r: String) = Regex("\\b(?:$r)").containsMatchIn(p)
        val order = ORDER.entries.firstOrNull { has(it.key + "\\b") }?.value
        val head = when {
            has("rotonda|glorieta") -> if (order != null) "en la rotonda toma la $order salida" else if (has("^(sal|abandona)")) "sal de la rotonda" else if (has("^(entra|incorpora)")) "entra a la rotonda" else "en la rotonda continúa"
            has("destino") -> return listOf(if (side != null) "tu destino está a la $side" else "llegaste a tu destino") to TURN
            has("cambio de sentido|media vuelta|vuelta en u|giro en u|en forma de u") -> "da la vuelta en u"
            has("mantente|mantengase|mantenerse|permanece") && side != null -> "mantente a la $side"
            has("salida|rampa|desvio") -> if (side != null) "toma la salida a la $side" else "toma la salida"
            has("incorpora") -> "incorpórate a la vía"
            side != null && has("leve|liger|suave") -> "gira levemente a la $side"
            side != null && has("cerrad|pronunciad") -> "gira cerrado a la $side"
            side != null -> "gira a la $side"
            has("continua|sigue|siga|dirigete|dirijase|avanza|ve\\b|conduce") -> "continúa"
            else -> return null
        }
        val named = has("calle|carrera|avenida|diagonal|transversal|autopista|variante|via\\b|hacia|por|en direccion")
        val street = street(k)
        return listOfNotNull(head, street).let { l -> if (l.all(keys::contains)) l to (if (street != null || !named) TURN else LOSSY_TURN) else null }
    }

    private fun street(k: String): String? {
        val w = k.split(' ')
        for (i in w.indices) if (w[i] in KINDS) for (n in minOf(9, w.size - i) downTo 2) {
            val c = "por la " + w.subList(i, i + n).joinToString(" ")
            // "carrera sesenta y uno" no es la sesenta
            if (c in keys && w.getOrNull(i + n) !in setOf("y", "mil")) return c
        }
        for (i in w.indices) if (w[i] == "hacia") for (n in minOf(5, w.size - i) downTo 2) w.subList(i, i + n).joinToString(" ").let { if (it in keys) return it }
        return null
    }

    private fun minutes(n: Int): List<String> = if (n <= 60) listOf(spoken(n.coerceAtLeast(1), "minuto")) else
        listOf(if (n / 60 == 1) "una hora" else VoiceText.number(minOf(n / 60, 12).toLong()) + " horas") + if (n % 60 > 0) listOf(spoken(n % 60, "minuto")) else emptyList()
    private fun spoken(n: Int, unit: String) = key(VoiceText.clean("$n ${unit}s"))

    /** Una distancia, redondeada a lo que hay grabado: "9,4 kilómetros" → "nueve kilómetros y medio". */
    private fun dist(s: String): String? {
        val k = key(VoiceText.clean(s)); val m = Regex("(?:^| )((?:[\\p{L}]+ ){1,7}?)(metros|kilómetros?)(?: |$)")
        for (g in m.findAll(k)) {
            val w = g.groupValues[1].trim().split(' ')
            for (i in w.indices) {
                val say = w.drop(i).joinToString(" "); val km = g.groupValues[2] != "metros"
                val v = if ("coma" in say) { val (a, b) = say.split(" coma ").let { it[0] to it.getOrElse(1) { "" } }; val x = value(a); val y = value(b); if (x == null || y == null) null else x + y / (if (y > 9) 100.0 else 10.0) } else value(say)?.toDouble()
                if (v != null) return near(if (km) v * 1000 else v)
            }
        }
        return null
    }
    private fun near(m: Double): String? {
        if (m < 975) { val step = if (m < 205) 10 else 50; return spoken((Math.round(m / step) * step).toInt().coerceIn(10, 950), "metro").takeIf { it in keys } }
        val half = Math.round(m / 500).toInt()
        if (half < 20) { val k = half / 2; val t = if (k == 1) "un kilómetro" else VoiceText.number(k.toLong()) + " kilómetros"; return (t + if (half % 2 == 1) " y medio" else "").takeIf { it in keys } }
        val km = Math.round(m / 1000).toInt().let { if (it > 60) (Math.round(it / 10.0) * 10).toInt().coerceIn(60, 300) else it }
        return spoken(km, "kilómetro").takeIf { it in keys }
    }

    companion object {
        private const val FULL = 0; private const val LOSSY = 1; private const val TURN = 2; private const val LOSSY_TURN = 3
        private val KINDS = setOf("calle", "carrera", "avenida", "diagonal", "transversal", "autopista", "variante", "vía")
        private val ORDER = linkedMapOf("primera" to "primera", "1a" to "primera", "segunda" to "segunda", "tercera" to "tercera", "cuarta" to "cuarta", "quinta" to "quinta", "sexta" to "sexta")
        private val VALUES: Map<String, Int> by lazy { HashMap<String, Int>().apply { for (n in 0..999) { val s = VoiceText.number(n.toLong()); put(s, n); put(if (s.endsWith("veintiuno")) s.dropLast(9) + "veintiún" else if (s.endsWith("uno")) s.dropLast(1) else s, n) }; put("una", 1) } }
        private fun value(s: String) = VALUES[s.trim()]
        fun key(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
        private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
    }
}

/** Las grabaciones: una lista (clave|m o f|posición|bytes|muestras) y los sonidos en Opus, uno tras otro. */
class RecordedVoice(context: Context) {
    private class Clip(val at: Int, val bytes: Int, val samples: Int)
    private val app = context.applicationContext
    private val clips = HashMap<String, Clip>()
    val script: RecordedScript by lazy {
        app.assets.open("voz7.lista").bufferedReader().useLines { l -> for (x in l) { val p = x.split('|'); if (p.size == 5) clips[p[0] + "|" + p[1]] = Clip(p[2].toInt(), p[3].toInt(), p[4].toInt()) } }
        RecordedScript(clips.keys.mapTo(HashSet()) { it.substringBefore('|') })
    }

    /** El sonido completo de estas claves, a 48 kHz. null = este aparato no pudo abrirlo. No llamar en el hilo principal. */
    fun sound(keys: List<String>): ByteArray? = runCatching {
        script
        val list = keys.mapIndexed { i, k -> val last = i == keys.lastIndex; (if (last) clips["$k|f"] ?: clips["$k|m"] else clips["$k|m"] ?: clips["$k|f"])!! to (!last && "$k|m" !in clips) }
        val out = ByteArrayOutputStream(); val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        try {
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, 1)
            f.setByteBuffer("csd-0", ByteBuffer.wrap("OpusHead".toByteArray() + byteArrayOf(1, 1, 0, 0, 0x80.toByte(), 0xBB.toByte(), 0, 0, 0, 0, 0)))
            val zero = { ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()) }; f.setByteBuffer("csd-1", zero()); f.setByteBuffer("csd-2", zero())
            codec.configure(f, null, null, 0); codec.start()
            val packets = ArrayList<ByteArray>(); val counts = ArrayList<Int>()
            app.assets.openFd("voz7.sonido").use { fd -> fd.createInputStream().channel.use { ch ->
                for ((c, _) in list) {
                    val b = ByteBuffer.allocate(c.bytes); ch.position(fd.startOffset + c.at); while (b.hasRemaining() && ch.read(b) >= 0) Unit
                    val a = b.array(); var p = 0; var n = 0
                    while (p + 2 <= a.size) { val k = ((a[p].toInt() and 255) shl 8) or (a[p + 1].toInt() and 255); packets += a.copyOfRange(p + 2, p + 2 + k); p += 2 + k; n++ }
                    counts += n
                }
            } }
            val pcm = decode(codec, packets)
            var start = 0
            list.forEachIndexed { i, (c, full) ->
                val a = (start + SKIP) * 2; val b = minOf(a + c.samples * 2, pcm.size); if (a < b) out.write(pcm, a, b - a)
                if (i < list.lastIndex) out.write(ByteArray((if (full) 160 else 40) * RATE / 1000 * 2))
                start += counts[i] * FRAME
            }
        } finally { runCatching { codec.stop() }; codec.release() }
        out.toByteArray().takeIf { it.size > RATE / 5 }
    }.onFailure { android.util.Log.e("JOYVOZ", "grabada", it) }.getOrNull()

    private fun decode(codec: MediaCodec, packets: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream(packets.size * FRAME * 2); val info = MediaCodec.BufferInfo(); var i = 0; var end = false; var stereo = false
        val until = android.os.SystemClock.elapsedRealtime() + 8_000
        while (!end) {
            check(android.os.SystemClock.elapsedRealtime() < until) { "el sonido no abre" }
            if (i <= packets.size) { val x = codec.dequeueInputBuffer(5_000); if (x >= 0) {
                if (i == packets.size) codec.queueInputBuffer(x, 0, 0, i * 20_000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                else { codec.getInputBuffer(x)!!.apply { clear(); put(packets[i]) }; codec.queueInputBuffer(x, 0, packets[i].size, i * 20_000L, 0) }
                i++ } }
            while (true) {
                val y = codec.dequeueOutputBuffer(info, if (i > packets.size) 5_000 else 0)
                if (y == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { stereo = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 2; continue }
                if (y < 0) break
                val b = ByteArray(info.size); codec.getOutputBuffer(y)!!.apply { position(info.offset); get(b) }; codec.releaseOutputBuffer(y, false)
                if (stereo) { var k = 0; while (k + 3 < b.size) { out.write(b, k, 2); k += 4 } } else out.write(b)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { end = true; break }
            }
        }
        return out.toByteArray()
    }
    companion object { const val RATE = 48_000; const val FRAME = 960; const val SKIP = 312 }
}
