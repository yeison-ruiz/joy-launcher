package com.yeison.joylauncher.data

import android.content.Context
import com.mapbox.common.NetworkRestriction
import com.mapbox.common.TileRegionLoadOptions
import com.mapbox.common.TileStore
import com.mapbox.geojson.MultiPolygon
import com.mapbox.geojson.Point
import com.mapbox.geojson.Polygon
import com.mapbox.maps.GlyphsRasterizationMode
import com.mapbox.maps.OfflineManager
import com.mapbox.maps.Style
import com.mapbox.maps.StylePackLoadOptions
import com.mapbox.maps.TilesetDescriptorOptions
import com.mapbox.maps.mapsOptions
import com.mapbox.common.MapboxOptions
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.cos

/** Descarga el mapa de tu zona o de tu ruta para verlo sin señal (Mapbox). */
object OfflineMaps {
    data class State(val busy: Boolean = false, val percent: Int = 0, val text: String = "")

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var cancel: com.mapbox.common.Cancelable? = null

    private val tileStore: TileStore? get() = runCatching { MapboxOptions.mapsOptions.tileStore }.getOrNull()

    /** Cuadro de [km] alrededor de un punto. */
    private fun box(lat: Double, lng: Double, km: Double): Polygon {
        val dLat = km / 110.54
        val dLng = km / (111.32 * cos(Math.toRadians(lat)))
        val ring = listOf(
            Point.fromLngLat(lng - dLng, lat - dLat), Point.fromLngLat(lng + dLng, lat - dLat),
            Point.fromLngLat(lng + dLng, lat + dLat), Point.fromLngLat(lng - dLng, lat + dLat),
            Point.fromLngLat(lng - dLng, lat - dLat)
        )
        return Polygon.fromLngLats(listOf(ring))
    }

    /** Tu ciudad: 12 km a la redonda. */
    fun downloadArea(c: Context, center: LatLng) =
        download(c, "zona", MultiPolygon.fromPolygons(listOf(box(center.latitude, center.longitude, 12.0))), 15, "tu zona")

    /** Tu ruta: una franja de ~1,5 km a lado y lado de todo el camino. */
    fun downloadRoute(c: Context, points: List<LatLng>) {
        if (points.size < 2) return
        val polys = ArrayList<Polygon>()
        var lastLat = 999.0; var lastLng = 999.0
        val step = FloatArray(1)
        for (p in points) {
            android.location.Location.distanceBetween(lastLat, lastLng, p.latitude, p.longitude, step)
            if (lastLat == 999.0 || step[0] > 1500f) {
                polys += box(p.latitude, p.longitude, 1.5)
                lastLat = p.latitude; lastLng = p.longitude
            }
        }
        polys += box(points.last().latitude, points.last().longitude, 3.0)
        download(c, "ruta", MultiPolygon.fromPolygons(polys), 16, "tu ruta")
    }

    private fun download(c: Context, id: String, geometry: MultiPolygon, maxZoom: Int, what: String) {
        val store = tileStore ?: run { _state.value = State(text = "Mapa sin internet: no disponible"); return }
        if (_state.value.busy) return
        _state.value = State(busy = true, text = "Descargando $what…")
        val om = OfflineManager()
        om.loadStylePack(
            Style.STANDARD,
            StylePackLoadOptions.Builder().glyphsRasterizationMode(GlyphsRasterizationMode.IDEOGRAPHS_RASTERIZED_LOCALLY).acceptExpired(true).build(),
            { }, { }
        )
        val descriptor = om.createTilesetDescriptor(
            TilesetDescriptorOptions.Builder()
                .styleURI(Style.STANDARD)
                .pixelRatio(c.resources.displayMetrics.density)
                .minZoom(0)
                .maxZoom(maxZoom.toByte())
                .build()
        )
        cancel = store.loadTileRegion(
            id,
            TileRegionLoadOptions.Builder()
                .geometry(geometry)
                .descriptors(listOf(descriptor))
                .acceptExpired(true)
                .networkRestriction(NetworkRestriction.NONE)
                .build(),
            { p ->
                val pct = if (p.requiredResourceCount > 0) (p.completedResourceCount * 100 / p.requiredResourceCount).toInt() else 0
                val mb = p.completedResourceSize / (1024 * 1024)
                _state.value = State(busy = true, percent = pct, text = "Descargando $what: $pct% ($mb MB)")
            }
        ) { result ->
            cancel = null
            _state.value = if (result.isValue) {
                val mb = (result.value?.completedResourceSize ?: 0L) / (1024 * 1024)
                State(text = "Listo: $what guardada sin internet ($mb MB)")
            } else State(text = "No se pudo descargar: revisa la conexión e intenta otra vez")
        }
    }

    fun stop() { cancel?.cancel(); cancel = null; _state.value = State(text = "Descarga detenida") }

    fun clearAll() {
        val store = tileStore ?: return
        store.removeTileRegion("zona"); store.removeTileRegion("ruta")
        _state.value = State(text = "Mapas descargados borrados")
    }
}
