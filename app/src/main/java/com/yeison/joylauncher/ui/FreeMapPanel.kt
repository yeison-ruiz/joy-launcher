package com.yeison.joylauncher.ui

import android.graphics.RectF
import android.os.SystemClock
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.maps.model.LatLng
import com.yeison.joylauncher.data.ArrowMotion
import com.yeison.joylauncher.data.BrakeSense
import com.yeison.joylauncher.data.Cam
import com.yeison.joylauncher.data.CamCatch
import com.yeison.joylauncher.data.CarPose
import com.yeison.joylauncher.data.CarSize
import com.yeison.joylauncher.data.Features
import com.yeison.joylauncher.data.FreeMap
import com.yeison.joylauncher.data.LocationHub
import com.yeison.joylauncher.data.MapMotion
import com.yeison.joylauncher.data.OfflineMaps
import com.yeison.joylauncher.data.Place
import com.yeison.joylauncher.data.Prefs
import com.yeison.joylauncher.data.Progress
import com.yeison.joylauncher.data.RoadMatcher
import com.yeison.joylauncher.data.RoadRibbon
import com.yeison.joylauncher.data.RoadTrail
import com.yeison.joylauncher.data.TripLog
import com.yeison.joylauncher.data.RoadQueryPolicy
import com.yeison.joylauncher.data.RouteAlign
import com.yeison.joylauncher.data.RouteGeometry
import com.yeison.joylauncher.data.RouteInfo
import com.yeison.joylauncher.data.RouteLock
import com.yeison.joylauncher.data.Sun
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.gestures.MoveGestureDetector
import org.maplibre.android.gestures.StandardScaleGestureDetector
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point
import android.location.Location

private typealias MapLatLng = org.maplibre.android.geometry.LatLng

/** ¿Toca mapa de día? Automático: de 6 a. m. a 6 p. m. */
internal fun isDay(prefs: Prefs): Boolean = when (prefs.mapTheme) {
    "day" -> true
    "night" -> false
    else -> java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) in 6..17
}

/** La flecha blanca pintada en el piso de la ruta, mirando hacia arriba. */
private fun floorArrow(): android.graphics.Bitmap {
    val k = 3f; val b = android.graphics.Bitmap.createBitmap((22 * k).toInt(), (64 * k).toInt(), android.graphics.Bitmap.Config.ARGB_8888); b.density = 480
    val p = android.graphics.Path().apply { moveTo(11f, 2f); lineTo(20f, 27f); lineTo(13.6f, 27f); lineTo(13.6f, 62f); lineTo(8.4f, 62f); lineTo(8.4f, 27f); lineTo(2f, 27f); close() }
    android.graphics.Canvas(b).apply { scale(k, k); drawPath(p, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF6F2E6.toInt() }) }
    return b
}

/** Una calle del mapa. [oneWay]: solo se anda en el orden de sus puntos. */
private class Road(val pts: List<DoubleArray>, val oneWay: Boolean) {
    val key = pts.first().let { a -> pts.last().let { b -> "%.5f,%.5f|%.5f,%.5f|%d".format(java.util.Locale.US, a[0], a[1], b[0], b[1], pts.size) } }
}

/**
 * Calles que el mapa ya dibujó alrededor de un punto y a lo largo de [path] (sin internet). Sin ciclorrutas, senderos
 * ni carril de TransMilenio. Las vías internas de conjuntos sí cuentan: por ahí también pasan rutas.
 */
