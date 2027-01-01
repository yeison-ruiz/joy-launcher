package com.yeison.joylauncher.data

/**
 * Prepara lo que va a decir la voz natural. Ella lee mal las cifras y las abreviaturas ("Carrera 14", "Cra.", "9,4 km"):
 * aquí se le pasa todo escrito como se dice.
 */
object VoiceText {
    private val ONES = listOf("cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez", "once", "doce", "trece", "catorce", "quince",
        "dieciséis", "diecisiete", "dieciocho", "diecinueve", "veinte", "veintiuno", "veintidós", "veintitrés", "veinticuatro", "veinticinco", "veintiséis", "veintisiete", "veintiocho", "veintinueve")
    private val TENS = listOf("", "", "", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa")
    private val HUNDREDS = listOf("", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos", "seiscientos", "setecientos", "ochocientos", "novecientos")

    fun number(n: Long): String = when {
        n < 0 -> "menos " + number(-n)
        n < 30 -> ONES[n.toInt()]
        n < 100 -> TENS[(n / 10).toInt()] + if (n % 10 > 0) " y " + ONES[(n % 10).toInt()] else ""
        n == 100L -> "cien"
        n < 1000 -> HUNDREDS[(n / 100).toInt()] + if (n % 100 > 0) " " + number(n % 100) else ""
        n < 1_000_000 -> (if (n / 1000 == 1L) "mil" else short(number(n / 1000)) + " mil") + if (n % 1000 > 0) " " + number(n % 1000) else ""
        n < 1_000_000_000 -> (if (n / 1_000_000 == 1L) "un millón" else short(number(n / 1_000_000)) + " millones") + if (n % 1_000_000 > 0) " " + number(n % 1_000_000) else ""
        else -> n.toString().map { ONES[it - '0'] }.joinToString(" ")
    }
    /** "veintiuno minutos" se dice "veintiún minutos". */
    private fun short(s: String) = if (s.endsWith("veintiuno")) s.dropLast(9) + "veintiún" else if (s.endsWith("uno")) s.dropLast(1) else s

    private fun rx(s: String) = Regex(s, RegexOption.IGNORE_CASE)
    private val STREETS = listOf(
        rx("(?<![\\p{L}\\d])(?:cll|cl|c)\\b\\.?\\s*(?=\\d)") to "Calle ", rx("(?<![\\p{L}\\d])(?:cra|kra|cr|kr|k)\\b\\.?\\s*(?=\\d)") to "Carrera ",
        rx("(?<![\\p{L}\\d])(?:cll|cl)\\.\\s*") to "Calle ", rx("(?<![\\p{L}\\d])(?:cra|kra|cr|kr)\\.\\s*") to "Carrera ",
        rx("(?<![\\p{L}\\d])avda?\\.\\s*|(?<![\\p{L}\\d])av\\b\\.?\\s*") to "Avenida ", rx("(?<![\\p{L}\\d])(?:dg|diag)\\b\\.?\\s*(?=\\d)") to "Diagonal ",
        rx("(?<![\\p{L}\\d])(?:tv|transv|trans)\\b\\.?\\s*(?=\\d)") to "Transversal ", rx("(?<![\\p{L}\\d])aut\\.\\s*") to "Autopista ", rx("(?<![\\p{L}\\d])urb\\.\\s*") to "Urbanización ",
        rx("(?<![\\p{L}\\d])dra\\.\\s*") to "doctora ", rx("(?<![\\p{L}\\d])dr\\.\\s*") to "doctor ", rx("(?<![\\p{L}\\d])sra\\.\\s*") to "señora ", rx("(?<![\\p{L}\\d])sr\\.\\s*") to "señor ",
    )
    private val UNITS = listOf(rx("(?<=\\d)\\s*km\\s*/\\s*h\\b") to " kilómetros por hora", rx("(?<=\\d)\\s*km\\b\\.?(?!\\p{L})") to " kilómetros", rx("(?<=\\d)\\s*m\\b(?!\\p{L})") to " metros",
        rx("(?<=\\d)\\s*mins?\\b\\.?") to " minutos", rx("(?<=\\d)\\s*[°º]\\s*C?\\b|(?<=\\d)\\s*[°º]") to " grados", Regex("(?<=\\d)\\s*%") to " por ciento")
    private val MALE = "(?=\\s+(?:minutos?|metros?|kilómetros?|grados?|segundos?|resultados?|lugares|sitios|pesos|mensajes?|puestos?|años?)\\b)"
    private val ORDER = listOf("primera", "segunda", "tercera", "cuarta", "quinta", "sexta", "séptima", "octava", "novena", "décima")
    private val LETTERS = mapOf("N" to "norte", "S" to "sur", "E" to "este", "O" to "oeste", "W" to "oeste", "A" to "a", "B" to "be", "C" to "ce", "D" to "de", "F" to "efe", "G" to "ge", "H" to "hache")

    /** Todo en palabras, sin símbolos raros. */
    fun clean(raw: String): String {
        var s = raw.replace(Regex("[\\u00A0\\u202F\\u2009]"), " ").replace(Regex("\\s*[\\r\\n]+\\s*"), ". ").replace(Regex("https?://\\S+"), "un enlace")
        for ((a, b) in STREETS) s = a.replace(s, b)
        s = Regex("\\b(\\d{1,2})\\.?\\s?ª").replace(s) { m -> ORDER.getOrNull(m.groupValues[1].toInt() - 1) ?: m.groupValues[1] }
        s = Regex("\\$\\s*(\\d[\\d.]*)").replace(s) { it.groupValues[1] + " pesos" }
        s = rx("\\b(0?[7-9]|1[01])(:\\d{2})?\\s*p\\.?\\s?m\\b\\.?").replace(s) { "${it.groupValues[1]}${it.groupValues[2]} de la noche" }
        s = Regex("\\b(\\d{1,2}):(\\d{2})\\b").replace(s) { m ->
            val h = m.groupValues[1].toInt(); val q = m.groupValues[2].toInt()
            (if (h == 1) "una" else number(h.toLong())) + when (q) { 0 -> " en punto"; 15 -> " y cuarto"; 30 -> " y media"; in 1..9 -> " y " + ONES[q]; else -> " y " + number(q.toLong()) } }
        s = rx("\\ba\\.?\\s?m\\.(?=\\W|$)|(?<!\\p{L})am(?!\\p{L})").replace(s, "de la mañana").let { rx("\\bp\\.?\\s?m\\.(?=\\W|$)|(?<!\\p{L})pm(?!\\p{L})").replace(it, "de la tarde") }
        for ((a, b) in UNITS) s = a.replace(s, b)
        s = s.replace(Regex("\\bno\\.\\s*(?=\\d)", RegexOption.IGNORE_CASE), "número ").replace(Regex("#\\s*(?=\\d)"), "número ")
        s = Regex("(?<![\\d.])\\d{1,3}(?:\\.\\d{3})+(?![\\d.]*\\d)").replace(s) { it.value.replace(".", "") }
        s = Regex("(\\d+)[,.](\\d{1,2})(?!\\d)").replace(s) { number(it.groupValues[1].toLong()) + " coma " + number(it.groupValues[2].toLong()) }
        s = Regex("\\b(\\d{1,3})\\s?([A-HNSOW])\\b(?!\\p{L})").replace(s) { m -> val l = LETTERS[m.groupValues[2]]; if (l == null) m.value else number(m.groupValues[1].toLong()) + " " + l }
        s = Regex("\\b1\\s+(minuto|metro|kilómetro|grado|segundo|peso|mensaje|año)s?\\b").replace(s) { "un " + it.groupValues[1] }
        s = Regex("\\d+$MALE").replace(s) { short(say(it.value)) }
        s = Regex("\\d+").replace(s) { " " + say(it.value) + " " }
        s = s.replace('/', ' ').replace(" - ", ", ").replace('–', ',').replace("&", " y ").replace(Regex("[\"“”«»*_()\\[\\]{}<>|~^=+\\\\]"), " ")
        s = s.filter { it.isLetter() || it.isWhitespace() || it in ".,;:¿?¡!'-" }      // sin emojis
        return s.replace(Regex("\\s+([.,;:?!])"), "$1").replace(Regex("([.,;:])(?:\\s*[.,;:])+"), "$1").replace(Regex("\\s+"), " ").trim(' ', ',', ';', ':', '-')
    }
    private fun say(d: String) = if (d.length > 9 || (d.length > 1 && d[0] == '0')) d.map { ONES[it - '0'] }.joinToString(" ") else number(d.toLong())

    private val SESEO = listOf(rx("(?<=c)c(?=[eiéí])|(?<=x)c(?=[eiéí])") to "s", rx("(?<=s)c(?=[eiéí])") to "", rx("c(?=[eiéí])") to "s", rx("z") to "s")
    /** Como se habla acá: la "z" y la "c" suave suenan "s". La voz las pronuncia a la española. Solo cambia lo que ella lee. */
    fun latin(s: String): String = SESEO.fold(s) { t, (a, b) -> a.replace(t) { m -> if (m.value[0].isUpperCase()) b.uppercase() else b } }

    private val ALONE = Regex("^En [\\p{L} ]{2,34} metros$")
    private val HEAD = Regex("^(En (?:un|[\\p{L} ]{2,34}?) (?:metros|kilómetros?)(?: coma [\\p{L} ]+ kilómetros)?), (.+)$")
    /**
     * Lo parte en frases: suena apenas esté lista la primera, y las que se repiten ("En doscientos metros") se guardan una sola vez.
     */
    fun pieces(raw: String): List<String> = clean(raw).split(Regex("(?<=[.!?;:])\\s+")).flatMap { s ->
        val h = HEAD.find(s)
        if (h != null) listOf(h.groupValues[1] + ",", h.groupValues[2].replaceFirstChar { it.uppercase() }) else if (ALONE.matches(s)) listOf("$s,") else listOf(s)
    }.flatMap { s -> wrap(s) }.map { it.trim() }.filter { p -> p.any { it.isLetter() } }

    /** Una frase larguísima se corta en las comas (o en un espacio). */
    private fun wrap(s: String): List<String> {
        val out = ArrayList<String>(); var rest = s
        while (rest.length > 55) {      // en pedazos cortos: empieza a hablar antes
            val cut = rest.lastIndexOf(", ", 54).takeIf { it > 18 }?.plus(1) ?: if (rest.length <= 150) break else rest.lastIndexOf(' ', 140).takeIf { it > 0 } ?: 140
            out += rest.substring(0, cut).trim(); rest = rest.substring(cut).trim()
        }
        return out + rest
    }

    /** Lo que casi siempre dice: queda guardado desde el principio y sale al instante. */
    const val TEST = "Hola Yeison, así sueno. En 300 metros, gira a la derecha."
    /** Lo que dice mientras prepara una respuesta nueva. */
    const val FILL = "A ver."
    val COMMON: List<String> = listOf(FILL, TEST, "Recalculando ruta", "Listo", "Ruta lista.", "Destino alcanzado. Excelente manejo.", "Llegamos. Viaje completado.", "Buen viaje.", "Listo, ruta más rápida",
        "Vamos para la casa", "Listo, cancelé la ruta", "No te entendí", "Ojo, trancón adelante en un kilómetro", "Curva cerrada a la derecha. Bájale.", "Curva cerrada a la izquierda.",
        "Curva muy cerrada a la derecha.", "Curva muy cerrada a la izquierda.", "¿Qué hacemos hoy?", "¿Vamos a la casa?", "Buenos días, Yeison.", "Buenas tardes, Yeison.", "Buenas noches, Yeison.", "Hola, Yeison.") +
        (listOf(200, 190, 180, 170, 160, 150, 140, 130, 120, 110, 100) + listOf(600, 500, 400, 700, 300) + listOf(90, 80, 70, 60, 50, 40)).map { "En $it metros," } +
        (2..8).map { "Encontré $it." } + listOf("¿A cuál vamos?", "Primero conecta Spotify, es una sola vez", "No hay ninguna ruta activa", "Ahora no hay una ruta más rápida", "Listo, te llevo por la ruta más rápida",
            "Vamos para el trabajo", "Todavía no tengo tu ubicación, espera que el GPS la encuentre", "No pude buscar lugares: revisa la conexión", "No tienes mensajes nuevos", "Listo, no respondo",
            "No pude pensar en eso ahora", "Si quieres otra, escógela en la lista") + listOf(30, 40, 50, 60, 80, 100).map { "Ojo, el límite es $it" }
}

/** Qué voz de Android se usa cuando la natural no alcanza. */
object VoicePick {
    /** Las voces de mujer de Google en español (sus nombres no lo dicen). */
    fun woman(name: String) = Regex("-(sfb|esc|eea|eec)-|female", RegexOption.IGNORE_CASE).containsMatchIn(name)
    /** Menos es mejor: primero las que no usan internet, después las latinas, y la de España de última. */
    fun rank(net: Boolean, country: String): Int = (if (net) 100 else 0) + when (country.uppercase()) { "CO" -> 0; "US" -> 1; "MX" -> 2; "419" -> 3; "ES" -> 50; "" -> 40; else -> 4 }
}
