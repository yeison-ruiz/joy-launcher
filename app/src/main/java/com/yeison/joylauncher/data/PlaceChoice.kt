package com.yeison.joylauncher.data

/**
 * De lo que encontró Google, a cuál te lleva. La regla de oro: nunca arrancar solo para otra ciudad
 * si no la nombraste (pasó: "Cocora" se oyó "Cocore" y puso ruta a un café a 267 km).
 */
object PlaceChoice {
    /** Más lejos que esto, en línea recta, se pregunta antes. Quindío y Risaralda enteros quedan adentro. */
    const val FAR = 80_000.0

    sealed class Pick {
        data class Go(val place: Place) : Pick()
        /** Cadena con varias sedes: va a la primera (la más cercana) y muestra las demás. */
        data class Nearest(val list: List<Place>) : Pick()
        /** Queda lejísimos y no nombraste esa ciudad: preguntar. */
        data class Ask(val list: List<Place>, val meters: Double) : Pick()
        object None : Pick()
    }

    /** @param found resultados en el orden de Google, con su distancia en metros (null si aún no hay GPS). */
    fun decide(query: String, found: List<Pair<Place, Double?>>): Pick {
        val (first, meters) = found.firstOrNull() ?: return Pick.None
        fun near(d: Double?) = d == null || d <= FAR
        if (!near(meters) && namesCity(query, first)) return Pick.Go(first)
        val same = sameNear(query, found)
        if (same.size >= 2 && !Nav.hasZone(query)) return Pick.Nearest(same)
        if (near(meters)) return Pick.Go(first)
        same.firstOrNull()?.let { return Pick.Go(it) }
        return Pick.Ask(found.map { it.first }, meters!!)
    }

    /** Los que sí se llaman como dijiste y están por aquí, el más cercano primero. */
    fun sameNear(query: String, found: List<Pair<Place, Double?>>): List<Place> {
        val q = Actions.norm(query)
        return found.filter { (p, d) -> val n = Actions.norm(p.name); n.length >= 3 && (d == null || d <= FAR) && (n.contains(q) || q.contains(n)) }
            .sortedBy { it.second ?: Double.MAX_VALUE }.map { it.first }
    }

    /** ¿Dijiste la ciudad? "Cali", "aeropuerto de Bogotá", "Medellín". */
    private fun namesCity(query: String, p: Place): Boolean {
        val q = " ${Actions.norm(query)} "
        return p.address.split(",").map { Actions.norm(it).replace(Regex("\\b\\d+\\b"), "").trim() }
            .any { it.length >= 4 && it != "colombia" && q.contains(" $it ") }
    }

    // ---- Nombres de por aquí ----
    private val local: Map<String, String> = buildMap {
        for (n in listOf("Salento", "Filandia", "Quimbaya", "Montenegro", "Circasia", "Calarcá", "La Tebaida", "Pijao", "Buenavista", "Córdoba", "Génova")) put(n, "$n, Quindío")
        for (n in listOf("Pereira", "Dosquebradas", "Santa Rosa de Cabal", "Marsella", "Santuario", "Apía", "Belén de Umbría", "Quinchía", "La Virginia", "Balboa", "La Celia", "Guática", "Mistrató", "Pueblo Rico")) put(n, "$n, Risaralda")
        for (n in listOf("Cocora", "Valle de Cocora", "Valle del Cocora")) put(n, "Valle de Cocora, Salento, Quindío")
        put("Santa Rosa", "Santa Rosa de Cabal, Risaralda"); put("Tebaida", "La Tebaida, Quindío"); put("Panaca", "Panaca, Quimbaya, Quindío")
    }.mapKeys { sound(it.key) }

    /** Como suena: "Kokora", "Cócora" y "cocora" son lo mismo. */
    private fun sound(s: String) = Actions.norm(s).replace("qu", "c").replace('k', 'c').replace('z', 's').replace('v', 'b').replace("ll", "y").replace("h", "")
    private fun clean(q: String) = sound(q.split(",").first()).removePrefix("el ").removePrefix("pueblo de ").removePrefix("municipio de ").trim()

    /** Dijiste, completo, un pueblo o sitio de la región: se busca con apellido para que no salga el de otro lado. */
    fun local(query: String): String? = local[clean(query)] ?: local["la " + clean(query)]

    /** Se parece mucho a uno de la región pero se oyó mal ("Cocore"). Solo se usa si por aquí no hay nada que se llame así. */
    fun misheard(query: String): String? {
        val q = clean(query)
        if (q.length < 6) return null
        return local.entries.filter { it.key.length >= 6 && it.key[0] == q[0] && Actions.lev(it.key, q) <= (if (q.length >= 10) 2 else 1) }
            .minByOrNull { Actions.lev(it.key, q) }?.value
    }
}