private fun roadsAround(m: MapLibreMap, lat: Double, lng: Double, path: List<LatLng>, w: Int, h: Int): List<Road> {
    if (m.cameraPosition.zoom < 14.5) return emptyList()      // desde tan lejos no se dibujan todas
    val lines = ArrayList<Road>()
    fun add(l: List<Point>, way: Int) { lines += Road((if (way < 0) l.reversed() else l).map { doubleArrayOf(it.latitude(), it.longitude()) }, way != 0) }
    fun look(p: android.graphics.PointF, r: Float) {
        if (p.x < -r || p.y < -r || p.x > w + r || p.y > h + r) return
        for (f in m.queryRenderedFeatures(RectF(p.x - r, p.y - r, p.x + r, p.y + r), "c1", "c2", "c3", "c4")) {
            if (f.hasProperty("class") && f.getStringProperty("class") == "busway") continue
            val way = if (f.hasProperty("oneway")) runCatching { f.getNumberProperty("oneway").toInt() }.getOrDefault(0) else 0
            when (val g = f.geometry()) { is LineString -> add(g.coordinates(), way); is MultiLineString -> g.coordinates().forEach { add(it, way) }; else -> {} }
        }
    }
    look(m.projection.toScreenLocation(MapLatLng(lat, lng)), 220f)
    // El GPS puede estar corrido 80 m: también las calles de donde de verdad va el carro
    RoadMatcher.now()?.first?.let { if (com.yeison.joylauncher.data.RouteGeometry.dist(it, LatLng(lat, lng)) > 25) look(m.projection.toScreenLocation(MapLatLng(it.latitude, it.longitude)), 220f) }
    for (q in path) {
        val c = m.projection.toScreenLocation(MapLatLng(q.latitude, q.longitude)); val side = m.projection.toScreenLocation(MapLatLng(q.latitude + 0.00028, q.longitude + 0.00028))
        look(c, maxOf(kotlin.math.abs(side.x - c.x), kotlin.math.abs(side.y - c.y)).coerceIn(16f, 160f))
    }
    return lines
}

private fun List<LatLng>.shape() = LineString.fromLngLats(map { Point.fromLngLat(it.longitude, it.latitude) })
private val nothing: FeatureCollection get() = FeatureCollection.fromFeatures(emptyList<Feature>())
private fun Style.data(id: String, f: FeatureCollection) { getSourceAs<GeoJsonSource>(id)?.setGeoJson(f) }

