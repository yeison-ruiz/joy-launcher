package com.yeison.joylauncher.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Ruta y búsqueda con internet si hay; si no, con lo que la app lleva guardado. */
object OfflineTrip {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Con el internet a medias no se queda esperando: a los 9 s saca la ruta guardada. */
    private const val PATIENCE = 9_000L

    fun online(c: Context): Boolean = runCatching {
        val m = c.getSystemService(ConnectivityManager::class.java); val n = m.activeNetwork ?: return false
        m.getNetworkCapabilities(n)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    private suspend fun <T> ask(c: Context, what: suspend () -> List<T>): List<T> {
        if (!online(c)) return emptyList()
        val j = scope.async { runCatching { what() }.getOrDefault(emptyList()) }
        return withTimeoutOrNull(PATIENCE) { j.await() }.orEmpty()
    }

    /** [saved] = false cuando solo se está actualizando el tráfico de una ruta que ya va andando. */
    suspend fun routes(c: Context, from: LatLng, to: LatLng, alternatives: Boolean = true, heading: Float? = null, saved: Boolean = true): List<RouteInfo> =
        ask(c) { Nav.routes(from, to, alternatives, heading) }.ifEmpty { if (!saved) emptyList() else listOfNotNull(route(c, from, to, heading)) }

    private suspend fun route(c: Context, from: LatLng, to: LatLng, heading: Float?): RouteInfo? = withContext(Dispatchers.Default) {
        if (!OfflineMaps.inPlaces(from.latitude, from.longitude) || !OfflineMaps.inPlaces(to.latitude, to.longitude)) return@withContext null
        runCatching { OfflineRoads.get(c)?.route(from, to, heading)?.let { it.copy(points = RouteShape.polish(it.points).points) } }.getOrNull()
    }

    suspend fun search(c: Context, q: String, near: LatLng, radiusM: Double): List<Place> = ask(c) { Nav.search(q, near, byDistance = false, radiusM = radiusM) }.ifEmpty { if (failed(c)) saved(c)?.let { s -> withContext(Dispatchers.Default) { corner(c, q, near) ?: s.search(q, near) } }.orEmpty() else emptyList() }
    suspend fun nearby(c: Context, q: String, near: LatLng): List<Place> = ask(c) { Nav.nearby(q, near) }.ifEmpty { if (failed(c)) saved(c)?.let { s -> withContext(Dispatchers.Default) { s.nearby(q, near) } }.orEmpty() else emptyList() }
    suspend fun suggest(c: Context, q: String, near: LatLng?): List<Suggestion> = ask(c) { Nav.autocomplete(q, near) }.ifEmpty {
        if (!failed(c)) return emptyList()
        val at = near ?: LatLng(4.535, -75.676)
        withContext(Dispatchers.Default) { (corner(c, q, at) ?: saved(c)?.search(q, at).orEmpty()).map { Suggestion("joy:${it.latLng.latitude},${it.latLng.longitude}", it.name, it.address) } }
    }
    suspend fun open(s: Suggestion): Place? = if (!s.placeId.startsWith("joy:")) Nav.place(s.placeId) else s.placeId.drop(4).split(',').let { Place(s.title, s.subtitle, LatLng(it[0].toDouble(), it[1].toDouble())) }

    /** ¿Falló el internet? Si Google contestó que no hay nada, no se inventa otra cosa. */
    private fun failed(c: Context) = !online(c) || Nav.lastError != null
    private fun corner(c: Context, q: String, near: LatLng): List<Place>? = OfflinePlaces.corner(q)?.let { (a, b) -> OfflineRoads.get(c)?.corner(a, b, near)?.let { listOf(Place("$a con $b", "", it)) } }

    private var places: java.lang.ref.SoftReference<OfflinePlaces>? = null
    private suspend fun saved(c: Context): OfflinePlaces? = withContext(Dispatchers.IO) { places?.get() ?: runCatching { c.assets.open("sitios.txt").bufferedReader().useLines { OfflinePlaces(it) } }.getOrNull()?.also { places = java.lang.ref.SoftReference(it) } }
}

/** 17.000 sitios con nombre de Quindío, Risaralda y alrededores (OpenStreetMap). */
class OfflinePlaces(lines: Sequence<String>) {
    private class Spot(val name: String, val plain: String, val kind: String, val lat: Double, val lng: Double, val town: String)
    private val short = HashMap<String, String>()      // pueblos y tipos se repiten miles de veces: se limpian una
    private fun clean(s: String) = short.getOrPut(s) { OfflineRoads.plain(s) }
    private val all = ArrayList<Spot>(17_500).also { l -> for (x in lines) { val p = x.split('|'); if (p.size >= 5) { clean(p[1]); clean(p[4]); l += Spot(p[0], OfflineRoads.plain(p[0]), p[1], p[2].toDouble(), p[3].toDouble(), p[4]) } } }
    private fun place(s: Spot) = Place(s.name, listOf(s.kind.replaceFirstChar { it.uppercase() }, s.town).filter { it.isNotBlank() }.joinToString(" · "), LatLng(s.lat, s.lng))
    private fun far(s: Spot, n: LatLng) = CameraWatch.meters(n.latitude, n.longitude, s.lat, s.lng)

