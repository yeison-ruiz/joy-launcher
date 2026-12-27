package com.yeison.joylauncher.data

import android.content.Context

/** Un pueblo del camino, con datos revisados (fuentes en herramientas/pueblos/FUENTES.md). */
data class Town(val name: String, val lat: Double, val lng: Double, val radius: Double, val stories: List<String>)

/** Joy te cuenta el camino: Quindío y Risaralda. Todo viene guardado, no necesita internet. */
object Towns {
    val all = listOf(
        // ---- Quindío ----
        Town("Salento", 4.6375, -75.5703, 2200.0, listOf(
            "Vas llegando a Salento, el padre del Quindío: fue el primer municipio del departamento, fundado en 1842.",
            "Salento es la puerta del valle de Cocora, la tierra de la palma de cera, nuestro árbol nacional. Hay palmas de hasta 60 metros.")),
        Town("Filandia", 4.6747, -75.6583, 2000.0, listOf(
            "Vas llegando a Filandia, la colina iluminada. Su mirador de madera tiene 27 metros de alto y se ve medio Eje Cafetero.",
            "Filandia es famosa por sus canastos de bejuco, un oficio que viene desde los indígenas, antes de la conquista.")),
        Town("Quimbaya", 4.6231, -75.7628, 2000.0, listOf(
            "Vas llegando a Quimbaya, la tierra de las velas y los faroles. Cada 7 y 8 de diciembre, desde 1982, se llenan sus calles de luces.",
            "Cerca de Quimbaya está Panaca, y por el río La Vieja se baja en balsas de guadua.")),
        Town("Montenegro", 4.5664, -75.7511, 2000.0, listOf(
            "Vas llegando a Montenegro, la casa del Parque del Café.")),
        Town("Circasia", 4.6189, -75.6358, 1800.0, listOf(
            "Vas llegando a Circasia, el municipio libre. Su Cementerio Libre lo hizo Braulio Botero para enterrar a quienes la iglesia no recibía.")),
        Town("Calarcá", 4.5295, -75.6409, 1800.0, listOf(
            "Vas llegando a Calarcá, la villa del cacique, fundada en 1886. Lleva el nombre de un cacique que enfrentó a los españoles.",
            "En Calarcá está el Jardín Botánico del Quindío, con su mariposario y su colección de palmas.")),
        Town("La Tebaida", 4.4527, -75.7875, 2000.0, listOf(
            "Vas llegando a La Tebaida, el edén tropical del Quindío. Aquí queda el aeropuerto, que se llama El Edén.")),
        Town("Pijao", 4.3335, -75.7046, 2000.0, listOf(
            "Vas llegando a Pijao, el pueblo sin prisa: fue el primero de América Latina en entrar a la red mundial de ciudades sin afán. Así que relájate.")),
        Town("Buenavista", 4.3597, -75.7389, 1800.0, listOf(
            "Vas llegando a Buenavista, el mirador natural del Quindío. Buen café, buena vista y hasta parapente.")),
        Town("Córdoba", 4.3916, -75.6872, 1800.0, listOf(
            "Vas llegando a Córdoba, un pueblo pequeño y tranquilo, metido en la montaña y rodeado de verde.")),
        Town("Génova", 4.2080, -75.7888, 2200.0, listOf(
            "Vas llegando a Génova, el bello rincón quindiano. La fundó Segundo Henao, el mismo que había fundado Calarcá.")),
        // ---- Risaralda ----
        Town("Pereira", 4.8143, -75.6946, 3500.0, listOf(
            "Vas llegando a Pereira, la querendona, trasnochadora y morena.",
            "En la plaza de Pereira está el Bolívar Desnudo, de Rodrigo Arenas Betancourt. Lo pusieron en 1963, cuando la ciudad cumplió cien años, y armó tremendo escándalo.")),
        Town("Santa Rosa de Cabal", 4.8681, -75.6214, 2200.0, listOf(
            "Vas llegando a Santa Rosa de Cabal, la tierra del chorizo santarrosano. En 2011 hicieron uno de 1.917 metros y se ganaron el récord Guinness.",
            "Santa Rosa es la ciudad de las araucarias, fundada en 1844. Y sus termales, al pie de la cascada, son de los más visitados del país.")),
        Town("Marsella", 4.9372, -75.7378, 2000.0, listOf(
            "Vas llegando a Marsella, el municipio verde de Colombia. No te pierdas el jardín botánico ni la Casa de la Cultura.",
            "El cementerio de Marsella está hecho en terrazas sobre la loma, y es patrimonio por su arquitectura.")),
        Town("Santuario", 5.0725, -75.9623, 2000.0, listOf(
            "Vas llegando a Santuario, la perla del Tatamá. Es la entrada al parque Tatamá, y su Calle Real es una belleza.")),
        Town("Apía", 5.1066, -75.9424, 2000.0, listOf(
            "Vas llegando a Apía, el corazón del viento. Aquí se vuela en parapente y se ven muchas aves.")),
        Town("Belén de Umbría", 5.2009, -75.8687, 2000.0, listOf(
            "Vas llegando a Belén de Umbría, tierra de café. Antes se llamaba Arenales.")),
        Town("Quinchía", 5.3396, -75.7302, 2000.0, listOf(
            "Vas llegando a Quinchía, tierra de cerros. El más famoso es el Batero, con senderos y cascadas.")),
    )

