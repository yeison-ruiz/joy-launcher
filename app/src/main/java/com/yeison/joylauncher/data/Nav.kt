package com.yeison.joylauncher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.gms.maps.model.LatLng
import com.yeison.joylauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Suggestion(val placeId: String, val title: String, val subtitle: String)
data class Place(val name: String, val address: String, val latLng: LatLng)
data class RouteInfo(
    val points: List<LatLng>,
    val seconds: Int,
    val meters: Int,
    val steps: List<Step> = emptyList(),
    val traffic: List<TrafficSpan> = emptyList(),
    /** Calculada aquí, sin internet: no sabe de trancones. */
    val offline: Boolean = false,
)

/**
 * Búsqueda de lugares (Places API New) y rutas con tráfico (Routes API).
 * La clave está restringida a esta app Android, por eso se mandan el paquete y la huella.
 */
object Nav {
    private const val PACKAGE = "com.yeison.joylauncher"
    private const val CERT_SHA1 = "10E5704988CD7C5DD82C0FFBA43F5EE43F95909E"

    private fun request(url: String, method: String, fieldMask: String?, body: JSONObject?): JSONObject? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = method
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.setRequestProperty("X-Goog-Api-Key", BuildConfig.MAPS_KEY)
            conn.setRequestProperty("X-Android-Package", PACKAGE)
            conn.setRequestProperty("X-Android-Cert", CERT_SHA1)
            conn.setRequestProperty("Accept-Language", "es")
            if (fieldMask != null) conn.setRequestProperty("X-Goog-FieldMask", fieldMask)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (conn.responseCode !in 200..299) {
                lastError = conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(300)
                null
            } else {
                JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            }
        } catch (e: Exception) {
            lastError = e.message
            null
        } finally {
            conn.disconnect()
        }
    }

    @Volatile var lastError: String? = null

    private val zoneRx = Regex("\\b(norte|sur|oriente|occidente|centro|este|oeste|barrio|sector|calle|carrera|avenida|av|cra|cl|diagonal|transversal|via|vereda|municipio|en|del|de la)\\b")

    /** ¿Dijiste una zona o referencia ("del centro", "en el norte", "calle 30")? */
    fun hasZone(q: String) = zoneRx.containsMatchIn(q.lowercase())

    /**
     * Búsqueda real en Google Maps alrededor de ti.
     * [byDistance] = true ordena por cercanía; false por lo que mejor coincide (respeta la zona que dijiste).
     */
    suspend fun search(query: String, near: LatLng, byDistance: Boolean, radiusM: Double = 8000.0, max: Int = 6): List<Place> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("textQuery", query)
            .put("languageCode", "es")
            .put("regionCode", "CO")
            .put("maxResultCount", max)
            .put("rankPreference", if (byDistance) "DISTANCE" else "RELEVANCE")
            .put("locationBias", JSONObject().put("circle", JSONObject()
                .put("center", JSONObject().put("latitude", near.latitude).put("longitude", near.longitude))
                .put("radius", radiusM.coerceAtMost(50000.0))))
        val j = request("https://places.googleapis.com/v1/places:searchText", "POST",
            "places.displayName,places.formattedAddress,places.location", body) ?: return@withContext emptyList()
        val arr = j.optJSONArray("places") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val p = arr.getJSONObject(i)
            val l = p.optJSONObject("location") ?: return@mapNotNull null
            Place(
                p.optJSONObject("displayName")?.optString("text").orEmpty(),
                p.optString("formattedAddress"),
                LatLng(l.getDouble("latitude"), l.getDouble("longitude"))
            )
        }
    }

    /** Lugares de un tipo cerca de ti ("gasolinera", "cancha sintética en el norte"). */
    suspend fun nearby(query: String, near: LatLng): List<Place> =
        if (hasZone(query)) search(query, near, byDistance = false, radiusM = 30000.0, max = 10)
        else search(query, near, byDistance = true, radiusM = 8000.0, max = 10)

    suspend fun autocomplete(query: String, near: LatLng?): List<Suggestion> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = JSONObject()
            .put("input", query)
            .put("languageCode", "es")
            .put("regionCode", "co")
        if (near != null) {
            body.put(
                "locationBias", JSONObject().put(
                    "circle", JSONObject()
                        .put("center", JSONObject().put("latitude", near.latitude).put("longitude", near.longitude))
                        .put("radius", 30000.0)
                )
            )
            body.put("origin", JSONObject().put("latitude", near.latitude).put("longitude", near.longitude))
        }
        val res = request("https://places.googleapis.com/v1/places:autocomplete", "POST", null, body)
            ?: return@withContext emptyList()
        val arr = res.optJSONArray("suggestions") ?: JSONArray()
        (0 until arr.length()).mapNotNull { i ->
            val p = arr.getJSONObject(i).optJSONObject("placePrediction") ?: return@mapNotNull null
            val fmt = p.optJSONObject("structuredFormat")
            Suggestion(
                placeId = p.getString("placeId"),
                title = fmt?.optJSONObject("mainText")?.optString("text")
                    ?: p.optJSONObject("text")?.optString("text") ?: "",
                subtitle = fmt?.optJSONObject("secondaryText")?.optString("text") ?: "",
            )
        }
    }

    suspend fun place(placeId: String): Place? = withContext(Dispatchers.IO) {
        val res = request(
            "https://places.googleapis.com/v1/places/" + URLEncoder.encode(placeId, "UTF-8") + "?languageCode=es",
            "GET", "displayName,formattedAddress,location", null
        ) ?: return@withContext null
        val loc = res.optJSONObject("location") ?: return@withContext null
        Place(
            name = res.optJSONObject("displayName")?.optString("text") ?: "",
            address = res.optString("formattedAddress"),
            latLng = LatLng(loc.getDouble("latitude"), loc.getDouble("longitude")),
        )
    }

    suspend fun route(from: LatLng, to: LatLng): RouteInfo? = routes(from, to, false).firstOrNull()

    /** Ruta principal (la primera) y, si [alternatives], otras opciones para comparar con el tráfico. */
    suspend fun routes(from: LatLng, to: LatLng, alternatives: Boolean = true, heading: Float? = null): List<RouteInfo> = withContext(Dispatchers.IO) {
        fun wp(p: LatLng, dir: Float? = null) = JSONObject().put(
            "location", JSONObject().put(
                "latLng", JSONObject().put("latitude", p.latitude).put("longitude", p.longitude)
            ).apply { if (dir != null) put("heading", ((dir.toInt() % 360) + 360) % 360) }
        )
        val body = JSONObject()
            .put("origin", wp(from, heading))   // andando: la ruta sale para donde vas, no te devuelve
            .put("destination", wp(to))
            .put("travelMode", "DRIVE")
            .put("routingPreference", "TRAFFIC_AWARE")
            .put("languageCode", "es")
            .put("units", "METRIC")
            // Con todos sus puntos. Por defecto llega resumida: picos en las curvas y cuadras cortadas
            .put("polylineQuality", "HIGH_QUALITY")
            .put("extraComputations", JSONArray().put("TRAFFIC_ON_POLYLINE"))
            .put("computeAlternativeRoutes", alternatives)
        val res = request(
            "https://routes.googleapis.com/directions/v2:computeRoutes", "POST",
            "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline," +
                "routes.legs.steps.navigationInstruction,routes.legs.steps.startLocation," +
                "routes.travelAdvisory.speedReadingIntervals", body
        ) ?: return@withContext emptyList()
        val all = res.optJSONArray("routes") ?: return@withContext emptyList()
        (0 until all.length()).mapNotNull { idx -> runCatching { parseRoute(all.getJSONObject(idx)) }.getOrNull() }
    }

    private fun parseRoute(r: JSONObject): RouteInfo {

        val steps = ArrayList<Step>()
        val legs = r.optJSONArray("legs") ?: JSONArray()
        for (l in 0 until legs.length()) {
            val arr = legs.getJSONObject(l).optJSONArray("steps") ?: continue
            for (i in 0 until arr.length()) {
                val st = arr.getJSONObject(i)
                val ni = st.optJSONObject("navigationInstruction") ?: continue
                val ll = st.optJSONObject("startLocation")?.optJSONObject("latLng") ?: continue
                steps.add(
                    Step(
                        instruction = ni.optString("instructions"),
                        maneuver = ni.optString("maneuver", "STRAIGHT"),
                        start = LatLng(ll.getDouble("latitude"), ll.getDouble("longitude")),
                    )
                )
            }
        }
        val traffic = ArrayList<TrafficSpan>()
        val spans = r.optJSONObject("travelAdvisory")?.optJSONArray("speedReadingIntervals") ?: JSONArray()
        for (i in 0 until spans.length()) {
            val sp = spans.getJSONObject(i)
            traffic.add(TrafficSpan(sp.optInt("startPolylinePointIndex", 0), sp.optInt("endPolylinePointIndex", 0), sp.optString("speed", "NORMAL")))
        }
        val shape = RouteShape.polish(decode(r.getJSONObject("polyline").getString("encodedPolyline")))
        fun moved(i: Int) = if (shape.index.isEmpty()) 0 else shape.index[i.coerceIn(0, shape.index.size - 1)]
        return RouteInfo(
            points = shape.points,
            seconds = r.optString("duration", "0s").removeSuffix("s").toDoubleOrNull()?.toInt() ?: 0,
            meters = r.optInt("distanceMeters"),
            // El primer paso es "sal hacia..." y ya estás ahí: lo dejamos igual para el primer aviso
            steps = steps,
            traffic = traffic.map { it.copy(startIdx = moved(it.startIdx), endIdx = moved(it.endIdx)) },
        )
    }

    /** Abre Waze navegando al destino (para la voz giro a giro). */
    fun openInWaze(context: Context, to: LatLng) {
        val uri = Uri.parse("https://waze.com/ul?ll=${to.latitude},${to.longitude}&navigate=yes")
        val i = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(Intent(i).setPackage(Apps.WAZE))
        } catch (_: Exception) {
            runCatching { context.startActivity(i) }
        }
    }

    private fun decode(encoded: String): List<LatLng> {
        val out = ArrayList<LatLng>()
        var index = 0
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            var result = 0
            var shift = 0
            var b: Int
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            result = 0
            shift = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            out.add(LatLng(lat / 1e5, lng / 1e5))
        }
        return out
    }
}