    fun search(query: String, near: LatLng, max: Int = 8): List<Place> {
        val q = OfflineRoads.plain(query); val w = q.split(' ').filter { it.isNotEmpty() && it !in SKIP }; if (w.isEmpty()) return emptyList()
        val hits = ArrayList<Pair<Spot, Double>>()
        for (s in all) {
            val padded = " " + s.plain; val town = " " + short.getValue(s.town) + " "; val kind = short.getValue(s.kind); var named = 0; var ok = true; var typed = false
            // Cada palabra que dijiste tiene que estar en el nombre, o ser el pueblo o el tipo de sitio: "terminal de Pereira"
            for (x in w) {
                val inName = if (x.length >= 3) padded.contains(" $x") else (padded + " ").contains(" $x ")
                if (inName) named++
                if (kind == x) typed = true
                if (!inName && kind != x && !town.contains(" $x ")) { ok = false; break }
            }
            if (!ok || (named == 0 && !typed)) continue
            val rank = (if (s.plain == q) 0 else if (s.plain.startsWith(q)) 1 else if (named == 0) 4 else if (s.plain.startsWith(w[0])) 2 else 3) + (if (kind == w[0] && s.plain.startsWith(w[0])) -1 else 0) + (if (s.kind == "ciudad" || s.kind == "pueblo") -1 else 0)
            hits += s to rank * 15_000 + far(s, near)
        }
        return hits.sortedBy { it.second }.distinctBy { it.first.plain + it.first.town }.take(max).map { place(it.first) }
    }

    fun nearby(what: String, near: LatLng, max: Int = 10): List<Place> {
        val q = OfflineRoads.plain(what); val k = KINDS.entries.firstOrNull { (rx, _) -> Regex("\\b(?:$rx)").containsMatchIn(q) }?.value ?: return search(what, near, max)
        return all.filter { it.kind == k }.map { it to far(it, near) }.filter { it.second < 40_000 }.sortedBy { it.second }.take(max).map { place(it.first) }
    }

    companion object {
        private val SKIP = setOf("el", "la", "los", "las", "de", "del", "a", "al", "en", "un", "una", "para")
        private val KINDS = linkedMapOf("gasolin|bomba|tanque|estacion(es)? de servicio|combustible" to "bomba", "panader" to "panadería", "comida rapida|hamburgues|perro" to "comida rápida", "restaurante|comer|comida|almorzar|almuerzo" to "restaurante",
            "farmacia|drogueria" to "farmacia", "hospital|urgencias" to "hospital", "clinica" to "clínica", "cajero" to "cajero", "banco" to "banco", "hotel|hostal|dormir" to "hotel", "supermercado|mercar" to "supermercado", "tienda" to "tienda",
            "parqueadero|parquear" to "parqueadero", "taller|mecanic" to "taller", "llanter|montallantas" to "llantería", "lavadero|lavar" to "lavadero", "centros? comercial|mall" to "centro comercial", "policia|cai" to "policía", "iglesia" to "iglesia",
            "cafe|tinto" to "café", "cancha" to "cancha", "gimnasio|gym" to "gimnasio", "veterinari" to "veterinaria", "mirador" to "mirador", "museo" to "museo", "parque" to "parque", "ferreter" to "ferretería", "terminal" to "terminal", "cine" to "cine")
        private val CORNER = Regex("^(calle|cl|carrera|cra|kra|cr|diagonal|transversal|avenida|av) ?(.+?) (?:con|y|esquina) (calle|cl|carrera|cra|kra|cr|diagonal|transversal|avenida|av) ?(.+)$")
        private val LONG = mapOf("cl" to "calle", "cra" to "carrera", "kra" to "carrera", "cr" to "carrera", "av" to "avenida")
        fun corner(q: String): Pair<String, String>? {
            val (a, n, b, m) = CORNER.find(OfflineRoads.plain(q))?.destructured ?: return null
            fun full(k: String, v: String) = (LONG[k] ?: k).replaceFirstChar { it.uppercase() } + " " + v.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            return full(a, n) to full(b, m)
        }
    }
}
