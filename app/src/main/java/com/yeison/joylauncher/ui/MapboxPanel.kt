package com.yeison.joylauncher.ui

import kotlinx.coroutines.delay
import com.mapbox.maps.plugin.gestures.addOnMapLongClickListener
import kotlinx.coroutines.launch
import com.yeison.joylauncher.data.RoadMatcher
import com.mapbox.maps.extension.style.layers.generated.symbolLayer
import kotlinx.coroutines.withTimeoutOrNull

import android.view.Gravity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.fillMaxSize
import com.mapbox.android.gestures.MoveGestureDetector
import com.mapbox.android.gestures.StandardScaleGestureDetector
import com.mapbox.bindgen.Value
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.extension.style.expressions.generated.Expression
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.circleLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.sources.generated.vectorSource
import com.mapbox.maps.extension.style.sources.getSourceAs
import com.mapbox.maps.plugin.PuckBearing
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.maps.plugin.attribution.attribution
import com.mapbox.maps.plugin.compass.compass
import com.mapbox.maps.plugin.gestures.OnMoveListener
import com.mapbox.maps.plugin.gestures.OnScaleListener
import com.mapbox.maps.plugin.gestures.gestures
import com.mapbox.maps.plugin.locationcomponent.LocationConsumer
import com.mapbox.maps.plugin.locationcomponent.LocationProvider
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.maps.plugin.logo.logo
import com.mapbox.maps.plugin.scalebar.scalebar
import com.yeison.joylauncher.data.Place
import com.yeison.joylauncher.data.Prefs
import com.yeison.joylauncher.data.Progress
import com.yeison.joylauncher.data.RouteInfo

/** Le pasa al mapa TU posición (la misma que usa la ruta), para que el carro 3D vaya pegado a la vía. */
private class JoyLocationProvider : LocationProvider {
    private var consumer: LocationConsumer? = null
    var last: Pair<Point, Double>? = null
        private set
    override fun registerLocationConsumer(locationConsumer: LocationConsumer) {
        consumer = locationConsumer
        last?.let { (p, b) -> locationConsumer.onLocationUpdated(p); locationConsumer.onBearingUpdated(b) }
    }
    override fun unRegisterLocationConsumer(locationConsumer: LocationConsumer) {
        if (consumer === locationConsumer) consumer = null
    }
    /** Velocidad pareja durante [ms]: así la flecha se desliza en vez de frenar y arrancar en cada lectura. */
    fun update(p: Point, bearing: Double, ms: Long) {
        last = p to bearing
        consumer?.onLocationUpdated(p, options = { duration = ms; interpolator = android.view.animation.LinearInterpolator() })
        consumer?.onBearingUpdated(bearing, options = { duration = minOf(ms, 700L) })
    }
}

/** ¿Toca mapa de día? Automático: de 6 a. m. a 6 p. m. */
private fun isDay(prefs: Prefs): Boolean = when (prefs.mapTheme) {
    "day" -> true
    "night" -> false
    else -> java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) in 6..17
}

/**
 * Noche: azul índigo profundo tipo Volvo / Google integrado.
 * Día: claro y suave, para que se vea bien con el sol pegando en la pantalla.
 */
private fun applyTheme(m: com.mapbox.maps.MapboxMap, day: Boolean) {
    // La luz "night" de Mapbox oscurecía todo por encima de nuestros colores. Ahora la noche usa
    // luz neutra y SOLO nuestros colores índigo: se ve de noche, pero claro y legible.
    runCatching { m.setStyleImportConfigProperty("basemap", "lightPreset", Value.valueOf("day")) }
    val colors = if (day) mapOf(
        "colorLand" to "#eef1f6",
        "colorWater" to "#a9cdf0",
        "colorGreenspace" to "#cde7d4",
        "colorCommercial" to "#e7eaf1",
        "colorIndustrial" to "#e4e7ee",
        "colorEducation" to "#e7eaf1",
        "colorMedical" to "#e7eaf1",
        "colorRoads" to "#ffffff",
        "colorTrunks" to "#fff2cf",
        "colorMotorways" to "#ffdc8f",
        "colorBuildings" to "#dce1eb",
        "colorPlaceLabels" to "#2d3446",
        "colorRoadLabels" to "#474f63",
    ) else mapOf(
        // Azul índigo como el Volvo, pero más claro para que se vea bien de noche
        "colorLand" to "#2f3a6b",
        "colorWater" to "#1c3a78",
        "colorGreenspace" to "#28636b",
        "colorCommercial" to "#35407a",
        "colorIndustrial" to "#323c72",
        "colorEducation" to "#35407a",
        "colorMedical" to "#35407a",
        "colorRoads" to "#8189c4",
        "colorTrunks" to "#959ed6",
        "colorMotorways" to "#a9b1e6",
        "colorBuildings" to "#3f4a86",
        "colorPlaceLabels" to "#eef0ff",
        "colorRoadLabels" to "#dde1fb",
    )
    for ((k, v) in colors) runCatching { m.setStyleImportConfigProperty("basemap", k, Value.valueOf(v)) }
    runCatching {
        val st = m.getStyle() ?: return@runCatching
        st.setStyleLayerProperty("joy-road-names", "text-color", Value.valueOf(if (day) "#1f2533" else "#ffffff"))
        st.setStyleLayerProperty("joy-road-names", "text-halo-color", Value.valueOf(if (day) "#ffffff" else "#1d2550"))
        st.setStyleLayerProperty("joy-poi-names", "text-color", Value.valueOf(if (day) "#3a4256" else "#d7defa"))
        st.setStyleLayerProperty("joy-poi-names", "text-halo-color", Value.valueOf(if (day) "#ffffff" else "#1d2550"))
        st.setStyleLayerProperty("joy-poi-dots", "circle-color", Value.valueOf(if (day) "#4f7fd9" else "#8fb4ff"))
        st.setStyleLayerProperty("joy-poi-dots", "circle-stroke-color", Value.valueOf(if (day) "#ffffff" else "#1d2550"))
        st.setStyleLayerProperty("joy-hood-names", "text-color", Value.valueOf(if (day) "#56607a" else "#c9d0ff"))
        st.setStyleLayerProperty("joy-hood-names", "text-halo-color", Value.valueOf(if (day) "#ffffff" else "#1d2550"))
    }
    // Los nombres pequeños de Mapbox se apagan: quedan los nuestros (más grandes)
    runCatching { m.setStyleImportConfigProperty("basemap", "showRoadLabels", Value.valueOf(false)) }
    runCatching { m.setStyleImportConfigProperty("basemap", "showPlaceLabels", Value.valueOf(false)) }
    // Más liviano para la pantalla: sin árboles ni monumentos 3D
    runCatching { m.setStyleImportConfigProperty("basemap", "show3dTrees", Value.valueOf(false)) }
    runCatching { m.setStyleImportConfigProperty("basemap", "show3dLandmarks", Value.valueOf(false)) }
}

