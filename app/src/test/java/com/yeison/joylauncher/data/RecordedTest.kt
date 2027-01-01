package com.yeison.joylauncher.data

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** La voz 7 grabada: qué dice y que nunca pida un sonido que no existe. */
class RecordedTest {
    private val rows = File("src/main/assets/voz7.lista").readLines().map { it.split('|') }
    private val keys = rows.mapTo(HashSet()) { it[0] }
    private val s = RecordedScript(keys)
    private fun says(raw: String, vararg clips: String) { val t = s.plan(raw); assertEquals(raw, clips.toList(), t?.clips); t!!.clips.forEach { assertTrue("Falta grabar «$it»", it in keys) } }

    @Test fun losGirosDeGoogle_conSuCalle() {
        says("En 300 metros, Gira a la derecha hacia Cra. 14", "en trescientos metros", "gira a la derecha", "por la carrera catorce")
        says("Gira a la izquierda en Cl. 21 Norte", "gira a la izquierda", "por la calle veintiuno norte")
        says("En 1,2 kilómetros, En la rotonda, toma la 2.ª salida hacia Av. Bolívar/Cra. 14", "en un kilómetro", "en la rotonda toma la segunda salida", "por la avenida bolívar")
        says("Mantente a la derecha para continuar por Autopista del Café, sigue las indicaciones para Pereira", "mantente a la derecha", "por la autopista del café")
        says("Dirígete al norte por Cl. 50 hacia Cra. 19", "continúa", "por la calle cincuenta")
        says("Gira ligeramente a la izquierda hacia Pereira", "gira levemente a la izquierda", "hacia pereira")
        says("Haz un cambio de sentido en Cra. 19", "da la vuelta en u", "por la carrera diecinueve")
        says("El destino está a la izquierda.", "tu destino está a la izquierda")
        says("Gira a la derecha hacia Cl. 50\nHay peajes", "gira a la derecha", "por la calle cincuenta")
        says("Ruta lista. 18 minutos. En 450 metros, Gira a la derecha", "ruta lista", "dieciocho minutos", "en cuatrocientos cincuenta metros", "gira a la derecha")
    }

    @Test fun nuncaDiceUnaCalleQueNoEs() {
        says("Gira a la derecha hacia Cra. 61", "gira a la derecha")          // no existe grabada: no la cambia por la 60
        says("Gira a la derecha hacia Calle de los Novios", "gira a la derecha")
        assertFalse(s.plan("Gira a la derecha hacia Calle de los Novios")!!.exact)
        for (n in 1..105) assertEquals("por la " + RecordedScript.key("calle " + VoiceText.number(n.toLong())), s.plan("Gira a la derecha hacia Cl. $n")!!.clips.last())
    }

    @Test fun lasRespuestas_sinNombres_peroDicenLoMismo() {
        says("Encontré 5. El más cerca es Restaurante La Fogata, a 350 m. ¿A cuál vamos?", "encontré cinco", "el más cerca está a", "trescientos cincuenta metros", "a cuál vamos")
        says("Te faltan 18 minutos y 9,4 kilómetros. Llegas a las 10:42 p.\u00A0m.", "te faltan", "dieciocho minutos", "nueve kilómetros y medio", "llegas a las diez", "y cuarenta y dos", "de la noche")
        says("Te faltan 75 minutos y 48,0 kilómetros. Llegas a las 1:00 p. m.", "te faltan", "una hora", "quince minutos", "cuarenta y ocho kilómetros", "llegas a la una", "en punto", "de la tarde")
        says("Vamos a El Solar, en Avenida Bolívar", "listo vamos para allá"); says("Vamos para la casa", "vamos para la casa"); says("Listo, vamos: Mamá", "listo vamos para allá")
        says("Vamos a la Bomba Terpel más cercana, a 1,4 km. Si quieres otra, escógela en la lista", "vamos a la más cercana", "está a", "un kilómetro y medio", "si quieres otra escógela en la lista")
        says("Listo, guardé este lugar como gimnasio. Cuando quieras di: llévame a gimnasio", "listo quedó guardado", "cuando quieras me dices que te lleve")
        says("Encontré una ruta 7 minutos más rápida. Di: Oye Joy, cámbiala.", "encontré una ruta más rápida te ahorras", "siete minutos", "di oye joy cámbiala")
        says("¿Vamos a la casa? Son 12 minutos.", "vamos a la casa", "son", "doce minutos"); says("Ojo, el límite es 60", "ojo el límite es sesenta"); says("Ojo, trancón adelante en 650 metros", "ojo trancón adelante en seiscientos cincuenta metros")
        says(VoiceText.TEST, "hola yeison así sueno", "en trescientos metros", "gira a la derecha"); assertTrue(s.plan(VoiceText.TEST)!!.exact)
    }

    @Test fun losMensajesYLoLibre_noSeInventan() {
        for (t in listOf("Mensaje de Ana. Voy en 10 minutos", "Ana dice: compra leche", "La capital de Francia es París", "", "😀")) assertNull(t, s.plan(t))
    }

    @Test fun losSaludosCurvasLluviaYPueblos_estanCompletos() {
        for (m in Greeting.Moment.values()) for (d in 0..2) assertTrue(s.plan(Greeting.hello(m, "Yeison", d) + " ¿Qué hacemos hoy?")!!.exact)
        for (t in listOf("Curva muy cerrada a la derecha. Bájale.", "Vienen varias curvas cerradas. Bájale.", "En unos 15 minutos puede estar lloviendo en el camino. Ve con cuidado.", "Llevas 3 horas y media manejando sin descansar. ¿Paramos por un tinto?", "Recalculando ruta")) assertTrue(t, s.plan(t)!!.exact)
        val src = File("src/main/java/com/yeison/joylauncher/data/Towns.kt").readText()
        val told = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(src).map { it.groupValues[1] }.filter { it.length > 40 && it[0].isUpperCase() && '$' !in it && '%' !in it }.toList()
        assertTrue(told.size > 20); for (t in told) assertTrue("Falta: $t", s.plan(t)?.exact == true)
    }

    @Test fun laLista_cuadraConElArchivoDeSonido() {
        val size = File("src/main/assets/voz7.sonido").length(); var at = 0L
        for (r in rows) { assertEquals(5, r.size); assertEquals(at, r[2].toLong()); at += r[3].toLong(); assertTrue(r[4].toInt() in 4_000..1_500_000) }
        assertEquals(size, at)
    }
}