@Composable
fun FreeMapPanel(
    location: Location?,
    is3D: Boolean,
    follow: Boolean,
    onUserMoved: () -> Unit,
    route: RouteInfo?,
    destination: Place?,
    progress: Progress?,
    onLongPress: ((LatLng) -> Unit)? = null,
    picks: List<LatLng> = emptyList(),
    progressAt: Long = 0L,
    speedKmh: Int = 0,
    coveredLeft: Int = 0,
    marks: List<com.yeison.joylauncher.data.RoadMark> = emptyList(),
    rain: com.yeison.joylauncher.data.RainAhead.Rain? = null,
    onMap: ((MapView, MapLibreMap) -> Unit)? = null,      // para medir en las pruebas
) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val moved = rememberUpdatedState(onUserMoved)
    val longPress = rememberUpdatedState(onLongPress)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var styleTick by remember { mutableIntStateOf(0) }
    var themeTick by remember { mutableIntStateOf(0) }
    var baseZoom by remember { mutableStateOf(prefs.freeZoom) }
    var carScale by remember { mutableStateOf(prefs.carScale) }
    val motion = remember { MapMotion() }
    val car = remember { CarView(ctx) }
    /** El dedo está mandando: la cámara no se mueve sola aunque la pantalla todavía no se haya enterado. */
    val finger = remember { booleanArrayOf(false) }

    val view = remember {
        FreeMap.opening(ctx)
        MapLibre.getInstance(ctx)
        // OpenFreeMap pide máximo 4 descargas a la vez
        org.maplibre.android.module.http.HttpRequestUtil.setOkHttpClient(okhttp3.OkHttpClient.Builder().dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 4 }).build())
        runCatching { OfflineManager.getInstance(ctx).setMaximumAmbientCacheSize(300L * 1024 * 1024, null) }
        val o = MapLibreMapOptions.createFromAttributes(ctx).attributionEnabled(false).logoEnabled(false).compassEnabled(false)
            .foregroundLoadColor(android.graphics.Color.parseColor(if (isDay(prefs)) "#eceff5" else "#333e72"))
            .camera(CameraPosition.Builder().target(prefs.lastSpot()).zoom(if (is3D) prefs.freeZoom.toDouble() else FLAT_ZOOM).tilt(if (is3D) TILT else 0.0).build())
        MapView(ctx, o).also { mv ->
            mv.onCreate(null)
            mv.getMapAsync { m ->
                runCatching { mv.setMaximumFps(30) }
                // Tan inclinado se ve media ciudad: lo lejano va con menos detalle, que de todos modos ni se alcanza a leer
                runCatching { m.setTileLodMinRadius(1.0); m.setTileLodScale(3.0); m.setTileLodPitchThreshold(0.5) }
                org.maplibre.android.maps.JoyTilt.unlock(m, 85.0)      // el motor le resta la parte que tapa el margen de arriba
                m.addOnMapLongClickListener { p -> longPress.value?.invoke(LatLng(p.latitude, p.longitude)); true }
                m.addOnMoveListener(object : MapLibreMap.OnMoveListener {
                    override fun onMoveBegin(detector: MoveGestureDetector) { finger[0] = true; moved.value() }
                    override fun onMove(detector: MoveGestureDetector) {}
                    override fun onMoveEnd(detector: MoveGestureDetector) {}
                })
                m.addOnScaleListener(object : MapLibreMap.OnScaleListener {
                    override fun onScaleBegin(detector: StandardScaleGestureDetector) { finger[0] = true; moved.value() }
                    override fun onScale(detector: StandardScaleGestureDetector) {}
                    override fun onScaleEnd(detector: StandardScaleGestureDetector) {
                        // Se recuerda el zoom que escogiste con los dedos
                        val z = m.cameraPosition.zoom.toFloat().coerceIn(14.5f, 20f); baseZoom = z; prefs.freeZoom = z
                    }
                })
                map = m; onMap?.invoke(mv, m)
            }
        }
    }
    AndroidView(modifier = Modifier.fillMaxSize(), factory = { c -> FrameLayout(c).apply { addView(view); addView(car) } })

    // El mapa duerme cuando Joy no está en pantalla
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o); view.onPause(); view.onStop(); view.onDestroy() }
    }
    DisposableEffect(Unit) {
        val l = Prefs.listen(ctx) { carScale = prefs.carScale; themeTick++ }
        onDispose { Prefs.unlisten(ctx, l) }
    }

    // Noche y día: se revisa cada 5 minutos y cuando cambias el ajuste
    var day by remember { mutableStateOf(isDay(prefs)) }
    LaunchedEffect(themeTick) { while (true) { day = isDay(prefs); delay(300_000) } }
    LaunchedEffect(day) { SkinState.dayMap = day }      // el tablero va con el mapa
    var sourceTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(map) { if (map != null && FreeMap.refresh(ctx, location?.let { OfflineMaps.inPlaces(it.latitude, it.longitude) } ?: true)) sourceTick++ }
    LaunchedEffect(Unit) { OfflineMaps.renewed.collect { if (it > 0) sourceTick++ } }
    LaunchedEffect(map, day, sourceTick) {
        val m = map ?: return@LaunchedEffect
        car.dark = !day; car.invalidate()
        style = null
        m.setStyle(Style.Builder().fromJson(FreeMap.style(ctx, day))) { st ->
            runCatching { st.addImage("via-flecha", floorArrow()); st.addImage("nada", android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888).apply { density = 160 }) }
            style = st; styleTick++
        }
    }
    // Abrió bien: si algún día no abre, la próxima vez Joy usa el mapa de Google
    LaunchedEffect(styleTick) { if (styleTick > 0) { delay(6000); FreeMap.opened(ctx) } }
    var routeColor by remember { mutableStateOf(RoadRibbon.color(prefs.routeColor)) }
    LaunchedEffect(themeTick) { routeColor = RoadRibbon.color(prefs.routeColor) }

    // Si la pantalla no puede con todo, se quitan los negocios antes que perder fluidez
    val load = remember { com.yeison.joylauncher.data.MapLoad() }
    val frames = remember { java.util.concurrent.atomic.AtomicInteger() }
    var lighter by remember { mutableIntStateOf(0) }
    val driving = rememberUpdatedState(follow && (location?.let { it.hasSpeed() && it.speed > 3f } ?: false))
    LaunchedEffect(map) {
        if (map == null) return@LaunchedEffect
        view.addOnDidFinishRenderingFrameListener(MapView.OnDidFinishRenderingFrameListener { _, _, _ -> frames.incrementAndGet() })
        while (true) { delay(1000); val n = frames.getAndSet(0); TripLog.add("F", n); if (load.second(n, driving.value)) lighter++ }
    }
    LaunchedEffect(style, lighter) { load.hidden.forEach { style?.getLayer(it)?.setProperties(PropertyFactory.visibility("none")) } }

    // La ruta centrada en las calles que dibuja el mapa. Se afina a medida que avanzas y el mapa carga lo que viene
    val align = remember(route) { route?.takeIf { it.points.size >= 2 }?.let { RouteAlign(RouteGeometry(it.points, emptyList())) } }
    var alignTick by remember { mutableIntStateOf(0) }
    val taping by TripLog.recording.collectAsState()
    LaunchedEffect(route, taping) { if (taping) route?.let { TripLog.route(it.points) } ?: TripLog.add("N") }      // N: sin ruta
    val trail = remember { RoadTrail() }
    LaunchedEffect(style, align, ((progress?.along ?: 0.0) / 10).toInt(), alignTick, routeColor) {
        val st = style ?: return@LaunchedEffect
        val r = route
        if (r == null || align == null) { trail.clear(); st.data("via", nothing); st.data("carril", nothing); st.data("flechas", nothing); return@LaunchedEffect }
        val from = ((progress?.let { align.metersOf(it) } ?: 0.0) + 12).coerceAtMost(align.total)      // el color arranca debajo del carro; atrás queda el asfalto
        // La ruta trae miles de puntos: se arma aparte para no trabar el carro
        val (road, lanes, arrows) = withContext(Dispatchers.Default) { runCatching {     // si algo falla se queda la línea que ya estaba; la app no se cierra
            val (start, past) = trail.advance(align, from)
            val busy = r.traffic.filter { it.speed != "NORMAL" }.map { RoadRibbon.Busy(maxOf(align.metersAt(it.startIdx), start), align.metersAt(it.endIdx), it.speed == "TRAFFIC_JAM") }.filter { it.to - it.from >= 5 }
            val parts = RoadRibbon.lanes(start, align.total, busy, routeColor).map { it to align.line(it.from, it.to) }
            // El asfalto son los mismos puntos del carril: no se pueden separar
            Triple(Feature.fromGeometry((past + parts.flatMap { it.second }).shape()), parts.map { (l, p) -> Feature.fromGeometry(p.shape()).also { it.addStringProperty("k", l.color) } },
                RoadRibbon.arrows(align, from).map { a -> Feature.fromGeometry(Point.fromLngLat(a.lng, a.lat)).also { it.addNumberProperty("a", a.heading) } })
        }.getOrNull() } ?: return@LaunchedEffect
        if (style !== st) return@LaunchedEffect
        st.data("via", FeatureCollection.fromFeature(road)); st.data("carril", FeatureCollection.fromFeatures(lanes)); st.data("flechas", FeatureCollection.fromFeatures(arrows))
    }
    // Letreros en el camino: trancones y lluvia
    val art = remember { SignArt(ctx) { ctx.assets.open("mapa/$it") } }
    val geo = remember(route) { route?.takeIf { it.points.size >= 2 }?.let { RouteGeometry(it.points, emptyList()) } }
    LaunchedEffect(style, geo, rain, ((progress?.along ?: 0.0) / 20).toInt()) {
        val st = style ?: return@LaunchedEffect
        val g = geo; val r = route
        if (g == null || r == null) { st.data("avisos", nothing); return@LaunchedEffect }
        val along = progress?.along ?: 0.0
        val signs = withContext(Dispatchers.Default) { runCatching { com.yeison.joylauncher.data.RoadSigns.traffic(g, r.traffic, along) + listOfNotNull(com.yeison.joylauncher.data.RoadSigns.rain(g, rain, along)) }.getOrDefault(emptyList()) }
        runCatching {
            signs.forEach { if (st.getImage(it.key) == null) st.addImage(it.key, art.draw(it)) }
            st.data("avisos", FeatureCollection.fromFeatures(signs.map { s -> Feature.fromGeometry(Point.fromLngLat(s.at.longitude, s.at.latitude)).also { it.addStringProperty("i", s.key) } }))
        }
    }
    // Semáforos, policías acostados y cámaras: se clavan una vez y el mapa los muestra de cerca
    LaunchedEffect(style, marks) {
        val st = style ?: return@LaunchedEffect
        if (marks.isEmpty()) return@LaunchedEffect
        val all = withContext(Dispatchers.Default) { FeatureCollection.fromFeatures(marks.map { m -> Feature.fromGeometry(Point.fromLngLat(m.lng, m.lat)).also { it.addStringProperty("i", "via-" + m.kind.code) } }) }
        runCatching { MarkArt.all(ctx.resources.displayMetrics.density).forEach { (k, pic) -> if (st.getImage(k) == null) st.addImage(k, pic) }; st.data("senales", all) }
    }
    LaunchedEffect(style, destination) {
        style?.data("destino", destination?.let { FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(it.latLng.longitude, it.latLng.latitude))) } ?: nothing)
    }
    // Lugares cercanos: se marcan con su número y la cámara los encuadra todos
    LaunchedEffect(style, picks, destination == null) {
        val st = style ?: return@LaunchedEffect
        st.data("lugares", FeatureCollection.fromFeatures(picks.mapIndexed { i, p -> Feature.fromGeometry(Point.fromLngLat(p.longitude, p.latitude)).also { it.addStringProperty("n", "${i + 1}") } }))
        val m = map
        // Solo si todavía no has escogido: con la ruta ya puesta, el mapa se queda siguiéndote en 3D
        if (picks.isNotEmpty() && destination == null && !follow && m != null) runCatching {
            val d = ctx.resources.displayMetrics.density
            val all = LatLngBounds.Builder()
            (picks + listOfNotNull(location?.let { LatLng(it.latitude, it.longitude) })).forEach {
                all.include(MapLatLng(it.latitude - 0.0008, it.longitude - 0.0008)); all.include(MapLatLng(it.latitude + 0.0008, it.longitude + 0.0008))
            }
            m.moveCamera(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, 0.0))
            val pad = intArrayOf((60 * d).toInt() + coveredLeft, (90 * d).toInt(), ((if (coveredLeft > 0) 60 else 340) * d).toInt(), (110 * d).toInt())
            m.getCameraForLatLngBounds(all.build(), pad, 0.0, 0.0)?.let { cam ->
                m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(cam).zoom(minOf(cam.zoom, 16.5)).build()), 700)
            }
        }
    }

    // Calles del mapa a la memoria, en su propio ciclo (parqueado no llegan ubicaciones nuevas)
    var roadsReady by remember { mutableStateOf(RoadMatcher.roadCount > 0) }
    val curLoc = rememberUpdatedState(location)
    val curProgress = rememberUpdatedState(progress)
    val curAlign = rememberUpdatedState(align)
    LaunchedEffect(map, style) {
        val m = map ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        var policy = RoadQueryPolicy()
        val along = LinkedHashMap<String, Road>()      // calles por donde pasa la ruta
        var kept = false
        var fresh: RouteAlign? = null; var tries = 0; var triedAt = 0L
        while (true) {
            val l = curLoc.value; val pr = curProgress.value
            val now = SystemClock.elapsedRealtime()
            val onRoute = pr != null && pr.offRouteMeters <= 25
            // Ruta recién puesta: se calca ya mismo, aunque estés parqueado, y se repite mientras el mapa termina de cargar
            if (curAlign.value !== fresh) { fresh = curAlign.value; tries = 0; triedAt = 0L; along.clear() }
            if (fresh != null && onRoute && tries < 5 && now - triedAt > 1200) { tries++; triedAt = now; policy = RoadQueryPolicy() }
            if (l != null && policy.shouldQuery(now, l.latitude, l.longitude, RoadMatcher.roadCount, onRoute)) {
                policy.queried(now, l.latitude, l.longitude)
                val lines = runCatching { roadsAround(m, l.latitude, l.longitude, if (onRoute) curAlign.value?.let { it.ahead(it.metersOf(pr!!) ?: 0.0) }.orEmpty() else emptyList(), view.width, view.height) }.getOrDefault(emptyList())
                if (TripLog.on) { TripLog.add("Q", lines.size, onRoute, RoadMatcher.roadCount, m.cameraPosition.zoom); lines.forEach { TripLog.street(it.key, it.pts, it.oneWay) } }
                if (lines.isNotEmpty()) {
                    withContext(Dispatchers.Default) { runCatching { RoadMatcher.addLines(lines.map { it.pts }, l.latitude, l.longitude, lines.indices.filterTo(HashSet()) { lines[it].oneWay }) } }
                    roadsReady = true
                    if (!kept) { kept = true; prefs.saveSpot(l.latitude, l.longitude) }
                }
                val al = curAlign.value
                if (al != null && onRoute) {
                    lines.forEach { along.remove(it.key); along[it.key] = it }
                    while (along.size > 500) along.remove(along.keys.first())
                    val roads = along.values.toList()
                    val moved = withContext(Dispatchers.Default) {
                        runCatching { al.update(curProgress.value?.let { al.metersOf(it) } ?: 0.0, com.yeison.joylauncher.data.RoadGraph(roads.map { it.pts }, l.latitude, l.longitude, roads.indices.filterTo(HashSet()) { roads[it].oneWay })) }.getOrDefault(false)
                    }
                    if (moved) alignTick++
                }
            }
            delay(500)
        }
    }
    // Un rato después de abrir, guarda tu zona para cuando no haya señal (una sola vez)
    LaunchedEffect(style != null, location != null) {
        if (style == null || location == null) return@LaunchedEffect
        delay(45_000)
        // Lo primero es Quindío y Risaralda. Si no hay internet, o se cae, vuelve a probar más tarde
        while (true) {
            val at = curLoc.value
            if (at != null && !OfflineMaps.inPlaces(at.latitude, at.longitude)) runCatching { OfflineMaps.keepZone(ctx, LatLng(at.latitude, at.longitude)) }
            else if (at != null && OfflineMaps.wantsPlaces(ctx)) runCatching { OfflineMaps.keepPlaces(ctx) }
            delay(600_000)
        }
    }

    // A dónde debe ir el carro con cada lectura del GPS
    val arrow = remember { ArrowMotion() }
    val routeLock = remember { RouteLock() }
    LaunchedEffect(location, progress?.snapped, progressAt, is3D, roadsReady, baseZoom, alignTick) {
        val l = location ?: return@LaunchedEffect
        // Llegó una lectura nueva pero el avance en la ruta todavía es el de la anterior: ya viene en camino.
        if (progress != null && progressAt != l.elapsedRealtimeNanos) return@LaunchedEffect
        val now = SystemClock.elapsedRealtime()
        val moving = l.hasSpeed() && l.speed > 1.5f
        val plan = arrow.plan(l.elapsedRealtimeNanos / 1_000_000L, now, if (l.hasSpeed()) l.speed else 0f)
        val onRoute = routeLock.onRoute(progress)
        val kmh = if (l.hasSpeed()) l.speed * 3.6f else 0f
        val zoom = if (!is3D) FLAT_ZOOM else (baseZoom - when { kmh > 90 -> 1.1f; kmh > 60 -> 0.6f; kmh > 40 -> 0.25f; else -> 0f }).toDouble()
        // Con ruta: siempre sobre la línea, avanzando por ella metro a metro
        if (onRoute && progress != null && align != null) {
            // Si el avance todavía es el de la ruta anterior, se espera el nuevo, que ya viene
            val here = align.metersOf(progress)
            here?.let { motion.follow(now, align, (it + plan.meters).coerceAtMost(align.total), zoom, plan.durationMs) }
            TripLog.fix("L", l); TripLog.add("D", "ruta", progress.snapped.latitude, progress.snapped.longitude, progress.bearing, plan.meters, plan.durationMs, here, progress.along, progress.offRouteMeters, progress.doubtful)
            return@LaunchedEffect
        }
        val cur = if (motion.ready) motion.car(now).heading else 0.0
        val heading: Double
        val spot: LatLng
        val onStreet: Boolean
        run {
            val m = RoadMatcher.read(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 20f,
                if (l.hasSpeed()) l.speed else 0f, if (moving && l.hasBearing()) l.bearing else null, l.elapsedRealtimeNanos / 1_000_000L)
            onStreet = m != null
            val next = if (m != null && moving) RoadMatcher.ahead(plan.meters) else null
            when {
                next != null -> { spot = next.first; heading = next.second }
                m != null -> { spot = m.first; heading = if (moving) m.second else cur }
                else -> {
                    heading = if (moving && l.hasBearing()) l.bearing.toDouble() else cur
                    val here = LatLng(l.latitude, l.longitude)
                    spot = if (moving && l.hasBearing()) ArrowMotion.straight(here, heading, plan.meters) else here
                }
            }
        }
        val at = arrow.noReverse(spot, heading)
        // De una lectura a la otra también se va por la calle, volteando en las esquinas
        val path = if (onStreet && motion.ready) motion.car(now).let { c -> RoadMatcher.way(LatLng(c.lat, c.lng), c.heading, at, heading) } else null
        motion.go(now, CarPose(at.latitude, at.longitude, heading), zoom, plan.durationMs, path, onStreet)
        TripLog.fix("L", l); TripLog.add("D", if (onStreet) "calle" else "suelto", at.latitude, at.longitude, heading, plan.meters, plan.durationMs, RoadMatcher.roadCount, path?.size, progress?.left)
    }

    // Un solo reloj para el carro y la cámara
    val following = rememberUpdatedState(follow)
    val three = rememberUpdatedState(is3D)
    val covered = rememberUpdatedState(coveredLeft)
    val size = rememberUpdatedState(carScale)
    LaunchedEffect(follow, picks, route) { if (follow) finger[0] = false }
    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        var catching: CamCatch? = null
        var last: Cam? = null
        var wasFollowing = false
        var wasTilt = 0.0; var was3D = three.value; var wasLeft = -1; var wasH = -1
        var drawnAt = 0L; var loggedAt = 0L
        while (true) {
            withFrameMillis { }
            val now = SystemClock.elapsedRealtime()
            if (now - drawnAt < 30) continue
            drawnAt = now
            val w = view.width; val h = view.height
            if (!motion.ready || w == 0 || h == 0) continue
            val pose = motion.car(now)
            if (TripLog.on && now - loggedAt >= 250) { loggedAt = now; TripLog.add("C", pose.lat, pose.lng, pose.heading, following.value) }
            val left = covered.value; val d3 = three.value
            val go = following.value && !finger[0]
            var x = 0f; var y = 0f; var locked = false
            var bearing = 0.0
            runCatching {
                if (go) {
                    val goal = Cam(pose.lat, pose.lng, motion.zoom(now), if (d3) load.tilt(TILT) else 0.0, if (d3) motion.viewBearing(now) else 0.0,
                        left.toDouble(), if (d3) h * TOP else 0.0, if (d3) h * BOTTOM else 0.0)
                    // Seguro: si te estamos siguiendo y el mapa aparece en otra parte o de lejos, se vuelve a ti
                    val real = m.cameraPosition
                    val lost = catching == null && last?.let { l -> real.target?.let { l.lost(it.latitude, it.longitude, real.zoom) } } == true
                    if (last != null && (lost || !wasFollowing || was3D != d3 || wasTilt != goal.tilt || wasLeft != left || wasH != h)) {
                        val c = m.cameraPosition; val p = c.padding
                        catching = c.target?.let { CamCatch(Cam(it.latitude, it.longitude, c.zoom, c.tilt, c.bearing, p?.getOrNull(0) ?: 0.0, p?.getOrNull(1) ?: 0.0, p?.getOrNull(3) ?: 0.0), now) }
                    }
                    if (catching?.done(now) == true) catching = null
                    val cam = catching?.mix(goal, now) ?: goal
                    if (last?.near(cam) != true || !wasFollowing || lost) {
                        m.moveCamera(org.maplibre.android.maps.JoyTilt.to(cam.lat, cam.lng, cam.zoom, cam.tilt, cam.bearing, doubleArrayOf(cam.left, cam.top, 0.0, cam.bottom)))
                        last = cam
                    }
                    was3D = d3; wasTilt = goal.tilt; wasLeft = left; wasH = h
                    bearing = cam.bearing; locked = catching == null
                    if (locked) { x = ((cam.left + w) / 2).toFloat(); y = ((cam.top + h - cam.bottom) / 2).toFloat() }
                } else bearing = m.cameraPosition.bearing
                wasFollowing = go
                if (!locked) m.projection.toScreenLocation(MapLatLng(pose.lat, pose.lng)).let { x = it.x; y = it.y }
                val flat = m.cameraPosition.tilt < 25       // visto desde arriba el carro va pequeño, para no tapar las calles
                val unit = h / 600f * CarSize.of(size.value, !flat) / 18f
                car.creditsLeft = 14f * ctx.resources.displayMetrics.density + left
                car.place(x, y, pose.heading, bearing, flat, unit)
            }
        }
    }
    CarLights(car, location, speedKmh)
}

