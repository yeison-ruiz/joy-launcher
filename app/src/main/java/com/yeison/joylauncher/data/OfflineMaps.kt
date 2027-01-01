package com.yeison.joylauncher.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.maplibre.android.offline.OfflineGeometryRegionDefinition
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.geojson.MultiPolygon
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** Guarda el mapa de tu zona o de tu ruta para verlo sin señal. */
object OfflineMaps {
    data class State(val busy: Boolean = false, val percent: Int = 0, val text: String = "")
    /** Un pedazo cuadrado de mapa. */
    data class Box(val south: Double, val west: Double, val north: Double, val east: Double)

    /** Las reglas de OpenFreeMap piden no bajar más que esto de una vez. */
    const val MAX_TILES = 3000
    private const val STYLE = "https://joy.local/calles.json"

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var active: OfflineRegion? = null

    fun box(lat: Double, lng: Double, km: Double): Box {
        val dLat = km / 110.54; val dLng = km / (111.32 * cos(Math.toRadians(lat)))
        return Box(lat - dLat, lng - dLng, lat + dLat, lng + dLng)
    }

    /** Una franja de ~1,5 km a lado y lado de todo el camino. */
    fun corridor(points: List<LatLng>): List<Box> {
        val out = ArrayList<Box>(); var last: LatLng? = null
        for (p in points) if (last == null || RouteGeometry.dist(last, p) > 1500) { out += box(p.latitude, p.longitude, 1.5); last = p }
        points.lastOrNull()?.let { out += box(it.latitude, it.longitude, 3.0) }
        return out
    }

    /** Cuántos cuadros del mapa cubren [boxes] en el nivel [z]. */
    fun tiles(boxes: List<Box>, z: Int): Int {
        val n = 1 shl z; val seen = HashSet<Long>()
        fun col(lng: Double) = floor((lng + 180) / 360 * n).toInt().coerceIn(0, n - 1)
        fun row(lat: Double) = Math.toRadians(lat).let { floor((1 - ln(tan(it) + 1 / cos(it)) / Math.PI) / 2 * n).toInt().coerceIn(0, n - 1) }
        for (b in boxes) for (x in col(b.west)..col(b.east)) for (y in row(b.north)..row(b.south)) seen += x.toLong() * n + y
        return seen.size
    }
    /** El mayor detalle que cabe en el límite: en viajes muy largos se guarda un poco menos de detalle. */
    fun detail(boxes: List<Box>): Int = (14 downTo 9).firstOrNull { top -> (0..top).sumOf { tiles(boxes, it) } <= MAX_TILES } ?: 9

    /** Quindío y Risaralda completos (unos 25 MB entre los dos). De paso quedan Cartago, Manizales y Cajamarca. */
    val PLACES = listOf("quindio" to Box(4.07, -75.90, 4.73, -75.38), "risaralda" to Box(4.66, -76.22, 5.57, -75.37))
    fun inPlaces(lat: Double, lng: Double) = PLACES.any { (_, b) -> lat in b.south..b.north && lng in b.west..b.east }
    private fun sp(c: Context) = c.getSharedPreferences("joy_map", Context.MODE_PRIVATE)
    fun placesSaved(c: Context) = sp(c).getString("places_for", null).let { it != null && it == FreeMap.savedTiles(c) }

    /** ¿Falta bajarlos? Si los borraste a mano, no vuelve a hacerlo sola. */
    fun wantsPlaces(c: Context) = active == null && !sp(c).getBoolean("places_off", false) && (sp(c).contains("tiles_next") || !placesSaved(c))

    /** Cambia cuando queda guardado un mapa más nuevo: hay que recargarlo. */
    private val _renewed = MutableStateFlow(0)
    val renewed: StateFlow<Int> = _renewed

    /**
     * Guarda los dos departamentos, uno tras otro. Si apagas el carro, la próxima vez sigue: lo que ya bajó no se vuelve a bajar.
     * Cuando sale un mapa nuevo, se baja completo ANTES de cambiar: nunca te quedas sin el viejo.
     */
    fun keepPlaces(c: Context, quiet: Boolean = true) {
        val next = sp(c).getString("tiles_next", null); val tiles = next ?: FreeMap.savedTiles(c) ?: return
        if (_state.value.busy || (next == null && placesSaved(c))) return
        active?.let { it.setObserver(null); it.setDownloadState(OfflineRegion.STATE_INACTIVE) }; active = null
        fun go(i: Int) {
            if (i < PLACES.size) { download(c, PLACES[i].first, listOf(PLACES[i].second), if (i == 0) "Quindío" else "Risaralda", quiet, tiles, next = { go(i + 1) }); return }
            val e = sp(c).edit().putString("places_for", tiles).putString("zone_for", tiles)
            if (next != null) e.putString("tiles", next).putLong("tiles_at", System.currentTimeMillis()).remove("tiles_next")
            e.commit(); if (next != null) _renewed.value++
            if (!quiet) _state.value = State(text = "Listo: Quindío y Risaralda guardados sin internet")
        }
        go(0)
    }