/** Calles que el mapa ya dibujó alrededor de un punto (sin internet). */
private suspend fun mapRoadsAround(mv: MapView, lat: Double, lng: Double, ahead: Boolean = false): List<List<DoubleArray>> =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        runCatching {
            val m = mv.mapboxMap
            val px = m.pixelForCoordinate(Point.fromLngLat(lng, lat))
            val r = 220.0
            val up = if (ahead) 380.0 else r     // con ruta interesa lo que viene
            m.queryRenderedFeatures(
                com.mapbox.maps.RenderedQueryGeometry(com.mapbox.maps.ScreenBox(
                    com.mapbox.maps.ScreenCoordinate(px.x - r, px.y - up), com.mapbox.maps.ScreenCoordinate(px.x + r, px.y + r))),
                com.mapbox.maps.RenderedQueryOptions(listOf("joy-roads-q"), null)
            ) { res ->
                val lines = ArrayList<List<DoubleArray>>()
                res.value?.forEach { qf ->
                    when (val g = qf.queriedFeature.feature.geometry()) {
                        is LineString -> lines += g.coordinates().map { doubleArrayOf(it.latitude(), it.longitude()) }
                        is com.mapbox.geojson.MultiLineString -> g.coordinates().forEach { ln -> lines += ln.map { doubleArrayOf(it.latitude(), it.longitude()) } }
                        else -> {}
                    }
                }
                if (cont.isActive) cont.resumeWith(Result.success(lines))
            }
        }.onFailure { if (cont.isActive) cont.resumeWith(Result.success(emptyList())) }
    }

/** Colores de la ruta (centro, resplandor suave). Tonos sobrios, tipo carro de gama alta. */
private fun routeColors(key: String): Pair<String, String> = when (key) {
    "pearl" -> "#ffffff" to "#b8c7de"      // blanco perla
    "mint" -> "#e9fff6" to "#62c9a2"       // menta suave
    "lavender" -> "#f3f0ff" to "#a397e6"   // lavanda suave
    else -> "#e4f1ff" to "#79acf2"         // azul hielo
}
private const val W_MIDBLUR = """["interpolate",["linear"],["zoom"],12,1.5,17,4,19,7]"""
private const val W_CORE = """["interpolate",["exponential",1.5],["zoom"],12,4.5,15,9.5,17,18,19,38]"""

// Calles por donde puede ir un carro (sin peatonales, caminos ni rieles)
private const val ROAD_FILTER = """["match",["get","class"],["motorway","motorway_link","trunk","trunk_link","primary","primary_link","secondary","secondary_link","tertiary","tertiary_link","street","street_limited","service"],true,false]"""

private const val ROAD_NAME_FILTER = """["all",["has","name"],["match",["get","class"],["motorway","trunk","primary","secondary","tertiary","street","street_limited","service"],true,false]]"""
// Lugares con nombre; los más importantes primero (filterrank bajo = más relevante)
private const val POI_FILTER = """["all",["has","name"],["<=",["get","filterrank"],3]]"""
private const val ROAD_NAME_SIZE = """["interpolate",["linear"],["zoom"],13,12,16,15,18,18,20,21]"""

// Expresiones de estilo (JSON de Mapbox)
private const val TRAFFIC_COLOR = """["match",["get","congestion"],
  "low","#2bd4a8",
  "moderate","#ffb547",
  "heavy","#ff7a3d",
  "severe","#e0233c",
  "#2bd4a8"]"""
// Fluido casi invisible (para que el mapa no se vea pintado de verde); lento/trancón bien visibles
private const val TRAFFIC_OPACITY = """["match",["get","congestion"],"low",0.0,"moderate",0.9,"heavy",0.95,"severe",1.0,0.0]"""
private const val TRAFFIC_WIDTH = """["interpolate",["exponential",1.5],["zoom"],12,2.0,16,4.5,19,9.0]"""
// Anchos de la ruta según el zoom (de lejos fina, de cerca bien gruesa como en los carros nuevos)
private const val W_GLOW = """["interpolate",["exponential",1.5],["zoom"],12,13,15,30,17,54,19,106]"""
private const val W_BLUR = """["interpolate",["linear"],["zoom"],12,6,17,16,19,28]"""
private const val W_CASING = """["interpolate",["exponential",1.5],["zoom"],12,8,15,17,17,30,19,62]"""
private const val W_LINE = """["interpolate",["exponential",1.5],["zoom"],12,4.5,15,9.5,17,19,19,40]"""
// Rojo: accidente / vía cerrada · Naranja: obras · Amarillo: otros
private const val INCIDENT_COLOR = """["match",["get","class"],
  ["accident","road_closure","disabled_vehicle","road_hazard"],"#ff3b4e",
  ["construction","lane_restriction"],"#ff9f2e",
  "#ffd34e"]"""
private const val SPAN_COLOR = """["match",["get","c"],"jam","#ff4d5e","#ffb547"]"""

