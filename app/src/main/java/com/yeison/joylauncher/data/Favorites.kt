package com.yeison.joylauncher.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng

/** Casa y Trabajo: se guardan en la pantalla y se usan con "llévame a casa". */
object Favorites {
    enum class Kind(val label: String) { HOME("Casa"), WORK("Trabajo") }

    fun get(c: Context, k: Kind): Place? {
        val raw = (if (k == Kind.HOME) Prefs(c).favHome else Prefs(c).favWork) ?: return null
        val parts = raw.split("|", limit = 2)
        val ll = parts[0].split(",")
        val lat = ll.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lng = ll.getOrNull(1)?.toDoubleOrNull() ?: return null
        return Place(k.label, parts.getOrNull(1).orEmpty(), LatLng(lat, lng))
    }

    fun save(c: Context, k: Kind, latLng: LatLng, address: String) {
        val v = "${latLng.latitude},${latLng.longitude}|" + address.replace("|", " ")
        if (k == Kind.HOME) Prefs(c).favHome = v else Prefs(c).favWork = v
    }

    fun clear(c: Context, k: Kind) { if (k == Kind.HOME) Prefs(c).favHome = null else Prefs(c).favWork = null }

    // ---- Favoritos con nombre propio: "casa de mis papás", "donde mi suegra"… ----
    data class Custom(val name: String, val latLng: LatLng, val address: String)

    fun customs(c: Context): List<Custom> {
        val raw = c.getSharedPreferences("joy", Context.MODE_PRIVATE).getString("fav_custom", null) ?: return emptyList()
        return runCatching {
            val a = org.json.JSONArray(raw)
            (0 until a.length()).map { i -> val o = a.getJSONObject(i)
                Custom(o.getString("n"), LatLng(o.getDouble("la"), o.getDouble("lo")), o.optString("a")) }
        }.getOrDefault(emptyList())
    }

    private fun write(c: Context, list: List<Custom>) {
        val a = org.json.JSONArray()
        list.forEach { a.put(org.json.JSONObject().put("n", it.name).put("la", it.latLng.latitude).put("lo", it.latLng.longitude).put("a", it.address)) }
        c.getSharedPreferences("joy", Context.MODE_PRIVATE).edit().putString("fav_custom", a.toString()).commit()
    }

    /** Guarda (o reemplaza si ya existía uno con el mismo nombre). */
    fun saveCustom(c: Context, name: String, latLng: LatLng, address: String) {
        val clean = name.trim().replaceFirstChar { it.uppercase() }
        val k = key(clean)
        write(c, customs(c).filter { key(it.name) != k } + Custom(clean, latLng, address))
    }

    fun deleteCustom(c: Context, name: String) { write(c, customs(c).filter { it.name != name }) }

    /** "llévame a la casa de mis papás" → el favorito "Donde mis padres", etc. */
    fun findCustom(c: Context, text: String): Custom? {
        val k = key(text)
        if (k.isEmpty()) return null
        val list = customs(c)
        list.firstOrNull { key(it.name) == k }?.let { return it }
        // Palabras importantes iguales (suegra = suegros, papás = padres)
        val words = k.split(" ").toSet()
        // Todas las palabras importantes del favorito deben estar en lo que dijiste
        // (así "parque del café" no se confunde con un favorito llamado "parque de mi barrio")
        return list.filter { f -> key(f.name).split(" ").all { it in words } }.maxByOrNull { key(it.name).length }
    }

    private val filler = setOf("la", "el", "los", "las", "mi", "mis", "de", "del", "donde", "a", "al", "casa", "cas", "en", "por", "favor", "lugar", "sitio", "nuestro", "nuestra", "mio", "mia")
    private val same = mapOf("padr" to "pap", "papi" to "pap", "mami" to "mam", "madr" to "mam", "jef" to "trabaj")
    private fun stem(w: String): String {
        var s = w
        for (suf in listOf("itos", "itas", "ito", "ita", "es", "os", "as", "s", "o", "a")) if (s.length > 4 && s.endsWith(suf)) { s = s.dropLast(suf.length); break }
        return same[s] ?: s
    }
    fun key(text: String): String = Actions.norm(text).replace(Regex("[^a-z0-9 ]"), " ")
        .split(" ").filter { it.isNotBlank() && it !in filler }.map { stem(it) }.filter { it.isNotBlank() && it !in filler }.joinToString(" ")

    /** "casa", "mi casa", "la oficina", "home", "work"… → cuál favorito es. */
    fun kindOf(text: String): Kind? {
        val t = Actions.norm(text).removePrefix("mi ").removePrefix("la ").removePrefix("el ").removePrefix("my ").trim()
        return when (t) {
            "casa", "la casa", "hogar", "home", "house", "casita" -> Kind.HOME
            "trabajo", "oficina", "chamba", "work", "office", "job", "la oficina", "el trabajo" -> Kind.WORK
            else -> null
        }
    }
}