    /** Tu ciudad: 12 km a la redonda. */
    fun downloadArea(c: Context, center: LatLng) = download(c, "zona", listOf(box(center.latitude, center.longitude, 12.0)), "tu zona")
    fun downloadRoute(c: Context, points: List<LatLng>) { if (points.size >= 2) download(c, "ruta", corridor(points), "tu ruta") }

    /** La primera vez que Joy sabe dónde estás, guarda tu zona sola y callada. */
    fun keepZone(c: Context, center: LatLng) {
        val sp = c.getSharedPreferences("joy_map", Context.MODE_PRIVATE); val tiles = FreeMap.savedTiles(c) ?: return
        if (_state.value.busy || active != null || sp.getString("zone_for", null) == tiles) return
        download(c, "zona", listOf(box(center.latitude, center.longitude, 12.0)), "tu zona", quiet = true) { sp.edit().putString("zone_for", tiles).commit() }
    }

    private fun download(c: Context, id: String, boxes: List<Box>, what: String, quiet: Boolean = false, from: String? = null, next: (() -> Unit)? = null, done: () -> Unit = {}) {
        if (_state.value.busy && next == null) return
        val tiles = from ?: FreeMap.savedTiles(c)
        if (tiles == null || !FreeMap.available(c)) { if (!quiet) _state.value = State(text = "Todavía no puedo guardar mapas: revisa el internet e intenta otra vez"); return }
        fun show(s: State) { if (!quiet) _state.value = s }
        val failed = State(text = "No se pudo descargar: revisa la conexión e intenta otra vez")
        show(State(busy = true, text = "Descargando $what…"))
        org.maplibre.android.MapLibre.getInstance(c)
        val om = OfflineManager.getInstance(c)
        // Solo las calles: letras, iconos y colores ya vienen dentro de Joy
        val style = """{"version":8,"sources":{"calles":${FreeMap.source(tiles)}},"layers":[{"id":"a","type":"line","source":"calles","source-layer":"transportation"}]}"""
        om.putResourceWithUrl(STYLE, style.toByteArray(), 0, 0, null, false)
        val shape = MultiPolygon.fromPolygons(boxes.map { b ->
            Polygon.fromLngLats(listOf(listOf(Point.fromLngLat(b.west, b.south), Point.fromLngLat(b.east, b.south), Point.fromLngLat(b.east, b.north), Point.fromLngLat(b.west, b.north), Point.fromLngLat(b.west, b.south))))
        })
        val def = OfflineGeometryRegionDefinition(STYLE, shape, 0.0, detail(boxes).toDouble(), 1f)
        om.createOfflineRegion(def, id.toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onError(error: String) { show(failed) }
            override fun onCreate(offlineRegion: OfflineRegion) {
                active = offlineRegion
                offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                    override fun onError(error: OfflineRegionError) {}      // sin señal: sigue sola cuando vuelva
                    override fun mapboxTileCountLimitExceeded(limit: Long) {}
                    override fun onStatusChanged(status: OfflineRegionStatus) {
                        if (active !== offlineRegion) return
                        val mb = status.completedResourceSize / (1024 * 1024)
                        if (status.isComplete && status.isRequiredResourceCountPrecise) {
                            offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE); offlineRegion.setObserver(null); active = null
                            removeOthers(c, id, offlineRegion.id); done()
                            if (next != null) { next(); return }
                            show(State(text = "Listo: $what guardada sin internet ($mb MB)"))
                        } else {
                            val pct = if (status.requiredResourceCount > 0) (status.completedResourceCount * 100 / status.requiredResourceCount).toInt() else 0
                            show(State(busy = true, percent = pct, text = "Descargando $what: $pct% ($mb MB)"))
                        }
                    }
                })
                offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
            }
        })
    }

    /** Lo guardado antes con el mismo nombre ([id]), o todo si es null. */
    private fun removeOthers(c: Context, id: String?, keep: Long) {
        OfflineManager.getInstance(c).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onError(error: String) {}
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                offlineRegions?.filter { it.id != keep && (id == null || String(it.metadata) == id) }?.forEach {
                    it.delete(object : OfflineRegion.OfflineRegionDeleteCallback { override fun onDelete() {} ; override fun onError(error: String) {} })
                }
            }
        })
    }

    fun stop() {
        active?.let { it.setObserver(null); it.setDownloadState(OfflineRegion.STATE_INACTIVE) }; active = null
        _state.value = State(text = "Descarga detenida")
    }

    fun clearAll(c: Context) {
        if (active != null) stop()
        removeOthers(c, null, -1L)
        sp(c).edit().remove("places_for").remove("tiles_next").putBoolean("places_off", true).commit()
        _state.value = State(text = "Mapas descargados borrados")
    }
}