@Composable
fun MapboxPanel(
    buildings: Boolean,
    trafficAll: Boolean,
    location: android.location.Location?,
    is3D: Boolean,
    follow: Boolean,
    onUserMoved: () -> Unit,
    route: RouteInfo?,
    destination: Place?,
    progress: Progress?,
    carSnap: com.google.android.gms.maps.model.LatLng? = null,
    onLongPress: ((com.google.android.gms.maps.model.LatLng) -> Unit)? = null,
    picks: List<com.google.android.gms.maps.model.LatLng> = emptyList(),
    progressAt: Long = 0L,
    speedKmh: Int = 0,
    coveredLeft: Int = 0,
) {
    // Píxeles de la izquierda que quedan debajo de la música: el carro se centra en lo que sí se ve
    val covered by androidx.compose.runtime.rememberUpdatedState(coveredLeft)
    val longPress = androidx.compose.runtime.rememberUpdatedState(onLongPress)
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val provider = remember { JoyLocationProvider() }
    // Bordes suavizados (4 muestras por punto): sin esto el carrito 3D se ve pixelado
    val smooth = remember { prefs.roughForVersion != com.yeison.joylauncher.BuildConfig.VERSION_CODE }
    var mapView by remember { mutableStateOf<MapView?>(null) }
    var styleReady by remember { mutableStateOf(false) }
    var baseZoom by remember { mutableStateOf(prefs.mapZoom) }
    val carRot = remember { mutableStateOf(prefs.carRotation) }
    val carScale = remember { mutableStateOf(prefs.carScale) }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            MapView(c, com.mapbox.maps.MapInitOptions(c, antialiasingSampleCount = if (smooth) 4 else 1)).also { mv ->
                // Modo rápido: 24 cuadros por segundo (se ve fluido y deja procesador libre para el resto)
                if (Prefs(c).fastMode) runCatching { mv.setMaximumFps(24) }
                else if (com.yeison.joylauncher.data.Perf.lowRam(c)) runCatching { mv.setMaximumFps(30) }
                mapView = mv
                // Dejar presionado el mapa: guardar ese punto como lugar favorito
                mv.mapboxMap.addOnMapLongClickListener { p: Point ->
                    longPress.value?.invoke(com.google.android.gms.maps.model.LatLng(p.latitude(), p.longitude())); true
                }
                mv.scalebar.enabled = false
                mv.compass.enabled = false
                // Logo y créditos de Mapbox (obligatorios): arriba del velocímetro, a la izquierda
                mv.logo.position = Gravity.BOTTOM or Gravity.START
                mv.logo.marginBottom = 300f
                mv.logo.marginLeft = 20f
                mv.attribution.position = Gravity.BOTTOM or Gravity.START
                mv.attribution.marginBottom = 300f
                mv.attribution.marginLeft = 220f
                mv.gestures.pitchEnabled = true
                mv.gestures.addOnMoveListener(object : OnMoveListener {
                    override fun onMoveBegin(detector: MoveGestureDetector) { onUserMoved() }
                    override fun onMove(detector: MoveGestureDetector): Boolean = false
                    override fun onMoveEnd(detector: MoveGestureDetector) {}
                })
                mv.gestures.addOnScaleListener(object : OnScaleListener {
                    override fun onScaleBegin(detector: StandardScaleGestureDetector) { onUserMoved() }
                    override fun onScale(detector: StandardScaleGestureDetector) {}
                    override fun onScaleEnd(detector: StandardScaleGestureDetector) {
                        // Se recuerda el zoom que escogiste con los dedos
                        val z = mv.mapboxMap.cameraState.zoom.toFloat().coerceIn(14.5f, 20.5f)
                        baseZoom = z; prefs.mapZoom = z
                    }
                })
                mv.location.setLocationProvider(provider)
                mv.mapboxMap.loadStyle(Style.STANDARD) { style ->
                    val m = mv.mapboxMap
                    // Modo noche (se revisa que de verdad se aplique)
                    runCatching { m.setStyleImportConfigProperty("basemap", "theme", Value.valueOf("default")) }
                    runCatching { m.setStyleImportConfigProperty("basemap", "showPointOfInterestLabels", Value.valueOf(false)) }
                    runCatching { m.setStyleImportConfigProperty("basemap", "showTransitLabels", Value.valueOf(false)) }
                    applyTheme(m, isDay(prefs))
                    // Tráfico de todas las calles, con colores elegantes (fluido = verde agua suave)
                    runCatching {
                        style.addSource(vectorSource("joy-traffic") { url("mapbox://mapbox.mapbox-traffic-v1") })
                        style.addLayer(lineLayer("joy-traffic-layer", "joy-traffic") {
                            sourceLayer("traffic")
                            slot("middle")
                            lineCap(LineCap.ROUND); lineJoin(LineJoin.ROUND)
                            lineColor(Expression.fromRaw(TRAFFIC_COLOR))
                            lineOpacity(Expression.fromRaw(TRAFFIC_OPACITY))
                            lineWidth(Expression.fromRaw(TRAFFIC_WIDTH))
                            lineEmissiveStrength(1.0)
                        })
                    }
                    // Incidentes (accidentes, obras, vías cerradas) de Mapbox. Si no hay datos, no se ve nada.
                    runCatching {
                        if (prefs.fastMode) error("modo rápido: sin capa de incidentes")
                        style.addSource(vectorSource("joy-incidents") { url("mapbox://mapbox.mapbox-incidents-v1") })
                        style.addLayer(lineLayer("joy-incident-lines", "joy-incidents") {
                            sourceLayer("incidents"); slot("middle")
                            lineColor(Expression.fromRaw(INCIDENT_COLOR)); lineWidth(5.0); lineDasharray(listOf(1.2, 1.0))
                            lineOpacity(0.95); lineEmissiveStrength(1.0)
                        })
                        style.addLayer(circleLayer("joy-incident-dots", "joy-incidents") {
                            sourceLayer("incidents"); slot("top")
                            circleColor(Expression.fromRaw(INCIDENT_COLOR)); circleRadius(9.0)
                            circleStrokeColor("#ffffff"); circleStrokeWidth(2.5); circleEmissiveStrength(1.0)
                            circlePitchAlignment(com.mapbox.maps.extension.style.layers.properties.generated.CirclePitchAlignment.MAP)
                        })
                    }
                    // Ruta: brillo, borde y línea
                    style.addSource(geoJsonSource("joy-route") { featureCollection(FeatureCollection.fromFeatures(emptyList())) })
                    style.addSource(geoJsonSource("joy-spans") { featureCollection(FeatureCollection.fromFeatures(emptyList())) })
                    style.addSource(geoJsonSource("joy-dest") { featureCollection(FeatureCollection.fromFeatures(emptyList())) })
                    // Calles del mapa (invisibles) para pegar la flecha a la vía sin internet
                    runCatching {
                        style.addSource(vectorSource("joy-streets") { url("mapbox://mapbox.mapbox-streets-v8") })
                        style.addLayer(lineLayer("joy-roads-q", "joy-streets") {
                            sourceLayer("road"); slot("bottom")
                            filter(Expression.fromRaw(ROAD_FILTER))
                            lineColor("#000000"); lineOpacity(0.01); lineWidth(2.0)
                        })
                        // Nombres de calles y carreras: grandes y legibles sobre la vía
                        style.addLayer(symbolLayer("joy-road-names", "joy-streets") {
                            sourceLayer("road"); slot("top")
                            filter(Expression.fromRaw(ROAD_NAME_FILTER))
                            symbolPlacement(com.mapbox.maps.extension.style.layers.properties.generated.SymbolPlacement.LINE)
                            textField(Expression.fromRaw("""["get","name"]"""))
                            textFont(listOf("DIN Pro Regular", "Arial Unicode MS Regular"))
                            // Letra derecha hacia ti (no acostada en el piso): se lee nítida con el mapa inclinado
                            textPitchAlignment(com.mapbox.maps.extension.style.layers.properties.generated.TextPitchAlignment.VIEWPORT)
                            textSize(Expression.fromRaw(ROAD_NAME_SIZE))
                            textMaxAngle(40.0); textPadding(6.0); symbolSpacing(220.0)
                            textColor("#ffffff"); textHaloColor("#1d2550"); textHaloWidth(0.0)
                            textEmissiveStrength(1.0)
                        })
                        // Negocios y lugares: letra sencilla y nítida, con un puntico
                        style.addLayer(circleLayer("joy-poi-dots", "joy-streets") {
                            sourceLayer("poi_label"); slot("top"); minZoom(15.5)
                            filter(Expression.fromRaw(POI_FILTER))
                            circleRadius(3.0); circleColor("#8fb4ff"); circleStrokeWidth(0.0)
                            circlePitchAlignment(com.mapbox.maps.extension.style.layers.properties.generated.CirclePitchAlignment.VIEWPORT)
                            circleEmissiveStrength(1.0)
                        })
                        style.addLayer(symbolLayer("joy-poi-names", "joy-streets") {
                            sourceLayer("poi_label"); slot("top"); minZoom(15.5)
                            filter(Expression.fromRaw(POI_FILTER))
                            textField(Expression.fromRaw("""["get","name"]"""))
                            textFont(listOf("DIN Pro Regular", "Arial Unicode MS Regular"))
                            textSize(Expression.fromRaw("""["interpolate",["linear"],["zoom"],15.5,11,18,13,20,15]"""))
                            textPitchAlignment(com.mapbox.maps.extension.style.layers.properties.generated.TextPitchAlignment.VIEWPORT)
                            textAnchor(com.mapbox.maps.extension.style.layers.properties.generated.TextAnchor.LEFT)
                            textOffset(listOf(0.7, 0.0)); textMaxWidth(10.0); textPadding(4.0)
                            textColor("#d7defa"); textHaloColor("#1d2550"); textHaloWidth(0.0)
                            textEmissiveStrength(1.0)
                        })
                        // Barrios: siempre visibles, aunque vayas con el mapa cerca
                        style.addLayer(symbolLayer("joy-hood-names", "joy-streets") {
                            sourceLayer("place_label"); slot("top")
                            filter(Expression.fromRaw("""["==",["get","class"],"settlement_subdivision"]"""))
                            minZoom(12.0)
                            textField(Expression.fromRaw("""["get","name"]"""))
                            textFont(listOf("DIN Pro Regular", "Arial Unicode MS Regular"))
                            textPitchAlignment(com.mapbox.maps.extension.style.layers.properties.generated.TextPitchAlignment.VIEWPORT)
                            textSize(Expression.fromRaw("""["interpolate",["linear"],["zoom"],12,13,16,16,19,19]"""))
                            textLetterSpacing(0.04); textMaxWidth(9.0); textPadding(20.0); textAllowOverlap(false); symbolSortKey(0.0)
                            textColor("#c9d0ff"); textHaloColor("#1d2550"); textHaloWidth(0.0)
                            textEmissiveStrength(1.0)
                        })
                    }
                    style.addLayer(lineLayer("joy-route-glow", "joy-route") {
                        slot("middle"); lineCap(LineCap.ROUND); lineJoin(LineJoin.ROUND)
                        lineColor(routeColors(prefs.routeColor).second); lineOpacity(0.22)
                        lineWidth(Expression.fromRaw(W_GLOW)); lineBlur(Expression.fromRaw(W_BLUR)); lineEmissiveStrength(1.0)
                    })
                    style.addLayer(lineLayer("joy-route-casing", "joy-route") {
                        slot("middle"); lineCap(LineCap.ROUND); lineJoin(LineJoin.ROUND)
                        lineColor(routeColors(prefs.routeColor).second); lineOpacity(0.6)
                        lineWidth(Expression.fromRaw(W_CASING)); lineBlur(Expression.fromRaw(W_MIDBLUR)); lineEmissiveStrength(1.0)
                    })
                    style.addLayer(lineLayer("joy-route-line", "joy-route") {
                        slot("middle"); lineCap(LineCap.ROUND); lineJoin(LineJoin.ROUND)
                        lineColor(routeColors(prefs.routeColor).first); lineWidth(Expression.fromRaw(W_CORE)); lineEmissiveStrength(1.0); lineCap(LineCap.ROUND); lineJoin(LineJoin.ROUND)
                    })
                    style.addLayer(lineLayer("joy-spans-line", "joy-spans") {
                        slot("middle"); lineCap(LineCap.ROUND); lineJoin(LineJoin.ROUND)
                        lineColor(Expression.fromRaw(SPAN_COLOR)); lineWidth(Expression.fromRaw(W_LINE)); lineEmissiveStrength(1.0); lineCap(LineCap.ROUND); lineJoin(LineJoin.ROUND)
                    })
                    style.addLayer(circleLayer("joy-dest-halo", "joy-dest") {
                        slot("top"); circleRadius(16.0); circleColor("#ff4d5e"); circleOpacity(0.25); circleEmissiveStrength(1.0)
                    })
                    style.addLayer(circleLayer("joy-dest-dot", "joy-dest") {
                        slot("top"); circleRadius(8.0); circleColor("#ff4d5e"); circleStrokeColor("#ffffff"); circleStrokeWidth(3.0); circleEmissiveStrength(1.0)
                    })
                    // Lugares cercanos para escoger: círculo con su número
                    style.addSource(geoJsonSource("joy-picks") { featureCollection(FeatureCollection.fromFeatures(emptyList())) })
                    style.addLayer(circleLayer("joy-picks-dot", "joy-picks") {
                        slot("top"); circleRadius(13.0); circleColor("#10141b")
                        circleStrokeColor("#6ee7b7"); circleStrokeWidth(2.5); circleEmissiveStrength(1.0)
                        circlePitchAlignment(com.mapbox.maps.extension.style.layers.properties.generated.CirclePitchAlignment.VIEWPORT)
                    })
                    style.addLayer(symbolLayer("joy-picks-num", "joy-picks") {
                        slot("top"); textField(Expression.fromRaw("""["get","n"]"""))
                        textFont(listOf("DIN Pro Medium", "Arial Unicode MS Regular")); textSize(13.0)
                        textColor("#ffffff"); textAllowOverlap(true); textIgnorePlacement(true)
                        textPitchAlignment(com.mapbox.maps.extension.style.layers.properties.generated.TextPitchAlignment.VIEWPORT)
                        textEmissiveStrength(1.0)
                    })
                    styleReady = true
                    mv.postDelayed({ applyTheme(m, isDay(prefs)) }, 1500)
                }
            }
        }
    )

    // Carro 3D como tu ubicación
    // Día / noche: se revisa cada 5 minutos y cuando cambias el ajuste
    val themeTick = remember { mutableStateOf(0) }
    LaunchedEffect(mapView, themeTick.value) {
        val mv = mapView ?: return@LaunchedEffect
        var lastDay: Boolean? = null
        while (true) {
            val day = isDay(prefs)
            if (day != lastDay) { runCatching { applyTheme(mv.mapboxMap, day) }; lastDay = day }
            delay(300_000)
        }
    }

    // Tu posición: el sedán blanco en 3D. Si la pantalla no puede con él, vuelve sola la flecha.
    val marker = remember {
        val ok = runCatching { ctx.assets.open("joy_sedan.glb").close() }.isSuccess
        com.yeison.joylauncher.data.MarkerChoice(startWithCar = ok && prefs.arrowForVersion != com.yeison.joylauncher.BuildConfig.VERSION_CODE, withLights = com.yeison.joylauncher.data.Features.LIGHTS, smooth = smooth)
    }
    var showLights by remember { mutableStateOf(marker.lights) }
    var showCar by remember { mutableStateOf(marker.car) }
    // En 2D el mapa se ve desde más lejos: el carrito va más pequeño para no tapar la calle
    val carSize = com.yeison.joylauncher.data.CarSize.of(carScale.value, is3D)
    LaunchedEffect(mapView, carSize, carRot.value, showCar) {
        val mv = mapView ?: return@LaunchedEffect
        val density = ctx.resources.displayMetrics.density
        val scale = (66.0 * density / 256.0) * (carScale.value / 18.0)
        val s = carSize
        mv.location.updateSettings {
            enabled = true
            locationPuck = if (showCar) com.mapbox.maps.plugin.LocationPuck3D(
                modelUri = "asset://joy_sedan.glb",
                modelScale = listOf(s, s, s),
                modelRotation = listOf(0f, 0f, carRot.value),
                modelCastShadows = false,      // la sombra ya viene pintada en el modelo: no cuesta nada
                modelReceiveShadows = false,
                modelEmissiveStrength = 0.45f,
            ) else com.mapbox.maps.plugin.LocationPuck2D(
                topImage = com.mapbox.maps.ImageHolder.from(com.yeison.joylauncher.R.drawable.nav_arrow),
                bearingImage = null,
                shadowImage = null,
                scaleExpression = com.mapbox.maps.extension.style.expressions.generated.Expression.literal(scale).toJson(),
            )
            puckBearingEnabled = true
            puckBearing = PuckBearing.HEADING
            // Latido: ondas azules que salen de la flecha (con el carrito las dibuja "joy-wave")
            pulsingEnabled = !showCar
            pulsingColor = android.graphics.Color.parseColor("#4f9bff")
            pulsingMaxRadius = (44f * density * (carScale.value / 18f)).toFloat()
        }
    }
    // Las mismas ondas, debajo del carrito (Mapbox no las trae para modelos 3D)
    LaunchedEffect(mapView, styleReady, showCar, carSize) {
        val mv = mapView ?: return@LaunchedEffect
        val st = (if (styleReady && showCar) mv.mapboxMap.getStyle() else null) ?: return@LaunchedEffect
        val density = ctx.resources.displayMetrics.density
        fun at(p: Point) = runCatching { st.setStyleLayerProperty("joy-wave", "location", p.forLayer()) }
        val listener = com.mapbox.maps.plugin.locationcomponent.OnIndicatorPositionChangedListener { p -> at(p) }
        try {
            runCatching {
                if (!st.styleLayerExists("joy-wave")) st.addLayer(
                    com.mapbox.maps.extension.style.layers.generated.locationIndicatorLayer("joy-wave") {
                        slot("middle"); emphasisCircleRadius(0.0); emphasisCircleColor("rgba(79,155,255,0)")
                    })
            }
            st.instant("joy-wave", "location", "emphasis-circle-radius", "emphasis-circle-color")
            // Parqueado el carro no se mueve y nadie avisa dónde está: se pone de una
            provider.last?.let { at(it.first) }
            mv.location.addOnIndicatorPositionChangedListener(listener)
            while (true) {
                val w = com.yeison.joylauncher.data.Wave.at(android.os.SystemClock.uptimeMillis())
                runCatching {
                    st.setStyleLayerProperty("joy-wave", "emphasis-circle-radius", Value.valueOf(w.radiusDp * density * carSize / 18.0))
                    st.setStyleLayerProperty("joy-wave", "emphasis-circle-color", Value.valueOf("rgba(79,155,255,%.3f)".format(java.util.Locale.US, w.alpha)))
                }
                delay(if (w.alpha == 0.0) 100 else 40)     // el mapa dibuja máximo 24 veces por segundo
            }
        } finally {
            mv.location.removeOnIndicatorPositionChangedListener(listener)
            runCatching { st.removeStyleLayer("joy-wave") }
        }
    }
    CarLightsEffect(mapView, styleReady, showCar && showLights, carSize, provider, location, speedKmh)
    // Mide si el carrito pone lento el mapa (solo cuenta andando) y decide solo, sin ajustes
    val curFollow = androidx.compose.runtime.rememberUpdatedState(follow)
    val curSpeed = androidx.compose.runtime.rememberUpdatedState(location?.let { if (it.hasSpeed()) it.speed else 0f } ?: 0f)
    DisposableEffect(mapView) {
        val frames = java.util.concurrent.atomic.AtomicInteger()
        val sub = if (marker.settledOnArrow) null else mapView?.mapboxMap?.subscribeRenderFrameFinished { frames.incrementAndGet() }
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        val each = object : Runnable {
            override fun run() {
                marker.second(frames.getAndSet(0), curFollow.value && curSpeed.value > 3f)
                if (showCar != marker.car) showCar = marker.car
                if (showLights != marker.lights) showLights = marker.lights
                if (marker.tooSmooth && prefs.roughForVersion != com.yeison.joylauncher.BuildConfig.VERSION_CODE) prefs.roughForVersion = com.yeison.joylauncher.BuildConfig.VERSION_CODE
                if (marker.settledOnArrow) { if (marker.keepArrow) prefs.arrowForVersion = com.yeison.joylauncher.BuildConfig.VERSION_CODE; sub?.cancel() }
                else h.postDelayed(this, 1000)
            }
        }
        if (sub != null) h.postDelayed(each, 1000)
        onDispose { h.removeCallbacks(each); sub?.cancel() }
    }

    // Ajustes del carro desde la pantalla de Ajustes
    DisposableEffect(Unit) {
        val l = Prefs.listen(ctx) {
            carRot.value = prefs.carRotation; carScale.value = prefs.carScale; themeTick.value++
            // Color de la ruta cambiado en Ajustes: se aplica al instante
            runCatching {
                val st = mapView?.mapboxMap?.getStyle()
                val (line, casing) = routeColors(prefs.routeColor)
                st?.setStyleLayerProperty("joy-route-line", "line-color", Value.valueOf(line))
                st?.setStyleLayerProperty("joy-route-casing", "line-color", Value.valueOf(casing))
                st?.setStyleLayerProperty("joy-route-glow", "line-color", Value.valueOf(casing))
            }
        }
        onDispose { Prefs.unlisten(ctx, l) }
    }

    // Edificios 3D encendidos/apagados
    LaunchedEffect(styleReady, buildings) {
        if (!styleReady) return@LaunchedEffect
        runCatching { mapView?.mapboxMap?.setStyleImportConfigProperty("basemap", "show3dObjects", Value.valueOf(buildings)) }
    }
    // Tráfico de todas las calles visible o no
    LaunchedEffect(styleReady, trafficAll) {
        if (!styleReady) return@LaunchedEffect
        runCatching {
            mapView?.mapboxMap?.getStyle()?.setStyleLayerProperty("joy-traffic-layer", "visibility", Value.valueOf(if (trafficAll) "visible" else "none"))
        }
    }

    // La ruta centrada en las calles que dibuja el mapa. Se afina a medida que avanzas y el mapa carga lo que viene
    val align = remember(route) { route?.takeIf { it.points.size >= 2 }?.let { com.yeison.joylauncher.data.RouteAlign(com.yeison.joylauncher.data.RouteGeometry(it.points, emptyList())) } }
    var alignTick by remember { mutableStateOf(0) }
    // Ruta, tramos con trancón y destino
    LaunchedEffect(styleReady, align, ((progress?.along ?: 0.0) / 40).toInt(), alignTick) {
        if (!styleReady) return@LaunchedEffect
        val style = mapView?.mapboxMap?.getStyle() ?: return@LaunchedEffect
        val r = route
        val routeSrc = style.getSourceAs<GeoJsonSource>("joy-route")
        val spansSrc = style.getSourceAs<GeoJsonSource>("joy-spans")
        if (r == null || align == null) {
            routeSrc?.featureCollection(FeatureCollection.fromFeatures(emptyList()))
            spansSrc?.featureCollection(FeatureCollection.fromFeatures(emptyList()))
            return@LaunchedEffect
        }
        val from = ((progress?.along ?: 0.0) - 12).coerceAtLeast(0.0)
        fun List<com.google.android.gms.maps.model.LatLng>.shape() = LineString.fromLngLats(map { Point.fromLngLat(it.longitude, it.latitude) })
        // La ruta trae miles de puntos: se arma aparte para no trabar la flecha
        val (line, spans) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            Feature.fromGeometry(align.line(from).shape()) to r.traffic.filter { it.speed != "NORMAL" }.mapNotNull { sp ->
                val a = maxOf(align.metersAt(sp.startIdx), from); val b = align.metersAt(sp.endIdx)
                if (b - a < 5) null else Feature.fromGeometry(align.line(a, b).shape())
                    .also { it.addStringProperty("c", if (sp.speed == "TRAFFIC_JAM") "jam" else "slow") }
            }
        }
        routeSrc?.featureCollection(FeatureCollection.fromFeature(line))
        spansSrc?.featureCollection(FeatureCollection.fromFeatures(spans))
    }
    LaunchedEffect(styleReady, destination) {
        if (!styleReady) return@LaunchedEffect
        val src = mapView?.mapboxMap?.getStyle()?.getSourceAs<GeoJsonSource>("joy-dest") ?: return@LaunchedEffect
        val d = destination
        src.featureCollection(
            if (d == null) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(d.latLng.longitude, d.latLng.latitude)))
        )
    }

    // Lugares cercanos: se marcan con su número y la cámara los encuadra todos
    LaunchedEffect(styleReady, picks) {
        if (!styleReady) return@LaunchedEffect
        val mv = mapView ?: return@LaunchedEffect
        val src = mv.mapboxMap.getStyle()?.getSourceAs<GeoJsonSource>("joy-picks") ?: return@LaunchedEffect
        val pts = picks.map { Point.fromLngLat(it.longitude, it.latitude) }
        src.featureCollection(FeatureCollection.fromFeatures(pts.mapIndexed { i, pt ->
            Feature.fromGeometry(pt).also { it.addStringProperty("n", "${i + 1}") }
        }))
        if (pts.isNotEmpty()) runCatching {
            val all = pts + listOfNotNull(location?.let { Point.fromLngLat(it.longitude, it.latitude) })
            val d = mv.resources.displayMetrics.density.toDouble()
            @Suppress("DEPRECATION")
            val cam = mv.mapboxMap.cameraForCoordinates(
                all, CameraOptions.Builder().pitch(0.0).bearing(0.0).build(),
                EdgeInsets(90 * d, 60 * d + covered, 110 * d, if (covered > 0) 60 * d else 340 * d), 16.5, null
            )
            mv.camera.easeTo(cam, MapAnimationOptions.mapAnimationOptions { duration(700) })
        }
    }

    LaunchedEffect(mapView, coveredLeft) {
        val mv = mapView ?: return@LaunchedEffect
        mv.logo.marginLeft = 20f + coveredLeft; mv.attribution.marginLeft = 220f + coveredLeft
    }
    val lastCar = remember { mutableStateOf<Point?>(null) }
    val routeLock = remember { com.yeison.joylauncher.data.RouteLock() }
    // Calles del mapa a la memoria. Va en su propio ciclo: antes solo se pedían al llegar una ubicación nueva
    // (parqueado no llegan) y se botaba la respuesta si tardaba más de 0,8 s (la pantalla del carro es lenta).
    val roadsReady = remember { mutableStateOf(RoadMatcher.roadCount > 0) }
    val curLoc = androidx.compose.runtime.rememberUpdatedState(location)
    val curProgress = androidx.compose.runtime.rememberUpdatedState(progress)
    val curAlign = androidx.compose.runtime.rememberUpdatedState(align)
    LaunchedEffect(mapView, styleReady) {
        val mv = mapView ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        val policy = com.yeison.joylauncher.data.RoadQueryPolicy()
        while (true) {
            val l = curLoc.value
            val pr = curProgress.value
            val now = android.os.SystemClock.elapsedRealtime()
            val onRoute = pr != null && pr.offRouteMeters <= 25
            if (l != null && policy.shouldQuery(now, l.latitude, l.longitude, RoadMatcher.roadCount, onRoute)) {
                policy.queried(now, l.latitude, l.longitude)
                val lines = withTimeoutOrNull(6000) { mapRoadsAround(mv, l.latitude, l.longitude, ahead = onRoute) }
                if (!lines.isNullOrEmpty()) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { RoadMatcher.addLines(lines, l.latitude, l.longitude) }
                    roadsReady.value = true
                }
                val al = curAlign.value; val net = RoadMatcher.roads
                if (al != null && net != null && kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { al.update(curProgress.value?.along ?: 0.0, net) }) alignTick++
            }
            kotlinx.coroutines.delay(500)
        }
    }
    // Posición del carro y cámara que lo sigue (carro siempre abajo, viendo el camino)
    val motion = remember { com.yeison.joylauncher.data.ArrowMotion() }
    LaunchedEffect(mapView, location, progress?.snapped, progressAt, carSnap, follow, is3D, roadsReady.value) {
        val mv = mapView ?: return@LaunchedEffect
        val l = location ?: return@LaunchedEffect
        // Llegó una lectura nueva pero el avance en la ruta todavía es el de la anterior: ya viene en camino.
        // (Dibujar con el viejo movía la flecha dos veces por lectura, la primera hacia atrás.)
        if (progress != null && progressAt != l.elapsedRealtimeNanos) return@LaunchedEffect
        val moving = l.hasSpeed() && l.speed > 1.5f
        val plan = motion.plan(l.elapsedRealtimeNanos / 1_000_000L, android.os.SystemClock.elapsedRealtime(), if (l.hasSpeed()) l.speed else 0f)
        // Con ruta: la flecha va pegada a la ruta. Solo se suelta si llevas 3 lecturas seguidas a más de 60 m
        // (antes bastaba pasar de 40 m una vez y saltaba a la calle de al lado)
        val onRoute = routeLock.onRoute(progress)
        val cur = mv.mapboxMap.cameraState.bearing
        val heading: Double
        val spot: com.google.android.gms.maps.model.LatLng
        if (onRoute && progress != null) {
            RoadMatcher.reset()
            val pts = route?.points
            if (pts != null && progress.segIndex < pts.size - 1) {
                val (p, b) = com.yeison.joylauncher.data.ArrowMotion.walk(pts, progress.segIndex, progress.snapped, plan.meters)
                spot = align?.place(p, progress.along + plan.meters) ?: p; heading = b
            } else { spot = align?.place(progress.snapped, progress.along) ?: progress.snapped; heading = progress.bearing.toDouble() }
        } else {
            // Cálculo rápido con las calles que ya están en memoria (siempre termina: la flecha siempre se mueve)
            val m = RoadMatcher.match(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 20f,
                if (l.hasSpeed()) l.speed else 0f, if (moving && l.hasBearing()) l.bearing else null, System.currentTimeMillis())
            val next = if (m != null && moving) RoadMatcher.ahead(plan.meters) else null
            when {
                next != null -> { spot = next.first; heading = next.second }
                m != null -> { spot = m.first; heading = if (moving) m.second else cur }
                else -> {
                    heading = if (moving && l.hasBearing()) l.bearing.toDouble() else cur
                    val here = com.google.android.gms.maps.model.LatLng(l.latitude, l.longitude)
                    spot = if (moving && l.hasBearing()) com.yeison.joylauncher.data.ArrowMotion.straight(here, heading, plan.meters) else here
                }
            }
        }
        val car = motion.noReverse(spot, heading).let { Point.fromLngLat(it.longitude, it.latitude) }
        lastCar.value = car
        provider.update(car, heading, plan.durationMs)
        if (!follow) return@LaunchedEffect
        val kmh = if (l.hasSpeed()) l.speed * 3.6f else 0f
        val zoom = if (!is3D) 16.0 else (baseZoom - when {
            kmh > 90 -> 1.1f; kmh > 60 -> 0.6f; kmh > 40 -> 0.25f; else -> 0f
        }).toDouble()
        val h = mv.height.toDouble().coerceAtLeast(1.0)
        val cam = CameraOptions.Builder()
            .center(car)
            .zoom(zoom)
            .pitch(if (is3D) 62.0 else 0.0)
            .bearing(if (is3D) heading else 0.0)
            // Relleno arriba: el carro queda en la parte de abajo de la pantalla
            .padding(EdgeInsets(if (is3D) h * 0.42 else 0.0, covered.toDouble(), if (is3D) h * 0.05 else 0.0, 0.0))
            .build()
        // La cámara va al mismo paso que la flecha
        mv.camera.easeTo(cam, MapAnimationOptions.mapAnimationOptions { duration(plan.durationMs); interpolator(android.view.animation.LinearInterpolator()) })
    }
}