/** Farolas de noche y luz roja al frenar. */
@Composable
private fun CarLights(car: CarView, location: Location?, speedKmh: Int) {
    val loc = rememberUpdatedState(location)
    val kmh = rememberUpdatedState(speedKmh)
    LaunchedEffect(Unit) {
        if (!Features.LIGHTS) return@LaunchedEffect
        val brake = BrakeSense()
        var night = false; var checkedAt = 0L; var sampledAt = 0L; var braking = false
        while (true) {
            val now = SystemClock.elapsedRealtime(); val l = loc.value
            if (l != null && (checkedAt == 0L || now - checkedAt > 60_000)) { checkedAt = now; night = Sun.lampsOn(System.currentTimeMillis(), l.latitude, l.longitude) }
            if (now - sampledAt >= 250) { sampledAt = now; braking = brake.update(now, kmh.value, l?.provider != LocationHub.GUESSED && l?.provider != LocationHub.BLIND) }
            fun near(was: Float, on: Boolean, step: Float) = if (on) minOf(1f, was + step) else maxOf(0f, was - step)
            val a = near(car.lamps, night, 0.12f); val b = near(car.brake, braking, 0.34f)
            val changing = a != car.lamps || b != car.brake
            car.lamps = a; car.brake = b
            delay(if (changing) 50 else 250)
        }
    }
}

/** Inclinación del mapa en 3D, en grados. (Solo las pruebas la cambian.) */
internal var TILT = 62.0
private const val TOP = 0.46
private const val BOTTOM = 0.04
private const val FLAT_ZOOM = 16.6

/** Último sitio conocido: el mapa abre ahí de una, sin pasar por el mundo entero. */
private fun Prefs.lastSpot(): MapLatLng = spot?.split(",")?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { MapLatLng(it[0], it[1]) } ?: MapLatLng(4.5350, -75.6757)
private fun Prefs.saveSpot(lat: Double, lng: Double) { spot = "%.4f,%.4f".format(java.util.Locale.US, lat, lng) }