    fun near(lat: Double, lng: Double, extra: Double = 0.0): Town? =
        all.map { it to Departure.dist(lat, lng, it.lat, it.lng) }.filter { it.second < it.first.radius + extra }.minByOrNull { it.second }?.first
}

/**
 * Cuándo contar. Una vez por pueblo, al ir llegando, y no se repite en 20 días: si pasas todas las semanas no cansa.
 * De los pueblos donde vives o tienes a los tuyos no cuenta nada, que ya los conoces.
 */
class TownTeller(private val told: MutableMap<String, Pair<Int, Long>> = HashMap()) {
    private var watching: Town? = null
    private var firstDist = 0.0

    /** @param free Joy puede hablar: sin giros, curvas ni otra voz encima  @param known tus lugares guardados. */
    fun update(now: Long, lat: Double, lng: Double, kmh: Int, free: Boolean, known: List<Departure.Spot>): String? {
        val t = Towns.near(lat, lng) ?: run { watching = null; return null }
        val d = Departure.dist(lat, lng, t.lat, t.lng)
        if (watching != t) { watching = t; firstDist = d; return null }
        if (kmh !in 15..90 || !free) return null
        // Tiene que ir acercándose: ni prender el carro ahí ni ir de salida cuenta como llegar
        if (firstDist < t.radius * 0.7 || firstDist - d < 80) return null
        if (known.any { Departure.dist(it.lat, it.lng, t.lat, t.lng) < t.radius }) return null
        val (n, at) = told[t.name] ?: (0 to 0L)
        if (n > 0 && now - at < REPEAT) return null
        told[t.name] = (n + 1) to now
        return t.stories[n % t.stories.size]
    }

    fun save(c: Context) = c.getSharedPreferences("joy_towns", Context.MODE_PRIVATE).edit()
        .putString("t", told.entries.joinToString(";") { "${it.key}|${it.value.first}|${it.value.second}" }).apply()

    companion object {
        const val REPEAT = 20L * 24 * 3_600_000
        fun load(c: Context): TownTeller {
            val m = HashMap<String, Pair<Int, Long>>()
            c.getSharedPreferences("joy_towns", Context.MODE_PRIVATE).getString("t", "").orEmpty().split(";").forEach {
                val p = it.split("|"); if (p.size == 3) m[p[0]] = (p[1].toIntOrNull() ?: 0) to (p[2].toLongOrNull() ?: 0L)
            }
            return TownTeller(m)
        }
    }
}