private fun Point.forLayer() = Value.valueOf(listOf(Value.valueOf(latitude()), Value.valueOf(longitude()), Value.valueOf(0.0)))

/**
 * Sin la transición de 0,3 s que Mapbox le pone a todo: como aquí se anima cuadro por cuadro, las
 * transiciones se atropellaban (ondas trabadas) y lo del piso se quedaba atrás del carro.
 */
private fun com.mapbox.maps.Style.instant(layer: String, vararg props: String) = props.forEach {
    runCatching { setStyleLayerProperty(layer, "$it-transition", Value.valueOf(hashMapOf("duration" to Value.valueOf(0L), "delay" to Value.valueOf(0L)))) }
}

private const val LAMPS = "joy-farolas"
private const val BRAKE = "joy-freno"

/**
 * El sedán vivo: farolas de noche y luz roja al frenar, dibujadas sobre el piso debajo del carrito.
 * Son dos imágenes que giran con él; apagadas no cuestan nada, y el modelo 3D nunca se recarga.
 */
@Composable
private fun CarLightsEffect(mapView: MapView?, styleReady: Boolean, on: Boolean, carSize: Float, provider: JoyLocationProvider, location: android.location.Location?, speedKmh: Int) {
    val ctx = LocalContext.current
    val loc = androidx.compose.runtime.rememberUpdatedState(location)
    val kmh = androidx.compose.runtime.rememberUpdatedState(speedKmh)
    LaunchedEffect(mapView, styleReady, on, carSize) {
        val mv = mapView ?: return@LaunchedEffect
        val st = (if (styleReady && on) mv.mapboxMap.getStyle() else null) ?: return@LaunchedEffect
        val size = 300.0 * ctx.resources.displayMetrics.density / 512.0 * (carSize / 18.0)
        var at: Point? = provider.last?.first
        var dir = provider.last?.second ?: 0.0
        val level = doubleArrayOf(0.0, 0.0)       // farolas, freno
        val ids = listOf(LAMPS, BRAKE)
        fun place(id: String) = runCatching {
            val p = at ?: return@runCatching
            st.setStyleLayerProperty(id, "location", p.forLayer())
            st.setStyleLayerProperty(id, "bearing", Value.valueOf(dir))
        }
        val onPos = com.mapbox.maps.plugin.locationcomponent.OnIndicatorPositionChangedListener { p -> at = p; ids.forEachIndexed { i, id -> if (level[i] > 0) place(id) } }
        val onDir = com.mapbox.maps.plugin.locationcomponent.OnIndicatorBearingChangedListener { b -> dir = b; ids.forEachIndexed { i, id -> if (level[i] > 0) place(id) } }
        try {
            runCatching {
                listOf(LAMPS to com.yeison.joylauncher.R.drawable.luz_farolas, BRAKE to com.yeison.joylauncher.R.drawable.luz_freno).forEach { (id, res) ->
                    if (!st.hasStyleImage(id)) st.addImage(id, android.graphics.BitmapFactory.decodeResource(ctx.resources, res))
                    if (!st.styleLayerExists(id)) st.addLayer(
                        com.mapbox.maps.extension.style.layers.generated.locationIndicatorLayer(id) {
                            slot("middle"); bearingImage(id); bearingImageSize(size); locationIndicatorOpacity(0.0)
                            visibility(com.mapbox.maps.extension.style.layers.properties.generated.Visibility.NONE)
                        })
                }
            }
            ids.forEach { st.instant(it, "location", "bearing", "location-indicator-opacity") }
            mv.location.addOnIndicatorPositionChangedListener(onPos)
            mv.location.addOnIndicatorBearingChangedListener(onDir)
            val brake = com.yeison.joylauncher.data.BrakeSense()
            var night = false
            var checkedAt = 0L
            var sampledAt = 0L
            var braking = false
            while (true) {
                val now = android.os.SystemClock.elapsedRealtime()
                val l = loc.value
                if (l != null && (checkedAt == 0L || now - checkedAt > 60_000)) {
                    checkedAt = now
                    night = com.yeison.joylauncher.data.Sun.lampsOn(System.currentTimeMillis(), l.latitude, l.longitude)
                }
                if (now - sampledAt >= 250) { sampledAt = now; braking = brake.update(now, kmh.value, l?.provider != com.yeison.joylauncher.data.LocationHub.GUESSED && l?.provider != com.yeison.joylauncher.data.LocationHub.BLIND) }
                var changing = false
                doubleArrayOf(if (night) 1.0 else 0.0, if (braking) 1.0 else 0.0).forEachIndexed { i, goal ->
                    val was = level[i]
                    if (was == goal) return@forEachIndexed
                    val step = if (i == 1) 0.34 else 0.12     // el freno prende casi de una; las farolas, suave
                    level[i] = if (goal > was) minOf(goal, was + step) else maxOf(goal, was - step)
                    changing = true
                    runCatching {
                        if (was == 0.0) { place(ids[i]); st.setStyleLayerProperty(ids[i], "visibility", Value.valueOf("visible")) }
                        st.setStyleLayerProperty(ids[i], "location-indicator-opacity", Value.valueOf(level[i]))
                        if (level[i] == 0.0) st.setStyleLayerProperty(ids[i], "visibility", Value.valueOf("none"))
                    }
                }
                delay(if (changing) 50 else 250)
            }
        } finally {
            mv.location.removeOnIndicatorPositionChangedListener(onPos)
            mv.location.removeOnIndicatorBearingChangedListener(onDir)
            ids.forEach { id -> runCatching { st.removeStyleLayer(id) } }
        }
    }
}
