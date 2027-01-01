package com.yeison.joylauncher.ui

import android.Manifest
import android.media.AudioManager
import android.media.ToneGenerator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.yeison.joylauncher.BuildConfig
import com.yeison.joylauncher.data.AppInfo
import com.yeison.joylauncher.data.Apps
import com.yeison.joylauncher.data.LocationHub
import com.yeison.joylauncher.data.Nav
import com.yeison.joylauncher.data.Progress
import com.yeison.joylauncher.data.RouteGeometry
import com.yeison.joylauncher.data.Voice
import com.yeison.joylauncher.data.Spotify
import com.yeison.joylauncher.data.Groq
import com.yeison.joylauncher.data.CrashLog
import com.yeison.joylauncher.data.Departure
import com.yeison.joylauncher.data.Greeting
import com.yeison.joylauncher.data.MusicDuck
import com.yeison.joylauncher.data.StartRule
import com.yeison.joylauncher.data.MicTest
import com.yeison.joylauncher.data.WakeWord
import com.yeison.joylauncher.data.Actions
import com.yeison.joylauncher.data.Prefs
import com.yeison.joylauncher.data.Messages
import com.yeison.joylauncher.data.Favorites
import com.yeison.joylauncher.data.SpeedLimit
import com.yeison.joylauncher.data.RoadSnap
import com.yeison.joylauncher.data.OfflineMaps
import com.yeison.joylauncher.data.Updater
import com.yeison.joylauncher.data.Listener
import com.yeison.joylauncher.data.Command
import com.yeison.joylauncher.data.CommandParser
import com.yeison.joylauncher.data.Place
import com.yeison.joylauncher.data.PlaceChoice
import com.yeison.joylauncher.data.RouteInfo
import com.yeison.joylauncher.data.Suggestion
import com.yeison.joylauncher.data.Street
import com.yeison.joylauncher.data.Weather
import com.yeison.joylauncher.data.WeatherApi
import com.yeison.joylauncher.media.MediaHub
import com.yeison.joylauncher.media.NowPlaying
import kotlinx.coroutines.Dispatchers
import com.yeison.joylauncher.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Pill = RoundedCornerShape(50)

@Composable
fun HomeScreen(media: MediaHub, location: LocationHub, fresh: Boolean = false) {
    val context = LocalContext.current
    var showDrawer by remember { mutableStateOf(false) }
    var is3D by remember { mutableStateOf(true) }
    var follow by remember { mutableStateOf(true) }
    val showMusic = true
    /** Pantalla dividida: la música a la izquierda y el mapa a la derecha. */
    var musicSplit by remember { mutableStateOf(false) }
    var mapAsked by remember { mutableIntStateOf(0) }   // dijiste "mapa"
    var showSearch by remember { mutableStateOf(false) }
    var googleMisses by remember { mutableStateOf(0) }
    var buildings3D by remember { mutableStateOf(Prefs(context).buildings3D) }
    val freeMap = remember { com.yeison.joylauncher.data.FreeMap.available(context) }
    var trafficAll by remember { mutableStateOf(Prefs(context).trafficAll) }
    var errorDetail by remember { mutableStateOf<String?>(null) }
    // IA: lugares cercanos encontrados y respuesta larga para mostrar
    var nearbyPlaces by remember { mutableStateOf<List<Place>?>(null) }
    var nearbyTitle by remember { mutableStateOf("") }
    /** Sitio lejísimos que se está confirmando antes de poner la ruta. */
    var farAsk by remember { mutableStateOf<Place?>(null) }
    var aiAnswer by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(aiAnswer) { if (aiAnswer != null) { delay(15_000); aiAnswer = null } }
    LaunchedEffect(nearbyPlaces) { if (nearbyPlaces != null) { delay(90_000); follow = true; nearbyPlaces = null } }
    var showSettings by remember { mutableStateOf(false) }
    var destination by remember { mutableStateOf<Place?>(null) }
    // Si moviste el mapa con el dedo, a los 10 s vuelve a seguirte (como los navegadores). Escogiendo un sitio, espera
    LaunchedEffect(follow, nearbyPlaces == null, destination == null) { if (!follow && (nearbyPlaces == null || destination != null)) { delay(10_000); follow = true } }
    var arrived by remember { mutableStateOf<Arrival?>(null) }
    // Lugar por guardar (y si vino de dejar presionado el mapa)
    var saveDraft by remember { mutableStateOf<Pair<Place, Boolean>?>(null) }
    var tripStartAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(destination) { if (destination != null) tripStartAt = System.currentTimeMillis() }
    var route by remember { mutableStateOf<RouteInfo?>(null) }
    var routeError by remember { mutableStateOf<String?>(null) }
    var lastCrash by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { lastCrash = CrashLog.takeLast(context); com.yeison.joylauncher.data.TripLog.resume(context) }
    var sendTrip by remember { mutableStateOf(false) }
    // Si algo falla en una orden, se muestra el error en vez de cerrarse la app
    var scopeError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope {
        kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
            android.util.Log.e("JoyLauncher", "Error en una orden", e)
            scopeError = CrashLog.describe(e)
        }
    }

    // Se da cuenta de cuándo prendes el carro. Se decide antes de dibujar: la intro sale de primera y no el mapa
    val power = remember { com.yeison.joylauncher.data.PowerWatch(context) }
    var welcome by remember { mutableStateOf<Greeting.Moment?>(if (power.opening(fresh)) Greeting.now() else null) }
    // Cada prendida es una intro nueva, desde el principio (aunque la anterior siguiera puesta al apagar)
    var introRun by remember { mutableStateOf(0) }
    var introFor by remember { mutableStateOf(power.started.value) }
    // El mapa se carga cuando la animación ya terminó: así ni se ve antes ni la traba
    var mapOn by remember { mutableStateOf(welcome == null) }
    LaunchedEffect(Unit) {
        if (mapOn) return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(12_000) { androidx.compose.runtime.snapshotFlow { welcome }.first { it == null } }
        mapOn = true
    }

    var permsTick by remember { mutableStateOf(0) }
    // ---- Permiso de ubicación ----
    var hasLocation by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasLocation) location.restart()
        permsTick++
    }
    LaunchedEffect(Unit) {
        // Ubicación y micrófono en una sola pregunta (si se piden a la vez por separado, Android cancela una)
        val need = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.RECORD_AUDIO)
            .filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { welcome }.first { it == null }   // la pregunta no tapa la intro
        permLauncher.launch(need.toTypedArray())
    }

    var appResumed by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { power.start(); onDispose { power.stop() } }
    // ---- Revisar acceso a música al volver a la app ----
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                power.touch()
                // Volvió a prender con Joy abierto: la intro tapa el mapa de una vez
                if (power.started.value != 0L && destination == null && location.speedKmh.value <= 15) { welcome = Greeting.now(); if (introFor != power.started.value) { introFor = power.started.value; introRun++ } }
                media.checkAccess(); appResumed = true; permsTick++
                hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            }
            if (e == Lifecycle.Event.ON_PAUSE) appResumed = false
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Es el launcher: atrás cierra el cajón de apps y nunca cierra la pantalla principal
    BackHandler { if (showDrawer || showSearch) { showDrawer = false; showSearch = false } else musicSplit = false }

    val loc by location.location.collectAsState()
    val speed by location.speedKmh.collectAsState()

    // ---- Reloj ----
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(60_000 - System.currentTimeMillis() % 60_000 + 50)
        }
    }

    // ---- Clima (cada 15 min) ----
    var weather by remember { mutableStateOf<Weather?>(null) }
    val hasFix = loc != null
    LaunchedEffect(hasFix) {
        while (true) {
            val l = location.location.value
            if (l != null) WeatherApi.fetch(l.latitude, l.longitude)?.let { weather = it }
            delay(if (weather == null) 30_000 else 15 * 60_000L)
        }
    }

    // ---- Calle actual (cada 10 s) ----
    var street by remember { mutableStateOf<String?>(null) }
    var heading by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hasFix) {
        while (true) {
            val l = location.location.value
            if (l != null) {
                Street.nameAt(context, l.latitude, l.longitude)?.let { street = it }
                if (l.hasBearing() && l.hasSpeed() && l.speed > 2f) heading = Street.direction(l.bearing)
            }
            delay(10_000)
        }
    }

    // ---- Ruta: se recalcula cada 2 min con el tráfico, o al salirte ----
    var rerouteTick by remember { mutableIntStateOf(0) }
    // Tráfico: ruta más rápida ofrecida y avisos por voz (se dicen más abajo, cuando la voz está lista)
    var fasterAlt by remember { mutableStateOf<RouteInfo?>(null) }
    // ¿Vas sobre la ruta con GPS bueno? Ahí queda tu punto exacto en ella
    var onRouteAt by remember { mutableStateOf<Progress?>(null) }
    var handledReroute by remember { mutableIntStateOf(0) }
    var trafficSay by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(destination, rerouteTick) {
        val dest = destination ?: run { route = null; routeError = null; fasterAlt = null; return@LaunchedEffect }
        routeError = null
        var lastEta = 0L
        val leaving = rerouteTick != handledReroute   // se recalcula porque te saliste (no es un destino nuevo)
        handledReroute = rerouteTick
        var firstCalc = true   // la primera vez (o al recalcular porque te saliste) se usa la mejor ruta
        while (true) {
            var l = location.location.value
            if (firstCalc) {
                // Espera (máx. 8 s) una ubicación fresca y precisa: antes la ruta podía salir desde
                // donde estuviste la última vez y dibujarse para otro lado
                // (Parqueado la flecha no se mueve pero el GPS sí está vivo: ahí no se espera nada)
                var waited = 0
                while (!(l != null && location.hasLiveFix()) && waited < 8) { routeError = "Buscando tu ubicación exacta…"; delay(500); waited++; l = location.location.value }
            }
            var ok = false
            val on = onRouteAt
            // Tráfico al día solo si vas bien ubicado en tu ruta: con el GPS perdido la ruta saldría de otra calle
            if (!firstCalc && on == null) { delay(5_000); continue }
            if (l == null) {
                routeError = "Esperando tu ubicación…"
            } else {
                val list = runCatching { if (!firstCalc && on != null) com.yeison.joylauncher.data.OfflineTrip.routes(context, on.snapped, dest.latLng, heading = on.bearing, saved = false)
                    // Sale de la calle donde va el carro, no del GPS crudo: corrido 40 m, la ruta nueva arrancaba en otra calle
                    else com.yeison.joylauncher.data.RoadMatcher.now()?.let { (p, h) -> com.yeison.joylauncher.data.OfflineTrip.routes(context, p, dest.latLng, heading = if (l.hasSpeed() && l.speed > 2f) h.toFloat() else null) } ?: com.yeison.joylauncher.data.OfflineTrip.routes(context, LatLng(l.latitude, l.longitude), dest.latLng,
                        heading = if (l.hasSpeed() && l.speed > 3f && l.hasBearing() && (!l.hasAccuracy() || l.accuracy <= 20f)) l.bearing else null) }.getOrDefault(emptyList())
                val cur = route
                // Mientras vas bien NO se cambia el camino: solo se actualiza el tráfico de TU misma ruta.
                // Otra ruta solo si te sales, o si tú dices "cámbiala".
                // Mientras respondía el internet volviste a tu ruta: se queda la que traías
                val back = leaving && firstCalc && cur != null && onRouteAt != null
                val r = if (back) cur else withContext(kotlinx.coroutines.Dispatchers.Default) { com.yeison.joylauncher.data.RoutePlan.choose(list, if (firstCalc && !leaving) null else cur, mustReplace = firstCalc) }
                if (r != null) {
                    if (r !== cur) route = r
                    routeError = null; ok = true; firstCalc = false
                    val now = System.currentTimeMillis()
                    val eta = now + r.seconds * 1000L
                    // ¿El tráfico empeoró desde el último cálculo? (más de 4 min de demora)
                    if (r.offline) lastEta = 0L      // guardada aquí: no sabe de tráfico, no se compara
                    if (lastEta > 0 && eta - lastEta > 240_000) {
                        val extra = ((eta - lastEta) / 60_000).toInt()
                        trafficSay = "Hay más tráfico adelante. Llegarías unos $extra minutos más tarde."
                    }
                    if (!r.offline) lastEta = eta
                    // ¿Hay otra ruta al menos 4 minutos más rápida?
                    val alt = withContext(kotlinx.coroutines.Dispatchers.Default) { list.filter { !com.yeison.joylauncher.data.RoutePlan.samePath(it, r) }.minByOrNull { it.seconds } }
                    val saved = alt?.let { (r.seconds - it.seconds) / 60 } ?: 0
                    if (alt != null && !r.offline && saved >= 4 && r.meters > 1500) {
                        if (fasterAlt == null) trafficSay = "Encontré una ruta $saved minutos más rápida. Di: Oye Joy, cámbiala."
                        fasterAlt = alt
                    } else fasterAlt = null
                } else routeError = if (com.yeison.joylauncher.data.OfflineTrip.online(context)) "No se pudo calcular la ruta. Reintentando…" else "Sin internet, y ese sitio queda por fuera del mapa guardado"
            }
            // Si falló, reintenta en 5 s. Si salió bien: en carretera cada 5 min, en ciudad cada 2 min.
            delay(if (!ok) 5_000 else if (location.speedKmh.value > 60) 300_000 else 120_000)
        }
    }

    // ---- Guía giro a giro ----
    val prefs = remember { Prefs(context) }
    remember { SkinState.dayMap = isDay(prefs); 0 }      // para que no arranque de un color y cambie
    val voice = remember { Voice(context, prefs) }
    LaunchedEffect(trafficSay) { trafficSay?.let { MusicDuck.duck(context, 6000); voice.say(it); delay(1500); trafficSay = null } }

    var railApps by remember { mutableStateOf(prefs.railApps) }
    fun saveRail(list: List<String>) { railApps = list; prefs.railApps = list }
    DisposableEffect(Unit) { onDispose { voice.shutdown() } }
    var voiceOn by remember { mutableStateOf(true) }
    voice.enabled = voiceOn
    // La voz natural: se baja sola una vez (sin estorbarle al arranque) y se prende apenas esté
    val voicePack by com.yeison.joylauncher.data.VoicePack.state.collectAsState()
    LaunchedEffect(Unit) { if (!com.yeison.joylauncher.data.VoicePack.ready(context)) delay(40_000); com.yeison.joylauncher.data.VoicePack.ensure(context) }
    LaunchedEffect(voicePack.ready) { if (voicePack.ready) voice.natural() }
    val geo = remember(route) { route?.let { RouteGeometry(it.points, it.steps) } }
    var progress by remember { mutableStateOf<Progress?>(null) }
    var progressAt by remember { mutableLongStateOf(0L) }
    // Los próximos giros se le van preparando a la voz natural, para que los diga sin demora
    LaunchedEffect(route, progress?.nextStep, voicePack.ready) {
        val s = route?.steps ?: return@LaunchedEffect; val n = (progress?.nextStep ?: 0).takeIf { it >= 0 } ?: return@LaunchedEffect
        voice.prepare(s.drop(n).take(3).map { it.instruction }, first = true)
    }
    val tracker = remember(geo) { geo?.let { com.yeison.joylauncher.data.RouteTracker(it) } }
    // Lo ya dicho dura todo el viaje: antes, al refrescar el tráfico cada 2 min, volvía a decir "Ruta lista" y los giros
    val spoken = remember(destination) { mutableSetOf<String>() }
    var lastReroute by remember { mutableLongStateOf(0L) }
    // Ruta nueva o refrescada: se busca de nuevo el tramo, pero sin soltar la flecha (antes saltaba a otra calle)
    LaunchedEffect(route) { onRouteAt = null; if (route == null) progress = null }
    // Total del viaje: se fija con la primera ruta y NO se reinicia cuando la ruta se recalcula en camino
    var tripTotal by remember(destination) { mutableStateOf(0.0) }
    LaunchedEffect(route) { route?.let { r -> if (r.meters > tripTotal) tripTotal = r.meters.toDouble() } }
    // Sin ruta: el carro se pega a la calle más cercana (el GPS solo lo ponía encima de las casas)
    var roadPos by remember { mutableStateOf<LatLng?>(null) }
    LaunchedEffect(loc, route) {
        val l = loc
        // Ahora el mapa pega la flecha con sus propias calles (RoadMatcher); ya no se consulta internet
        roadPos = null
    }
    LaunchedEffect(loc, geo) {
        val g = geo ?: run { progress = null; com.yeison.joylauncher.data.RoadMatcher.follow(null); return@LaunchedEffect }
        val l = loc ?: return@LaunchedEffect
        val r = route ?: return@LaunchedEffect
        val hd = if (l.hasSpeed() && l.speed > 2f && l.hasBearing()) l.bearing else null
        val at = l.elapsedRealtimeNanos / 1_000_000L
        com.yeison.joylauncher.data.RoadMatcher.follow(g, progress?.along?.takeIf { it <= g.total } ?: 0.0)
        // Primero, en qué calle vas (el GPS de la pantalla se corre hasta 80 m); después, si esa calle es la de la ruta
        val road = com.yeison.joylauncher.data.RoadMatcher.read(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 20f, if (l.hasSpeed()) l.speed else 0f,
            if (l.hasSpeed() && l.speed > 1.5f && l.hasBearing()) l.bearing else null, at)
        val tr = (if (road != null) tracker?.update(road.first, road.second.toFloat(), 5f, at, if (l.hasSpeed()) l.speed else null, street = true) else tracker?.update(LatLng(l.latitude, l.longitude), hd, if (l.hasAccuracy()) l.accuracy else null,
            l.elapsedRealtimeNanos / 1_000_000L, if (l.hasSpeed()) l.speed else null,
            blind = l.provider == com.yeison.joylauncher.data.LocationHub.BLIND)) ?: return@LaunchedEffect
        val pr = tr.progress
        onRouteAt = if (!pr.doubtful && pr.offRouteMeters < 35) pr else null
        progressAt = l.elapsedRealtimeNanos
        progress = pr
        // Trancón adelante en la ruta: aviso una vez por tramo, entre 150 m y 1,2 km antes
        for (sp in r.traffic) {
            if (sp.speed != "TRAFFIC_JAM" || sp.startIdx <= pr.segIndex) continue
            val d = g.alongAt(sp.startIdx) - g.alongAt(pr.segIndex)
            if (d > 1200) break
            if (d >= 150 && spoken.add(r.points.getOrNull(sp.startIdx).let { "jam-%.3f,%.3f".format(it?.latitude ?: 0.0, it?.longitude ?: 0.0) })) {
                voice.say("Ojo, trancón adelante en " + (if (d >= 1000) "un kilómetro" else "${((d / 50).toInt() * 50)} metros"))
            }
            break
        }

        // Llegada
        if (pr.remainingMeters < 30 && !pr.doubtful && pr.offRouteMeters < 60) {
            if (spoken.add("arrive")) {
                val d = destination
                val mins = ((System.currentTimeMillis() - tripStartAt) / 60_000L).toInt().coerceAtLeast(1)
                arrived = Arrival(d?.name ?: "tu destino", mins, tripTotal)
                voice.say(listOf("Llegaste a ${d?.name ?: "tu destino"}. Buen viaje.", "Destino alcanzado. Excelente manejo.", "Llegamos. Viaje completado.").random())
                destination = null; route = null; progress = null
            }
            return@LaunchedEffect
        }
        // Fuera de la ruta: recalcular
        // Solo con buena señal y varias lecturas seguidas lejos de la ruta (un salto del GPS no cuenta)
        if (tr.leftRoute && System.currentTimeMillis() - lastReroute > 12_000) {
            tracker?.rerouted(); com.yeison.joylauncher.data.TripLog.add("E", "recalcula")
            lastReroute = System.currentTimeMillis()
            voice.say("Recalculando ruta")
            rerouteTick++
            return@LaunchedEffect
        }
        // Avisos de voz
        if (spoken.add("start")) {
            val first = r.steps.getOrNull(pr.nextStep)
            voice.say(
                "Ruta lista. " + (r.seconds + 59) / 60 + " minutos. " +
                    (first?.let { "En " + RouteGeometry.formatDistance(pr.metersToNext).replace("km", "kilómetros").replace(" m", " metros") + ", " + it.instruction } ?: "")
            )
        } else if (pr.nextStep >= 0) {
            val st = r.steps[pr.nextStep]
            val d = pr.metersToNext
            val key = com.yeison.joylauncher.data.RoutePlan.stepKey(st)
            when {
                d < 40 && spoken.add("$key-now") -> voice.say(st.instruction)
                d in 40.0..200.0 && spoken.add("$key-near") ->
                    voice.say("En " + ((d / 10).toInt() * 10) + " metros, " + st.instruction)
                d in 400.0..700.0 && spoken.add("$key-far") ->
                    voice.say("En " + ((d / 100).toInt() * 100) + " metros, " + st.instruction)
            }
        }
    }

    // ---- Asistente de voz propio ----
    val listener = remember { Listener(context) }
    DisposableEffect(Unit) { onDispose { listener.stop() } }
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var assistantMsg by remember { mutableStateOf<String?>(null) }
    // Mensajes (WhatsApp/Telegram): tarjeta en pantalla y respuesta por voz
    var msgCard by remember { mutableStateOf<Messages.Msg?>(null) }
    var pendingReply by remember { mutableStateOf<Messages.Msg?>(null) }
    var askReplyTick by remember { mutableStateOf(0) }
    LaunchedEffect(listening) { if (listening) voice.hold() }
    // Límite de velocidad de la calle actual
    var speedLimit by remember { mutableStateOf<Int?>(null) }
    var roadNotice by remember { mutableStateOf<com.yeison.joylauncher.data.RoadNotice?>(null) }
    var roadMarks by remember { mutableStateOf<List<com.yeison.joylauncher.data.RoadMark>>(emptyList()) }
    var cameraTick by remember { mutableIntStateOf(0) }      // marcaste o quitaste una cámara

    fun reply(es: String) {
        val en = CommandParser.english
        val text = if (en) toEnglish(es) else es
        assistantMsg = text
        // Antes de hablar, el volumen vuelve a la normalidad (si no, la respuesta salía casi muda)
        MusicDuck.release()
        voice.say(text, en, always = true)
        scope.launch { delay(5000); if (assistantMsg == text) assistantMsg = null }
    }

    // ---- IA (Groq): entiende frases libres ----
    fun aiContext(): String {
        val sb = StringBuilder()
        sb.append("Hora: ").append(SimpleDateFormat("EEEE d 'de' MMMM, h:mm a", Locale("es", "CO")).format(Date())).append('\n')
        street?.let { sb.append("Calle actual: ").append(it).append('\n') }
        loc?.let { sb.append("Coordenadas: %.5f, %.5f".format(Locale.US, it.latitude, it.longitude)).append('\n') }
        sb.append("Velocidad: ").append(speed).append(" km/h\n")
        weather?.let { sb.append("Clima: ").append(it.tempC).append("°C, ").append(it.label).append('\n') }
        val d = destination; val r = route
        if (d != null && r != null) {
            val m = progress?.remainingMeters ?: r.meters.toDouble()
            val sec = if (r.meters > 0) (r.seconds * m / r.meters).toInt() else r.seconds
            val eta = SimpleDateFormat("h:mm a", Locale("es", "CO")).format(Date(System.currentTimeMillis() + sec * 1000L))
            sb.append("Ruta activa hacia: ").append(d.name).append(" (").append(d.address).append("). Faltan ")
                .append((sec + 59) / 60).append(" min y ").append(RouteGeometry.formatDistance(m)).append(", llegada ").append(eta).append('\n')
        } else sb.append("Sin ruta activa\n")
        val nowPlaying = media.state.value
        if (nowPlaying.title.isNotBlank()) sb.append(if (nowPlaying.isPlaying) "Sonando: " else "En pausa: ")
            .append(nowPlaying.title).append(" - ").append(nowPlaying.artist).append('\n')
        // "Cuéntame más de este pueblo": con datos revisados para que no invente
        if (com.yeison.joylauncher.data.Features.TOWNS) loc?.let { l ->
            com.yeison.joylauncher.data.Towns.near(l.latitude, l.longitude, 3000.0)?.let { t ->
                sb.append("Pueblo más cercano: ").append(t.name).append(". Datos confirmados: ").append(t.stories.joinToString(" "))
                    .append(" Si preguntan por el pueblo usa estos datos; si no sabes algo con seguridad, dilo.\n")
            }
        }
        nearbyPlaces?.let { list ->
            sb.append("Lugares mostrados en pantalla:\n")
            list.forEachIndexed { i, p -> sb.append("${i + 1}) ${p.name} — ${p.address}\n") }
        }
        return sb.toString()
    }

    fun distanceTo(p: Place): Float? {
        val l = loc ?: return null
        val out = FloatArray(1)
        android.location.Location.distanceBetween(l.latitude, l.longitude, p.latLng.latitude, p.latLng.longitude, out)
        return out[0]
    }

    fun goTo(place: Place, say: Boolean = true) {
        route = null
        destination = place
        follow = true
        nearbyPlaces = null
        // Dice también la dirección corta para que sepas que es el sitio correcto
        val where = place.address.split(",").firstOrNull()?.trim().orEmpty()
        if (say) reply("Vamos a ${place.name}" + if (where.isNotBlank() && !place.name.contains(where)) ", en $where" else "")
    }

    /** Busca lugares de un tipo cerca de tu ubicación real y los muestra en el panel. */
    suspend fun findNearby(what: String) {
        val near = loc?.let { LatLng(it.latitude, it.longitude) }
        if (near == null) { reply("Todavía no tengo tu ubicación, espera que el GPS la encuentre"); return }
        assistantMsg = "Buscando $what cerca…"
        val list = com.yeison.joylauncher.data.OfflineTrip.nearby(context, what, near)
        if (list.isEmpty()) {
            reply(if (Nav.lastError != null) "No pude buscar lugares: revisa la conexión" else "No encontré $what cerca de aquí")
            return
        }
        nearbyTitle = what.replaceFirstChar { it.uppercase() }
        follow = false
        nearbyPlaces = list
        val first = list.first()
        val dist = distanceTo(first)?.let { RouteGeometry.formatDistance(it.toDouble()) } ?: ""
        reply("Encontré ${list.size}. El más cerca es ${first.name}" + (if (dist.isNotBlank()) ", a $dist" else "") + ". ¿A cuál vamos?")
    }

    LaunchedEffect(scopeError) {
        scopeError?.let {
            assistantMsg = "Algo falló con esa orden. Toca aquí para ver el detalle"
            errorDetail = it
            listening = false
            scopeError = null
        }
    }
    // Si la ubicación quedó en "aproximada", el carro no se mueve bien: avisamos
    LaunchedEffect(permsTick, hasLocation) {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (coarse && !fine) {
            assistantMsg = "Tu ubicación está en APROXIMADA: ve a Ajustes ⚙ → GPS → Arreglar permiso"
        }
    }
    LaunchedEffect(lastCrash) { lastCrash?.let { errorDetail = "La app se cerró la vez pasada:\n$it" } }

    /** Abre la música con el mapa al lado. Si no suena nada, sigue donde la dejaste. */
    fun openMusic() {
        musicSplit = true
        if (!media.state.value.isPlaying) { if (media.hasSession()) media.play() else Spotify.resume(context) }
    }
    fun playMusic(what: String, play: suspend (() -> Unit) -> String?) {
        if (!Spotify.connected.value) { musicSplit = true; reply("Primero conecta Spotify, es una sola vez"); return }
        scope.launch {
            assistantMsg = "Buscando $what…"
            val name = play { Actions.mediaKey(context, android.view.KeyEvent.KEYCODE_MEDIA_PLAY) }
            // Si salió, no habla encima de la canción
            if (name != null) { assistantMsg = "Sonando $name"; delay(5000); if (assistantMsg == "Sonando $name") assistantMsg = null }
            else reply(Spotify.lastError ?: "No encontré $what")
        }
    }
    // Al prender el carro se despierta a Spotify por detrás, para que esté listo cuando escojas una canción
    val spotifyOn by Spotify.connected.collectAsState()
    LaunchedEffect(introRun, spotifyOn) {
        if (!spotifyOn) return@LaunchedEffect
        Spotify.hold(context); delay(90_000)
        if (!musicSplit) Spotify.release(context)      // si no vas a oír música, se le devuelve la memoria al mapa
    }
    // Volviste de conectar tu cuenta: se abre la música
    val justConnected by Spotify.justConnected.collectAsState()
    LaunchedEffect(justConnected) { if (justConnected) { Spotify.justConnected.value = false; musicSplit = true } }

    fun execute(cmd: Command) {
        when (cmd) {
            is Command.Nearby -> scope.launch { findNearby(cmd.what) }
            is Command.Navigate -> scope.launch {
                Favorites.kindOf(cmd.query)?.let { k -> execute(Command.GoFavorite(k)); return@launch }
                // Tus lugares con nombre: "la casa de mis papás", "donde mi suegra"…
                Favorites.findCustom(context, cmd.query)?.let { f ->
                    goTo(Place(f.name, f.address, f.latLng), say = false)
                    reply("Vamos para ${f.name.replaceFirstChar { it.lowercase() }}")
                    return@launch
                }
                // "llévame a un hotel" es un tipo de lugar: se busca cerca de ti
                CommandParser.genericPlace(cmd.query)?.let { findNearby(it); return@launch }
                assistantMsg = "Buscando “${cmd.query}”…"
                val near = loc?.let { LatLng(it.latitude, it.longitude) }
                // 1) Búsqueda real en Google Maps alrededor de ti (sedes, zonas, nombres)
                fun measured(l: List<Place>) = l.map { it to distanceTo(it)?.toDouble() }
                suspend fun look(q: String) = if (near != null) com.yeison.joylauncher.data.OfflineTrip.search(context, q, near, 40000.0) else emptyList()
                val local = PlaceChoice.local(cmd.query)
                var asked = local ?: cmd.query
                var results = look(asked)
                // Se oyó mal un sitio de aquí ("Cocore"): si por aquí no hay nada con ese nombre, es el de la región
                if (local == null && PlaceChoice.sameNear(cmd.query, measured(results)).isEmpty()) PlaceChoice.misheard(cmd.query)?.let { fixed ->
                    val r = look(fixed); if (r.isNotEmpty()) { asked = fixed; results = r }
                }
                // 2) Si no hay, el buscador de direcciones
                if (results.isEmpty()) results = listOfNotNull(com.yeison.joylauncher.data.OfflineTrip.suggest(context, asked, near).firstOrNull()?.let { com.yeison.joylauncher.data.OfflineTrip.open(it) })
                when (val pick = PlaceChoice.decide(asked, measured(results))) {
                    is PlaceChoice.Pick.Go -> goTo(pick.place)
                    is PlaceChoice.Pick.Nearest -> {
                        // Cadena con varias sedes (Olímpica, D1, Éxito…): la más cercana, y la lista por si quieres otra
                        val best = pick.list.first()
                        goTo(best, say = false)
                        nearbyTitle = cmd.query.replaceFirstChar { it.uppercase() }
                        nearbyPlaces = pick.list
                        val d = distanceTo(best)?.let { RouteGeometry.formatDistance(it.toDouble()) }
                        reply("Vamos a la ${best.name} más cercana" + (d?.let { ", a $it" } ?: "") + ". Si quieres otra, escógela en la lista")
                    }
                    is PlaceChoice.Pick.Ask -> {
                        // Lejísimos y no nombraste esa ciudad: no arranca solo
                        val p = pick.list.first()
                        farAsk = p
                        follow = false      // se ve de lejos para que lo reconozcas; al aceptar, vuelve al 3D
                        nearbyTitle = "¿Es este?"
                        nearbyPlaces = pick.list
                        reply("Solo encontré ${p.name}, y queda a ${(pick.meters / 1000).toInt()} kilómetros. Si es ese, tócalo en la lista")
                    }
                    PlaceChoice.Pick.None -> findNearby(cmd.query) // 3) Como tipo de lugar cerca de ti
                }
            }
            Command.TakeFaster -> {
                val alt = fasterAlt
                if (alt == null) reply("Ahora no hay una ruta más rápida")
                else { route = alt; fasterAlt = null; reply("Listo, te llevo por la ruta más rápida") }
            }
            Command.CancelRoute -> {
                if (destination != null) { destination = null; route = null; progress = null; reply("Listo, cancelé la ruta") }
                else reply("No hay ninguna ruta activa")
            }
            Command.HowLong -> {
                val r = route
                val pr = progress
                if (r == null || destination == null) reply("No hay ninguna ruta activa")
                else {
                    val m = pr?.remainingMeters ?: r.meters.toDouble()
                    val sec = if (r.meters > 0) (r.seconds * m / r.meters).toInt() else r.seconds
                    val eta = SimpleDateFormat("h:mm a", Locale("es", "CO")).format(Date(System.currentTimeMillis() + sec * 1000L))
                    reply("Te faltan ${(sec + 59) / 60} minutos y " + RouteGeometry.formatDistance(m).replace("km", "kilómetros").replace(" m", " metros") + ". Llegas a las $eta")
                }
            }
            Command.Play -> {
                if (media.hasSession()) media.play() else Actions.mediaKey(context, android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
                assistantMsg = "Poniendo música"
            }
            Command.Pause -> {
                if (media.hasSession()) media.pause() else Actions.mediaKey(context, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
                assistantMsg = "Pausado"
            }
            Command.Next -> {
                if (media.hasSession()) media.next() else Actions.mediaKey(context, android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
                assistantMsg = "Siguiente canción"
            }
            Command.Previous -> {
                if (media.hasSession()) media.previous() else Actions.mediaKey(context, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                assistantMsg = "Canción anterior"
            }
            Command.OpenMusic -> openMusic()
            is Command.PlaySearch -> playMusic(cmd.query) { w -> Spotify.play(context, cmd.query, w)?.label }
            is Command.PlayPlaylist -> playMusic(cmd.name) { w -> Spotify.playPlaylistNamed(context, cmd.name, w) }
            is Command.OpenApp -> scope.launch {
                val all = withContext(Dispatchers.IO) { Apps.loadAll(context) }
                val app = Actions.findApp(all, cmd.name)
                if (app != null) { assistantMsg = "Abriendo ${app.label}"; Apps.launch(context, app.packageName) }
                else reply("No encontré la app ${cmd.name}")
            }
            Command.Home -> { follow = true; musicSplit = false; mapAsked++; reply("Listo") }
            is Command.GoFavorite -> {
                val p = Favorites.get(context, cmd.kind)
                val nombre = if (cmd.kind == Favorites.Kind.HOME) "tu casa" else "tu trabajo"
                if (p == null) reply("Todavía no tengo guardado $nombre. Cuando estés allá di: Oye Joy, guarda aquí como ${cmd.kind.label.lowercase()}")
                else { goTo(p, say = false); reply(if (cmd.kind == Favorites.Kind.HOME) "Vamos para la casa" else "Vamos para el trabajo") }
            }
            is Command.SaveFavorite -> {
                val d = destination
                val l = loc
                val nombre = if (cmd.kind == Favorites.Kind.HOME) "tu casa" else "tu trabajo"
                when {
                    cmd.useDestination && d != null -> {
                        Favorites.save(context, cmd.kind, d.latLng, d.address.ifBlank { d.name })
                        reply("Listo, guardé ${d.name} como $nombre")
                    }
                    l != null -> {
                        Favorites.save(context, cmd.kind, LatLng(l.latitude, l.longitude), street ?: "")
                        reply("Listo, guardé este lugar como $nombre" + (street?.let { ", en $it" } ?: ""))
                    }
                    else -> reply("Todavía no tengo tu ubicación, espera que el GPS la encuentre")
                }
            }
            is Command.SaveCustomFavorite -> {
                val d = destination
                val l = loc
                val nombre = cmd.name.replaceFirstChar { it.uppercase() }
                when {
                    cmd.useDestination && d != null -> {
                        Favorites.saveCustom(context, nombre, d.latLng, d.address.ifBlank { d.name })
                        reply("Listo, guardé ${d.name} como $nombre. Cuando quieras di: llévame a $nombre")
                    }
                    l != null -> {
                        Favorites.saveCustom(context, nombre, LatLng(l.latitude, l.longitude), street ?: "")
                        reply("Listo, guardé este lugar como $nombre. Cuando quieras di: llévame a $nombre")
                    }
                    else -> reply("Todavía no tengo tu ubicación, espera que el GPS la encuentre")
                }
            }
            Command.ReadMessage -> {
                val m = Messages.last
                if (m == null) reply("No tienes mensajes nuevos")
                else { msgCard = m; reply("${m.sender} dice: ${m.text}") }
            }
            is Command.ReplyMessage -> {
                val m = pendingReply ?: Messages.last
                when {
                    m == null -> reply("No tengo ningún mensaje para responder")
                    m.reply == null -> reply("Ese mensaje no se puede responder desde aquí")
                    cmd.text.isNullOrBlank() -> {
                        pendingReply = m
                        reply("¿Qué le respondo a ${m.sender}?")
                        askReplyTick++
                    }
                    else -> {
                        pendingReply = null
                        if (Messages.reply(context, m, cmd.text)) { msgCard = null; reply("Listo, le respondí a ${m.sender}") }
                        else reply("No pude enviar la respuesta")
                    }
                }
            }
            is Command.DownloadMap -> {
                val r = route
                val l = loc
                when {
                    !freeMap -> reply("En este equipo no puedo guardar mapas")
                    cmd.route && r != null -> { OfflineMaps.downloadRoute(context, r.points); reply("Descargando el mapa de tu ruta. Te aviso cuando termine") }
                    cmd.route -> reply("Primero pon una ruta y luego dime: descarga el mapa de la ruta")
                    l != null -> { OfflineMaps.downloadArea(context, LatLng(l.latitude, l.longitude)); reply("Descargando el mapa de tu zona. Te aviso cuando termine") }
                    else -> reply("Todavía no tengo tu ubicación")
                }
            }
            Command.DownloadPlaces -> if (!freeMap) reply("En este equipo no puedo guardar mapas")
                else if (OfflineMaps.placesSaved(context)) reply("Quindío y Risaralda ya están guardados")
                else { OfflineMaps.keepPlaces(context, quiet = false); reply("Descargando el mapa de Quindío y Risaralda. Te aviso cuando termine") }
            Command.MarkCamera -> { val l = loc
                if (l == null) reply("Todavía no tengo tu ubicación")
                else { com.yeison.joylauncher.data.Cameras.add(context, l.latitude, l.longitude, if (l.hasBearing()) l.bearing else null, speedLimit); cameraTick++; reply("Listo, guardé la cámara. Te aviso la próxima vez") } }
            Command.RemoveCamera -> { val l = loc
                if (l == null) reply("Todavía no tengo tu ubicación")
                else if (com.yeison.joylauncher.data.Cameras.remove(context, l.latitude, l.longitude) > 0) { cameraTick++; reply("Listo, quité esa cámara") }
                else reply("No tengo cámaras cerca de aquí") }
            Command.MarkHump -> { val at = com.yeison.joylauncher.data.RoadMatcher.now()?.first ?: loc?.let { LatLng(it.latitude, it.longitude) }
                if (at == null) reply("Todavía no tengo tu ubicación")
                else { com.yeison.joylauncher.data.RoadMarks.addHump(context, at.latitude, at.longitude); cameraTick++; reply("Listo, guardé el policía acostado. Te aviso la próxima vez") } }
            Command.RemoveHump -> { val l = loc
                if (l == null) reply("Todavía no tengo tu ubicación")
                else if (com.yeison.joylauncher.data.RoadMarks.removeHump(context, l.latitude, l.longitude)) { cameraTick++; reply("Listo, quité ese policía acostado") }
                else reply("No tengo policías acostados cerca de aquí") }
            Command.CheckUpdate -> scope.launch {
                assistantMsg = "Buscando actualización…"
                Updater.check(context, force = true)
                val st = Updater.state.value
                reply(if (st.available != null) "Hay una versión nueva, la ${st.available.tag}. Toca Actualizar" else st.error ?: "Ya tienes la última versión")
            }
            Command.NextVoice -> { assistantMsg = voice.nextVoice() }
            // Sin voz: si se activó por error (un video, otra persona) no se pone a hablar
            is Command.Unknown -> { assistantMsg = "No te entendí"; scope.launch { delay(3000); if (assistantMsg == "No te entendí") assistantMsg = null } }
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) assistantMsg = "Necesito permiso del micrófono para escucharte"
        permsTick++
    }
    fun askAi(text: String) = scope.launch {
        assistantMsg = "Pensando…"
        val act = Groq.ask(text, aiContext())
        if (act == null) { reply(Groq.lastError ?: "No pude pensar en eso ahora"); return@launch }
        val say = act.say
        when (act.action) {
            "navigate" -> if (act.query.isNotBlank()) execute(Command.Navigate(act.query)) else reply(say)
            "nearby" -> findNearby(CommandParser.genericPlace("un " + act.query) ?: act.query.ifBlank { text })
            "play" -> execute(Command.PlaySearch(act.query))
            "play_mood" -> playMusic(act.query) { w -> Spotify.playMood(context, act.query, w) }
            "playlist" -> execute(Command.PlayPlaylist(act.query))
            "pause" -> execute(Command.Pause)
            "resume" -> execute(Command.Play)
            "next" -> execute(Command.Next)
            "previous" -> execute(Command.Previous)
            "cancel_route" -> execute(Command.CancelRoute)
            "open_app" -> execute(Command.OpenApp(act.query))
            else -> {
                val placeGuess = CommandParser.genericPlace(text)
                if (placeGuess != null) { findNearby(placeGuess); return@launch }
                if (say.isBlank()) { reply("No te entendí"); return@launch }
                reply(say)
                if (say.length > 70) aiAnswer = say
            }
        }
    }

    val wake = remember { WakeWord(context).apply { sensitivity = Prefs(context).wakeSens } }

    /** Qué hacer con lo que dijiste (venga de Google o del reconocedor propio). */
    fun handleSpoken(text: String) {
        pendingReply?.let { m ->
            pendingReply = null
            val t = text.trim()
            if (Regex("(?i)^(nada|cancela|cancelar|olvidalo|olvídalo|no)$").matches(t)) { reply("Listo, no respondo"); return }
            heard = t
            if (Messages.reply(context, m, t)) { msgCard = null; reply("Listo, le respondí a ${m.sender}") } else reply("No pude enviar la respuesta")
            return
        }
        val cmd = CommandParser.parse(text)
        heard = text
        // "¿Es este?": sí o no
        farAsk?.takeIf { nearbyPlaces?.firstOrNull() == it }?.let { p ->
            val t = Actions.norm(text)
            if (Regex("^(si|si señor|si senor|claro|dale|ese|ese es|vamos)( .*)?$").matches(t) && t.split(" ").size <= 3) { farAsk = null; heard = text; goTo(p); return }
            if (Regex("^(no|no senor|ese no|cancela|nada)$").matches(t)) { farAsk = null; heard = text; nearbyPlaces = null; reply("Listo, dime otra vez a dónde"); return }
        }
        val pick = nearbyPlaces?.let { list -> ordinalPick(text)?.let { i -> list.getOrNull(i) } }
        if (pick != null) goTo(pick)
        else if (cmd is Command.Unknown && Groq.configured) askAi(text) else execute(cmd)
    }

    /** Reconocedor propio (sin Google): usa la entrada de micrófono escogida para esta pantalla. */
    fun listenOffline(retry: Boolean) {
        heard = ""
        listening = true
        assistantMsg = if (retry) "No te oí bien, dímelo otra vez…" else null
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70).startTone(ToneGenerator.TONE_PROP_BEEP, 120) }
        MusicDuck.duck(context, 10_000)
        wake.dictate(
            onPartial = { heard = it },
            onResult = { text ->
                listening = false
                MusicDuck.release()
                if (text.isNullOrBlank()) assistantMsg = "No te escuché. Prueba en Ajustes → Probar micrófono"
                else handleSpoken(text)
            }
        )
    }

    /** Micrófono amplificado + Whisper: entiende aunque no te acerques a la pantalla. */
    fun listenCloud() {
        heard = ""
        listening = true
        assistantMsg = "Te escucho…"
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70).startTone(ToneGenerator.TONE_PROP_BEEP, 120) }
        MusicDuck.duck(context, 12_000)
        wake.captureVoice(
            onLevel = { lv -> if (listening && heard.isEmpty()) assistantMsg = "Te escucho" + "·".repeat((lv * 8).toInt().coerceIn(0, 8)) },
            onResult = { wav ->
                if (!listening) { MusicDuck.release(); return@captureVoice }   // lo cancelaste
                if (wav == null) {
                    listening = false; MusicDuck.release()
                    assistantMsg = "No te escuché. Oprime el micrófono y habla normal"
                    return@captureVoice
                }
                assistantMsg = "Entendiendo…"
                scope.launch {
                    val text = Groq.transcribe(wav)
                    listening = false; MusicDuck.release()
                    if (text == null) {
                        // Sin internet: el reconocedor de siempre
                        // Sin señal: el reconocedor que funciona sin internet
                        assistantMsg = "Sin señal, dímelo otra vez…"; listenOffline(retry = true)
                    } else { assistantMsg = null; handleSpoken(text) }
                }
            }
        )
    }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        // Con internet y la IA configurada: micrófono amplificado + Whisper (el que mejor entiende en el carro)
        if (Groq.configured) { listenCloud(); return }
        // Sin Google, o si ya sabemos que Google no oye en esta pantalla: reconocedor propio
        if (!listener.available() || prefs.offlineCommands) { listenOffline(retry = false); return }
        heard = ""
        assistantMsg = null
        listening = true
        listener.start(
            onPartial = { heard = it },
            onResult = { text ->
                listening = false
                if (text.isNullOrBlank()) {
                    // Google no oyó nada: probamos con el reconocedor propio, que usa la mejor entrada de micrófono
                    googleMisses++
                    if (googleMisses >= 2) prefs.offlineCommands = true
                    listenOffline(retry = true)
                } else {
                    googleMisses = 0
                    handleSpoken(text)
                }
            }
        )
    }

    // "¿Qué le respondo?": después de la pregunta, escucha la respuesta
    LaunchedEffect(askReplyTick) {
        if (askReplyTick > 0) { delay(2200); if (pendingReply != null && !listening) startListening() }
    }
    // ---- Curvas cerradas y lluvia en el camino ----
    var rainAhead by remember { mutableStateOf<com.yeison.joylauncher.data.RainAhead.Rain?>(null) }
    var roadBanner by remember { mutableStateOf<String?>(null) }
    if (com.yeison.joylauncher.data.Features.ROAD_ALERTS) {
        var coach by remember { mutableStateOf<com.yeison.joylauncher.data.CurveCoach?>(null) }
        LaunchedEffect(geo) {
            coach = null; roadBanner = null
            val g = geo ?: return@LaunchedEffect
            coach = withContext(kotlinx.coroutines.Dispatchers.Default) { com.yeison.joylauncher.data.CurveCoach(com.yeison.joylauncher.data.Curves.find(g)) }
        }
        LaunchedEffect(progress) {
            val p = progress ?: run { roadBanner = null; return@LaunchedEffect }
            val c = coach ?: return@LaunchedEffect
            if (p.offRouteMeters > 40) { roadBanner = null; return@LaunchedEffect }
            val r = c.update(p.along, location.speedKmh.value, if (p.nextStep >= 0) p.metersToNext else 1e9, voice.isSpeaking || listening, spoken)
            roadBanner = r.banner
            r.voice?.let { voice.say(it) }
        }
        LaunchedEffect(destination) {
            rainAhead = null
            if (destination == null) return@LaunchedEffect
            delay(45_000)     // primero "Ruta lista" y el primer giro
            var toldAt = 0L
            while (true) {
                val g = geo; val p = progress; val r = route
                if (g != null && p != null && r != null && r.seconds > 0) {
                    val rain = com.yeison.joylauncher.data.RainAhead.check(com.yeison.joylauncher.data.RainAhead.stops(g, p.along, r.meters.toDouble() / r.seconds))
                    rainAhead = rain?.takeIf { geo === g }      // el letrero en el mapa; con la voz se avisa una sola vez
                    if (rain != null && System.currentTimeMillis() - toldAt > 40 * 60_000L) {
                        // Espera un momento libre: ni encima de un giro ni de otra frase
                        var t = 0
                        while (t++ < 60 && (voice.isSpeaking || listening || (progress?.metersToNext ?: 1e9) < 300)) delay(1000)
                        if (t < 60) { voice.say(com.yeison.joylauncher.data.RainAhead.phrase(rain)); toldAt = System.currentTimeMillis() }
                    }
                }
                delay(12 * 60_000L)
            }
        }
    }
    // ---- Aviso de cansancio ----
    var restAsk by remember { mutableStateOf<String?>(null) }
    var stopping by remember { mutableStateOf<Place?>(null) }     // a dónde ibas cuando aceptaste parar
    var resumeTo by remember { mutableStateOf<Place?>(null) }     // ya paraste: "¿Seguimos?"
    if (com.yeison.joylauncher.data.Features.REST) {
        LaunchedEffect(Unit) {
            val dt = com.yeison.joylauncher.data.DriveTime.load(context)
            var n = 0
            while (true) {
                delay(5000)
                if (!StartRule.clockOk(System.currentTimeMillis())) continue
                val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                val due = dt.tick(System.currentTimeMillis(), location.speedKmh.value, hour)
                // En un momento libre: ni encima de un giro ni de otra voz
                if (due && !voice.isSpeaking && !listening && nearbyPlaces == null && (progress?.metersToNext ?: 1e9) > 400 && (progress?.remainingMeters ?: 1e9) > 5000) {
                    val say = dt.phrase(hour)
                    dt.told(); dt.save(context)
                    restAsk = say
                    MusicDuck.duck(context, 6000)
                    voice.say(say, always = true)
                }
                if (++n % 6 == 0) dt.save(context)
            }
        }
        LaunchedEffect(restAsk) { if (restAsk != null) { delay(60_000); restAsk = null } }
        // Llegaste a la parada: queda a la mano el viaje que traías
        LaunchedEffect(destination, arrived) {
            val back = stopping
            if (destination == null && arrived != null && back != null) { resumeTo = back; stopping = null }
            if (destination != null) resumeTo = null
            // Cancelaste la ruta sin llegar: ya no hay viaje que retomar
            if (destination == null && arrived == null) stopping = null
        }
    }
    // ---- Los pueblitos del camino ----
    if (com.yeison.joylauncher.data.Features.TOWNS) LaunchedEffect(Unit) {
        val teller = com.yeison.joylauncher.data.TownTeller.load(context)
        while (true) {
            delay(3000)
            val l = location.location.value ?: continue
            if (!StartRule.clockOk(System.currentTimeMillis())) continue
            val pr = progress
            val free = !voice.isSpeaking && !listening && msgCard == null && restAsk == null && roadBanner == null && nearbyPlaces == null &&
                (pr == null || (pr.metersToNext > 700 && pr.remainingMeters > 700))
            val known = Favorites.customs(context).map { Departure.Spot(it.name, "", it.latLng.latitude, it.latLng.longitude) } +
                listOfNotNull(Favorites.get(context, Favorites.Kind.HOME)?.let { Departure.Spot("Casa", "", it.latLng.latitude, it.latLng.longitude) })
            teller.update(System.currentTimeMillis(), l.latitude, l.longitude, location.speedKmh.value, free, known)?.let { story ->
                teller.save(context)
                MusicDuck.duck(context, 12_000)
                voice.say(story)
            }
        }
    }
    // ---- Saludo al prender el carro ----
    val carStarted by power.started.collectAsState()
    // Escogiste algo que tapa la intro (por voz o tocando): se quita
    LaunchedEffect(mapAsked) { if (mapAsked > 0) welcome = null }
    LaunchedEffect(destination, showSearch, nearbyPlaces, musicSplit) { if (destination != null || showSearch || nearbyPlaces != null || musicSplit) welcome = null }
    var leaving by remember { mutableStateOf<List<Departure.Option>>(emptyList()) }
    var leavingMin by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    // Lo que va aprendiendo: a dónde pones ruta y a qué hora (queda en la pantalla)
    LaunchedEffect(destination) {
        val d = destination ?: return@LaunchedEffect
        leaving = emptyList()
        if (d.name != "Punto en el mapa") withContext(kotlinx.coroutines.Dispatchers.IO) {
            Departure.record(context, Departure.Spot(d.name, d.address, d.latLng.latitude, d.latLng.longitude))
        }
    }
    val showHello by com.yeison.joylauncher.data.PowerWatch.preview.collectAsState()
    LaunchedEffect(carStarted, appResumed, showHello) {
        val demo = showHello > 0
        if ((carStarted == 0L && !demo) || !appResumed) return@LaunchedEffect
        if (demo) com.yeison.joylauncher.data.PowerWatch.preview.value = 0
        else {
            // Si ya vas andando, con ruta puesta o Joy apareció tarde, no se atraviesa
            val no = when {
                android.os.SystemClock.elapsedRealtime() - carStarted > 180_000 -> "Joy se abrió mucho después de prender"
                destination != null -> "ya había una ruta puesta"
                location.speedKmh.value > 15 -> "ya ibas andando"
                else -> null
            }
            power.consume(no == null, no ?: "")
            if (no != null) { welcome = null; return@LaunchedEffect }
        }
        scope.launch {
            val okClock = StartRule.clockOk(System.currentTimeMillis())
            val cal = java.util.Calendar.getInstance()
            val hour = if (okClock) cal.get(java.util.Calendar.HOUR_OF_DAY) else 12
            val m = Greeting.now(cal)
            musicSplit = false
            welcome = m
            if (demo || introFor != carStarted) { introFor = carStarted; introRun++ }
            // Recién prendida, la voz de la pantalla se demora en cargar: se le espera hasta 15 s
            val vol = Greeting.volume(hour)
            delay(900)
            var waited = 0
            while (!voice.canGreet && waited < 75) { delay(200); waited++ }
            // Si ya escogiste o ya arrancaste, no habla encima
            if (voice.canGreet && !listening && welcome != null && location.speedKmh.value <= 15) {
                MusicDuck.duck(context, 4000)
                voice.greet(Greeting.hello(m, "Yeison", cal.get(java.util.Calendar.DAY_OF_YEAR)) + " ¿Qué hacemos hoy?", vol)
            }
            kotlinx.coroutines.withTimeoutOrNull(180_000) { androidx.compose.runtime.snapshotFlow { welcome }.first { it == null } }
            delay(300)
            // Escogiste música, o ya estás en otra cosa: no te vuelve a preguntar
            if (destination != null || musicSplit || showSearch || nearbyPlaces != null) return@launch
            val here = location.location.value
            val opts = Departure.options(context, here?.latitude, here?.longitude)
            leavingMin = emptyMap()
            leaving = opts
            if (opts.isEmpty() || here == null) return@launch
            // Los minutos llegan cuando la pantalla coge internet
            val from = LatLng(here.latitude, here.longitude)
            for (n in 1..18) {
                if (leaving !== opts) return@launch
                opts.forEachIndexed { i, o ->
                    if (i !in leavingMin) com.yeison.joylauncher.data.OfflineTrip.routes(context, from, LatLng(o.spot.lat, o.spot.lng), alternatives = false).firstOrNull()
                        ?.let { r -> leavingMin = leavingMin + (i to maxOf(1, (r.seconds + 30) / 60)) }
                }
                if (0 in leavingMin) break
                delay(5000)
            }
            if (leaving === opts && 0 in leavingMin && location.speedKmh.value <= 5 && !listening && destination == null) {
                MusicDuck.duck(context, 5000)
                voice.greet(Greeting.ask(opts, leavingMin[0]), vol)
            }
        }
    }
    // La tarjeta se quita sola: a los 3 minutos, o a los 40 s de ir andando
    LaunchedEffect(leaving) {
        if (leaving.isEmpty()) return@LaunchedEffect
        var moving = 0
        for (s in 1..180) { delay(1000); if (location.speedKmh.value > 10) moving++; if (moving >= 40) break }
        leaving = emptyList()
    }
    // Mensajes que llegan: tarjeta + lectura en voz alta
    LaunchedEffect(Unit) {
        Messages.incoming.collect { m ->
            if (!prefs.readMessages) return@collect
            msgCard = m
            if (!listening) {
                MusicDuck.duck(context, 12_000)
                voice.say("Mensaje de ${m.sender}. ${m.text}", always = true)
            }
        }
    }
    LaunchedEffect(msgCard) { val m = msgCard ?: return@LaunchedEffect; delay(20_000); if (msgCard == m) msgCard = null }
    // Límite de velocidad de la calle (OpenStreetMap)
    LaunchedEffect(Unit) {
        withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { context.assets.open("limites.txt").bufferedReader().useLines { SpeedLimit.load(it) } } }
        while (true) {
            val l = location.location.value
            // Solo cuando vas andando: parqueado no gasta internet ni procesador
            if (l != null && location.speedKmh.value >= 8) {
                speedLimit = runCatching {
                    SpeedLimit.at(l.latitude, l.longitude, if (l.hasBearing()) l.bearing else null)
                }.getOrNull()
            }
            delay(2000)
        }
    }
    // Cámaras de fotomultas y velocidad: se ven en la pantalla y se dicen una sola vez
    LaunchedEffect(cameraTick) {
        var watch: com.yeison.joylauncher.data.CameraWatch? = null
        var humps: com.yeison.joylauncher.data.HumpWatch? = null
        withContext(kotlinx.coroutines.Dispatchers.IO) { watch = com.yeison.joylauncher.data.Cameras.watch(context); val all = com.yeison.joylauncher.data.RoadMarks.all(context); humps = com.yeison.joylauncher.data.HumpWatch(all); roadMarks = all }
        val speedCheck = com.yeison.joylauncher.data.OverSpeed()
        while (true) {
            delay(1000)
            if (!prefs.speedAlert) { roadNotice = null; continue }
            val l = location.location.value; val sp = location.speedKmh.value; val g = geo; val p = progress
            val coming = if (g != null && p != null && p.offRouteMeters <= 40) (0..30).map { g.at(p.along + it * 20.0, 0.0).snapped } else null
            val cam = l?.let { watch?.update(it.latitude, it.longitude, if (it.hasBearing()) it.bearing else null, sp, coming) }
            val lim = cam?.ahead?.limit ?: speedLimit
            val road = com.yeison.joylauncher.data.RoadMatcher.now()      // en qué calle va de verdad
            val hump = if (road != null) humps?.update(road.first.latitude, road.first.longitude, road.second.toFloat(), sp, android.os.SystemClock.elapsedRealtime(), coming) else null
            val s = speedCheck.tick(sp, lim)
            roadNotice = com.yeison.joylauncher.data.RoadNotice.of(cam?.ahead, s.show, sp, lim, hump?.ahead)
            if (cam?.voice != null && !listening) {
                runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP2, 250) }
                delay(300)
                voice.say(cam.voice, always = true)
            } else if (hump?.voice != null && !s.show && cam?.ahead == null && !listening && !voice.isSpeaking) voice.say(hump.voice, always = true)
            else if (s.speak && cam?.ahead == null && !listening) {
                runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP2, 250) }
                delay(300)
                voice.say("Ojo, el límite es $lim", always = true)
            }
        }
    }
    // Actualizaciones: revisa al abrir y cada 3 horas
    LaunchedEffect(Unit) {
        delay(10_000)
        while (true) { runCatching { Updater.check(context) }; delay(3 * 3600_000L) }
    }
    // Avisa cuando termina la descarga de mapas sin internet
    val offlineState by OfflineMaps.state.collectAsState()
    LaunchedEffect(offlineState.busy) {
        if (!offlineState.busy && offlineState.text.startsWith("Listo")) reply(offlineState.text.substringBefore(" ("))
    }
    val updateState by Updater.state.collectAsState()


    // ---- "Oye Joy" sin tocar la pantalla ----
    var wakeSens by remember { mutableStateOf(prefs.wakeSens) }
    DisposableEffect(Unit) { onDispose { wake.release() } }
    var wakeOn by remember { mutableStateOf(prefs.wakeOn) }
    val wakeState by wake.state.collectAsState()
    val wakeHeard by wake.heard.collectAsState()
    var micGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val wakeMicLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> micGranted = ok }
    // Se revisa cada vez que vuelves a la app o respondes un permiso: así arranca sin reiniciar
    LaunchedEffect(permsTick) {
        micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    var micTesting by remember { mutableStateOf(false) }
    LaunchedEffect(wakeOn, listening, appResumed, micGranted, micTesting) {
        if (wakeOn && !com.yeison.joylauncher.data.Perf.lowRam(context) && micGranted && appResumed && !listening && !micTesting) {
            delay(1200) // dejamos terminar la voz del asistente antes de volver a escuchar
            wake.start { startListening() }
        } else {
            wake.stop()
        }
    }

    val density = androidx.compose.ui.platform.LocalDensity.current
    var mapW by remember { mutableStateOf(0f) }
    var mapH by remember { mutableStateOf(0f) }
    var boardW by remember { mutableStateOf(242f) }
    Box(
        Modifier
            .fillMaxSize()
            .background(JoyColors.Background)
            .then(if (musicSplit) Modifier else Modifier.railBack(rememberSkin(), WindowInsets.displayCutout.getLeft(density, androidx.compose.ui.unit.LayoutDirection.Ltr).toFloat()))
            .windowInsetsPadding(WindowInsets.displayCutout)
    ) {
        Row(
            Modifier
                .fillMaxSize()
        ) {
            if (!musicSplit) Box(Modifier.fillMaxHeight().padding(vertical = 8.dp)) {
            AppRail(
                now = now,
                railApps = railApps,
                onRemoveApp = { pkg -> saveRail(railApps - pkg); android.widget.Toast.makeText(context, "Quitada de la barra", android.widget.Toast.LENGTH_SHORT).show() },
                musicShown = false,
                onHome = { follow = true; showDrawer = false },
                onMusic = { openMusic() },
                onApps = { showDrawer = true },
            )
            }

            if (musicSplit) MusicSplit(
                media, driving = speed > 10, listening = listening, message = if (listening) heard.ifBlank { "Te escucho…" } else assistantMsg,
                onMic = { if (listening) { listener.stop(); listening = false } else startListening() },
                onFullMap = { musicSplit = false }, modifier = Modifier.weight(1.5f).fillMaxHeight().zIndex(1f)
            )
            // Mapa de borde a borde: sin márgenes arriba, abajo ni a la derecha
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (musicSplit) Modifier else Modifier.clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)))
                    .background(JoyColors.MapBg)
                    .onSizeChanged { mapW = with(density) { it.width.toDp().value }; mapH = with(density) { it.height.toDp().value } }
            ) {
                // Con la música, el mapa sigue por debajo del borde de ella: se ven fundidos y no pegados
                Box(Modifier.underMusic(musicSplit)) {
                if (!mapOn) {
                    // Todavía va la intro
                } else if (freeMap) {
                    FreeMapPanel(
                        marks = roadMarks,
                        location = loc,
                        is3D = is3D,
                        follow = follow,
                        onUserMoved = { follow = false },
                        route = route,
                        destination = destination,
                        progress = progress,
                        onLongPress = { ll -> saveDraft = Place("", "", ll) to true },
                        picks = nearbyPlaces.orEmpty().map { it.latLng },
                        progressAt = progressAt,
                        speedKmh = speed,
                        rain = rainAhead,
                        coveredLeft = if (musicSplit) with(density) { mapH.dp.toPx() * MUSIC_FADE }.toInt() else 0,
                    )
                } else {
                MapPanel(
                        buildings = buildings3D,
                        trafficAll = trafficAll,
                        hasLocationPermission = hasLocation,
                        location = loc,
                        is3D = is3D,
                        follow = follow,
                        onUserMoved = { follow = false },
                        route = route,
                        destination = destination,
                        progress = progress,
                    )
                }
                // Horizonte tipo cielo/neblina y bordes suaves: le da profundidad 3D al mapa
                if (is3D && !freeMap) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.30f)
                            .background(Brush.verticalGradient(listOf(Color(0xF00B1220), Color(0xB0111B2C), Color(0x40152233), Color.Transparent)))
                    )
                }
                }
                // Con el mapa claro esas sombras se veían como mugre en los bordes
                val dayMap = freeMap && SkinState.dayMap
                if (!musicSplit && !dayMap) Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.horizontalGradient(0f to Color(0x55080C14), 0.12f to Color.Transparent, 0.88f to Color.Transparent, 1f to Color(0x55080C14)))
                )

                // Niebla arriba para que el horizonte 3D se pierda
                if (!musicSplit && !dayMap) Box(
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .background(Brush.verticalGradient(listOf(JoyColors.MapBg, Color.Transparent)))
                )

                if (musicSplit) {
                    val pr = progress; val r = route
                    val left = if (pr != null && r != null && r.meters > 0) (r.seconds * pr.remainingMeters / r.meters).toInt() else null
                    val turn = if (destination != null && pr != null) r?.steps?.getOrNull(pr.nextStep) else null
                    val gps by location.notice.collectAsState()
                    SplitMap(
                        turn = if (destination != null && pr != null) maneuverIcon(turn?.maneuver) else null,
                        distance = pr?.let { RouteGeometry.formatDistance(it.metersToNext) }.orEmpty(),
                        instruction = turn?.instruction?.ifBlank { null } ?: "Sigue derecho hasta tu destino",
                        speedKmh = speed, limit = speedLimit,
                        eta = left?.let { val m = (it + 59) / 60; if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min" },
                        detail = if (left != null && pr != null) RouteGeometry.formatDistance(pr.remainingMeters) + " · " + SimpleDateFormat("h:mm", Locale("es", "CO")).format(Date(now.time + left * 1000L)) else "",
                        notice = roadNotice,
                        warning = roadBanner ?: restAsk ?: msgCard?.let { "${it.sender}: ${it.text}" } ?: gps ?: routeError,
                        onFullMap = { musicSplit = false },
                    )
                } else {
                // Giro, música y calle: se reparten el ancho para no taparse entre ellos ni tapar los botones
                BoxWithConstraints(Modifier.matchParentSize()) {
                    val navigating = destination != null
                    val streetShown = street != null && !navigating
                    val space = remember(maxWidth, maxHeight, navigating, streetShown, showMusic) {
                        com.yeison.joylauncher.media.MusicBar.space(maxWidth.value, maxHeight.value, navigating, streetShown, showMusic)
                    }
                    Column(
                        Modifier.align(Alignment.TopStart).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val pr = progress
                        val r = route
                        if (destination != null && r != null && pr != null) {
                            Box(Modifier.width(340.dp)) {
                                ManeuverBanner(step = r.steps.getOrNull(pr.nextStep), meters = pr.metersToNext)
                            }
                        }
                        if (space.bar > 0f) MediaCard(media, navigating, space.bar.dp)
                    }

                    // Calle actual (a la izquierda de los botones, nunca debajo de ellos)
                    if (streetShown && space.street > 0f) {
                        // Para dónde vas: se queda con el último rumbo, parado el GPS no sabe
                        var heading by remember { mutableStateOf<Float?>(null) }
                        LaunchedEffect(loc) { loc?.let { if (it.hasBearing() && it.hasSpeed() && it.speed > 2f) heading = Math.round(it.bearing / 5) * 5f } }
                        StreetPill(street ?: "", heading, space.street.dp, Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 14.dp + 52.dp * 3 + 10.dp * 3))
                    }
                }

                // Buscar + 2D/3D + centrar
                Column(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(14.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircleButton(onClick = { showSearch = true }) {
                            Icon(Icons.Rounded.Search, "Buscar destino", tint = rememberSkin().cream, modifier = Modifier.size(24.dp))
                        }
                        CircleButton(onClick = { is3D = !is3D; follow = true }) {
                            Text(if (is3D) "2D" else "3D", color = rememberSkin().cream, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = Neon.letter)
                        }
                        CircleButton(onClick = { showSettings = true }) {
                            Icon(Icons.Rounded.Settings, "Ajustes", tint = rememberSkin().cream, modifier = Modifier.size(22.dp))
                        }
                    }
                    TapePill()
                    AnimatedVisibility(visible = !follow) {
                        CircleButton(onClick = { follow = true }) {
                            Icon(Icons.Rounded.MyLocation, "Centrar", tint = rememberSkin().cream, modifier = Modifier.size(22.dp))
                        }
                    }
                }

                // Mensajes que llegan y aviso de versión nueva
                Column(
                    Modifier
                        .align(Alignment.TopEnd)
                        // En pantallas bajitas (celular acostado) va más arriba: si no, la barra de Joy lo tapa
                        .padding(top = if (mapH in 1f..480f) 72.dp else 190.dp, end = if (mapH in 1f..480f) 76.dp else 14.dp)
                        .width(340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AnimatedVisibility(visible = msgCard != null, enter = fadeIn(), exit = fadeOut()) {
                        msgCard?.let { m ->
                            MessageCard(
                                m = m,
                                onReply = { msgCard = null; execute(Command.ReplyMessage(null)) },
                                onClose = { msgCard = null }
                            )
                        }
                    }
                    fasterAlt?.let { alt ->
                        val cur = route
                        val saved = if (cur != null) (cur.seconds - alt.seconds) / 60 else 0
                        FasterRouteCard(
                            minutes = saved,
                            onTake = { route = alt; fasterAlt = null; voice.say("Listo, ruta más rápida") },
                            onClose = { fasterAlt = null }
                        )
                    }
                    val up = updateState
                    if (up.available != null || up.downloading) {
                        UpdateCard(
                            tag = up.available?.tag ?: "",
                            downloading = up.downloading,
                            percent = up.percent,
                            error = up.error,
                            onUpdate = { scope.launch { Updater.install(context) } }
                        )
                    }
                }

                // En pantallas angostas la tarjeta se acorta y Joy arranca donde ella termina: nunca se montan
                val parts = com.yeison.joylauncher.data.Board.fit(mapW, destination != null)
                SpeedWeather(
                    parts = parts,
                    onWidth = { px -> boardW = with(density) { px.toDp().value } },
                    speed = speed,
                    limit = speedLimit,
                    weather = weather,
                    now = now,
                    tripMinutes = if (destination != null && tripStartAt > 0L) ((now.time - tripStartAt) / 60_000L).toInt().coerceAtLeast(0) else null,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                )

                // Sin GPS se avisa, en vez de dejar la flecha quieta como si nada
                val gpsNotice by location.notice.collectAsState()
                gpsNotice?.let { msg ->
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 14.dp, bottom = 142.dp)
                            .height(38.dp)
                            .clip(Pill)
                            .background(Color(0xFA2A1F10))
                            .border(1.dp, Color(0xFF6B4E1E), Pill)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.MyLocation, null, tint = Color(0xFFFFC466), modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(msg, color = Color(0xFFFFE2B0), fontSize = 14.sp, maxLines = 1)
                    }
                }

                // Cámara adelante, o vas pasado: se lee de un vistazo
                RoadNoticeCard(roadNotice, Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 142.dp + (if (gpsNotice != null) 46.dp else 0.dp) + (if (roadBanner != null) 54.dp else 0.dp)))

                // Curva cerrada adelante
                roadBanner?.let { msg ->
                    Row(
                        Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = if (gpsNotice != null) 188.dp else 142.dp).height(44.dp)
                            .clip(Pill).background(Color(0xFAF5B301)).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if ("derecha" in msg) Icons.Rounded.TurnSharpRight else Icons.Rounded.TurnSharpLeft, null, tint = Color(0xFF1A1300), modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(msg, color = Color(0xFF1A1300), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                val dest = destination
                if (dest != null) {
                    TripBar(
                        status = routeError,
                        place = dest,
                        route = route,
                        progress = progress,
                        tripTotal = tripTotal,
                        voiceOn = voiceOn,
                        onVoice = { voiceOn = !voiceOn },
                        onNextVoice = { android.widget.Toast.makeText(context, voice.nextVoice(), android.widget.Toast.LENGTH_SHORT).show() },
                        onCancel = { destination = null; route = null; progress = null },
                        onSave = { saveDraft = dest to false },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp)
                    )
                } else {
                    AssistantBar(
                        listening = listening,
                        heard = heard,
                        message = assistantMsg,
                        wakeOn = wakeOn,
                        wakeReady = wakeState == WakeWord.State.LISTENING,
                        wakeInfo = when (wakeState) {
                            WakeWord.State.ERROR -> wake.error ?: "No se pudo activar “Oye Joy”"
                            WakeWord.State.LISTENING -> null
                            else -> null
                        },
                        onToggleWake = {
                            wakeOn = !wakeOn
                            prefs.wakeOn = wakeOn
                            android.widget.Toast.makeText(context, if (wakeOn) "\"Oye Joy\" activado" else "\"Oye Joy\" apagado", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onMic = { if (listening) { listener.stop(); listening = false } else startListening() },
                        onHome = { execute(Command.GoFavorite(Favorites.Kind.HOME)) },
                        onNearby = { what -> scope.launch { findNearby(what) } },
                        // A la derecha del velocímetro y el clima, sin montarse encima ni tapar el carro
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = com.yeison.joylauncher.data.JoyScene.start(boardW, mapW).dp, end = 14.dp, bottom = 14.dp)
                    )
                }
                if (nearbyPlaces == null) {
                    val spot = Modifier.align(Alignment.BottomEnd).padding(start = 270.dp, end = 14.dp, bottom = 156.dp)
                    val back = resumeTo
                    if (restAsk != null) AskCard(
                        restAsk!!.substringAfter(". "), restAsk!!.substringBefore(". "), "Ver sitios",
                        onYes = { restAsk = null; stopping = destination; scope.launch { findNearby("cafetería") } },
                        onClose = { restAsk = null }, modifier = spot)
                    else if (back != null && destination == null && arrived == null) AskCard(
                        "¿Seguimos?", back.name, "Vamos",
                        onYes = { resumeTo = null; goTo(back) }, onClose = { resumeTo = null }, modifier = spot)
                }
                // Al prender el carro: tus lugares a un toque
                androidx.compose.animation.AnimatedVisibility(
                    visible = leaving.isNotEmpty() && resumeTo == null && destination == null && nearbyPlaces == null && aiAnswer == null,
                    enter = slideInHorizontally { it / 2 } + fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(start = 270.dp, end = 14.dp, bottom = 156.dp)
                ) {
                    // Mientras se desvanece sigue mostrando los que había
                    val kept = remember { mutableStateOf(leaving) }
                    if (leaving.isNotEmpty()) kept.value = leaving
                    val shown = kept.value
                    DepartureCard(
                        options = shown,
                        minutes = leavingMin,
                        onPick = { o -> goTo(Place(o.spot.name, o.spot.address, LatLng(o.spot.lat, o.spot.lng)), say = false)
                            reply(if (o.home) "Vamos para la casa" else "Listo, vamos: ${o.spot.name}") },
                        onOther = { leaving = emptyList(); showSearch = true },
                        onClose = { leaving = emptyList() },
                    )
                }
                // Respuesta larga de la IA, encima de la barra del asistente
                aiAnswer?.let { ans ->
                    Row(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = 270.dp, end = 14.dp, bottom = 156.dp)
                            .widthIn(max = 400.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.linearGradient(listOf(Color(0xF52A2440), Color(0xF51B1D24))))
                            .border(1.dp, Color(0x339B72F2), RoundedCornerShape(20.dp))
                            .clickable { aiAnswer = null }
                            .padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFFB79CFF), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(ans, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    }
                }
                }
            }
        }

        // Detalle de un error (para mandármelo y arreglarlo)
        errorDetail?.let { det ->
            Column(
                Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 520.dp)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFA1B1D22))
                    .border(1.dp, Color(0x55F28B82), RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Text("Ups, algo falló", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Tómale foto a esto y mándamelo para arreglarlo:", color = JoyColors.TextDim, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    det, color = Color(0xFFF6AEA9), fontSize = 11.sp, lineHeight = 14.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsButton("Copiar", Icons.Rounded.ContentCopy, primary = false) {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Error Joy Launcher", det))
                        android.widget.Toast.makeText(context, "Copiado", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    SettingsButton("Cerrar", Icons.Rounded.Close, primary = true) { errorDetail = null }
                }
            }
        }

        // Lugares cercanos que encontró la IA
        AnimatedVisibility(
            visible = nearbyPlaces != null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            val list = nearbyPlaces.orEmpty()
            NearbyPanel(
                title = nearbyTitle,
                places = list,
                distance = { p -> distanceTo(p)?.let { RouteGeometry.formatDistance(it.toDouble()) } },
                onPick = { goTo(it) },
                onClose = { nearbyPlaces = null; follow = true; stopping = null }
            )
        }

        // Guardar un lugar con el nombre que quieras
        saveDraft?.let { (p, fromMap) ->
            SavePlaceDialog(
                place = p, fromMap = fromMap,
                onSave = { name ->
                    Favorites.saveCustom(context, name, p.latLng, p.address)
                    saveDraft = null
                    reply("Guardé $name. Cuando quieras di: llévame a $name")
                },
                onGo = { saveDraft = null; goTo(Place("Punto en el mapa", "", p.latLng)) },
                onDismiss = { saveDraft = null }
            )
        }

        if (sendTrip) SendTripDialog { sendTrip = false }

        // Llegada: animación de celebración (se cierra sola)
        arrived?.let { a ->
            LaunchedEffect(a) { delay(9000); arrived = null }
            ArrivalOverlay(a) { arrived = null }
        }


        AnimatedVisibility(visible = showDrawer, enter = fadeIn(), exit = fadeOut()) {
            AppDrawer(
                pinned = railApps,
                onTogglePin = { pkg ->
                    if (pkg in railApps) saveRail(railApps - pkg)
                    else if (railApps.size >= Prefs.MAX_RAIL) android.widget.Toast.makeText(context, "La barra ya tiene ${Prefs.MAX_RAIL} apps. Quita una primero.", android.widget.Toast.LENGTH_SHORT).show()
                    else saveRail(railApps + pkg)
                },
                onClose = { showDrawer = false },
            )
        }
        if (showSettings) {
            var voiceLabel by remember { mutableStateOf(voice.current()) }
            // Se ve en vivo cómo va la voz natural; al abrir Ajustes no se espera el minuto del arranque
            var natural by remember { mutableStateOf(voice.naturalNow(voicePack)) }
            LaunchedEffect(Unit) { com.yeison.joylauncher.data.VoicePack.ensure(context); while (true) { delay(700); natural = voice.naturalNow(com.yeison.joylauncher.data.VoicePack.state.value); voiceLabel = voice.current() } }
            var micResult by remember { mutableStateOf<String?>(null) }
            val spotifyOn by Spotify.connected.collectAsState()
            val gpsStatus by location.status.collectAsState()
            var voiceNavCh by remember { mutableStateOf(voice.navChannel) }
            SettingsPanel(
                wakeStatus = when (wakeState) {
                    WakeWord.State.OFF -> if (!micGranted) "Sin permiso de micrófono" else if (wakeOn) "Apagado (se activa en el mapa)" else "Apagado"
                    WakeWord.State.LOADING -> "Cargando modelo de voz…"
                    WakeWord.State.LISTENING -> "Escuchando"
                    WakeWord.State.ERROR -> "Error: " + (wake.error ?: "desconocido")
                },
                wakeHeard = wakeHeard,
                micResult = micResult,
                spotifyLabel = when {
                    !Spotify.configured -> "Spotify: falta configurar"
                    spotifyOn -> "Spotify conectado (tocar para desconectar)"
                    else -> "Conectar Spotify"
                },
                onSpotify = {
                    when {
                        !Spotify.configured -> android.widget.Toast.makeText(context, "Falta el Client ID de Spotify en GitHub", android.widget.Toast.LENGTH_LONG).show()
                        spotifyOn -> Spotify.disconnect(context)
                        else -> Spotify.login(context)
                    }
                },
                trafficLabel = if (trafficAll) "Tráfico en todas las calles: sí" else "Tráfico: solo en mi ruta",
                onTraffic = {
                    trafficAll = !trafficAll
                    Prefs(context).trafficAll = trafficAll
                },
                buildingsLabel = if (buildings3D) "Edificios 3D: encendidos" else "Edificios 3D: apagados (más rápido)",
                onBuildings = {
                    buildings3D = !buildings3D
                    Prefs(context).buildings3D = buildings3D
                },
                voiceChannelLabel = if (voiceNavCh) "Voz por: canal de navegación" else "Voz por: multimedia",
                onVoiceChannel = {
                    voiceNavCh = !voiceNavCh
                    voice.navChannel = voiceNavCh
                    voice.test()
                },
                gpsStatus = gpsStatus + "\n" +
                    if (gpsStatus.contains("no manda datos")) "Flecha: esperando que vuelva el GPS" else com.yeison.joylauncher.data.RoadMatcher.status,
                onSendTrip = { showSettings = false; sendTrip = true },
                onGpsFix = {
                    // Abre los permisos de la app para cambiar la ubicación a "precisa"
                    runCatching {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + context.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                sensLabel = listOf("Normal", "Alta", "Máxima")[wakeSens.coerceIn(0, 2)],
                onSens = {
                    wakeSens = (wakeSens + 1) % 3
                    prefs.wakeSens = wakeSens
                    wake.sensitivity = wakeSens
                },
                onMicTest = {
                    if (!micGranted) { wakeMicLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    else scope.launch {
                        micTesting = true
                        wake.stop()
                        delay(600)
                        micResult = "Habla SIN PARAR (cuenta del 1 al 20)… probando entradas"
                        val res = MicTest.scan { name -> micResult = "Habla sin parar… probando: $name" }
                        val best = res.firstOrNull()
                        micResult = if (best == null || best.second < 60) {
                            "Ninguna entrada recibe sonido. Revisa: Ajustes de la pantalla → Privacidad → Acceso al micrófono (activado), y que el micrófono del carro esté conectado."
                        } else {
                            prefs.micSource = best.first
                            prefs.offlineCommands = false
                            googleMisses = 0
                            "Escogí: ${MicTest.nameOf(best.first)} (nivel ${best.second}).\n" +
                                res.joinToString("  ·  ") { "${MicTest.nameOf(it.first)}: ${it.second}" }
                        }
                        micTesting = false
                    }
                },
                voiceLabel = voiceLabel,
                onNextVoice = { voiceLabel = voice.nextVoice() },
                onTestVoice = { voice.test() },
                naturalVoice = { NaturalVoiceRow(natural.first, natural.second, voicePack.percent) { voice.naturalTap(natural.first); natural = voice.naturalNow(voicePack) } },
                wakeOn = wakeOn,
                onToggleWake = { wakeOn = !wakeOn; prefs.wakeOn = wakeOn },
                onClose = { showSettings = false },
                extras = {
                    ExtrasSettings(
                        here = loc?.let { LatLng(it.latitude, it.longitude) },
                        streetName = street,
                        routePoints = route?.points,
                        freeMap = freeMap,
                        onGo = { p -> showSettings = false; goTo(p) },
                        onHello = { showSettings = false; com.yeison.joylauncher.data.PowerWatch.preview.value++ },
                    )
                },
            )
        }
        AnimatedVisibility(visible = showSearch, enter = fadeIn(), exit = fadeOut()) {
            SearchScreen(
                near = loc?.let { LatLng(it.latitude, it.longitude) },
                onClose = { showSearch = false },
                onPicked = { place ->
                    showSearch = false
                    route = null
                    destination = place
                    follow = true
                },
            )
        }
        welcome?.let { m -> androidx.compose.runtime.key(introRun) {
            val okClock = StartRule.clockOk(now.time)
            val np by media.state.collectAsState()
            WelcomeOverlay(
                m, "Yeison",
                top = listOfNotNull(if (okClock) SimpleDateFormat("EEEE  ·  h:mm", Locale("es", "CO")).format(now).replaceFirstChar { it.uppercase() } else null, weather?.let { "${it.tempC}°" }).joinToString("  ·  "),
                places = remember { com.yeison.joylauncher.data.IntroRule.places(listOfNotNull(Favorites.get(context, Favorites.Kind.HOME)?.name) + Favorites.customs(context).map { it.name }) },
                song = np.title.ifBlank { "Playlists y Me gusta" },
                speedKmh = { location.speedKmh.value }, listening = listening, heard = heard,
                onMap = { welcome = null }, onMusic = { openMusic() },
                onMic = { if (listening) { listener.stop(); listening = false } else startListening() },
                onDone = { welcome = null }, onSettled = { mapOn = true },
            )
        } }
    }
}

// ============================== MAPA ==============================

@Composable
private fun MapPanel(
    buildings: Boolean,
    trafficAll: Boolean,
    hasLocationPermission: Boolean,
    location: android.location.Location?,
    is3D: Boolean,
    follow: Boolean,
    onUserMoved: () -> Unit,
    route: RouteInfo?,
    destination: Place?,
    progress: Progress?,
) {
    if (!BuildConfig.HAS_MAPS_KEY) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Map, null, tint = JoyColors.TextDim, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(8.dp))
                Text("Falta la API key de Google Maps", color = JoyColors.Text, fontSize = 18.sp)
                Text("Agrega el secret MAPS_API_KEY en GitHub", color = JoyColors.TextDim, fontSize = 14.sp)
            }
        }
        return
    }

    val bogota = LatLng(4.7110, -74.0721)
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.Builder().target(bogota).zoom(16f).tilt(60f).build()
    }

    val ctxForZoom = LocalContext.current
    val zoomPrefs = remember { Prefs(ctxForZoom) }
    var baseZoom by remember { mutableStateOf(zoomPrefs.mapZoom) }
    var gestureActive by remember { mutableStateOf(false) }
    LaunchedEffect(cameraState.isMoving) {
        if (cameraState.isMoving && cameraState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) {
            gestureActive = true
            onUserMoved()
        } else if (!cameraState.isMoving && gestureActive) {
            gestureActive = false
            // Si acercaste o alejaste con los dedos, se recuerda ese zoom
            if (is3D) {
                val z = cameraState.position.zoom.coerceIn(15.5f, 20f)
                if (kotlin.math.abs(z - baseZoom) > 0.2f) { baseZoom = z; zoomPrefs.mapZoom = z }
            }
        }
    }

    // Vista 3D: cámara inclinada detrás de ti, con el carro fijo en la parte de abajo de la pantalla
    LaunchedEffect(location, follow, is3D, progress?.snapped) {
        val l = location ?: return@LaunchedEffect
        if (!follow) return@LaunchedEffect
        val moving = l.hasSpeed() && l.speed > 2.5f
        val bearing = when {
            !is3D -> 0f
            progress != null -> progress.bearing
            moving && l.hasBearing() -> l.bearing
            else -> cameraState.position.bearing
        }
        // El carro: en la ruta (pegado a la vía) o donde dice el GPS
        val car = progress?.snapped ?: LatLng(l.latitude, l.longitude)
        // Zoom automático: cerca en ciudad, un poco más lejos en carretera para ver lo que viene
        val kmh = if (l.hasSpeed()) l.speed * 3.6f else 0f
        val zoom = if (!is3D) 16f else baseZoom - when {
            kmh > 90 -> 1.1f
            kmh > 60 -> 0.6f
            kmh > 40 -> 0.25f
            else -> 0f
        }
        // La cámara mira un poco ADELANTE del carro: así el carro queda abajo y ves el camino
        val ahead = if (is3D) 70.0 * Math.pow(2.0, (17.6 - zoom).toDouble()) else 0.0
        val rad = Math.toRadians(bearing.toDouble())
        val dLat = ahead * kotlin.math.cos(rad) / 111_320.0
        val dLng = ahead * kotlin.math.sin(rad) / (111_320.0 * kotlin.math.cos(Math.toRadians(car.latitude)))
        val target = CameraPosition.Builder()
            .target(LatLng(car.latitude + dLat, car.longitude + dLng))
            .zoom(zoom)
            .tilt(if (is3D) 67.5f else 0f)
            .bearing(bearing)
            .build()
        // Animación corta: llega antes de la siguiente posición del GPS (antes se quedaba atrás y el carro se salía)
        runCatching { cameraState.animate(CameraUpdateFactory.newCameraPosition(target), 450) }
            .onFailure { runCatching { cameraState.move(CameraUpdateFactory.newCameraPosition(target)) } }
    }

    val ctx = LocalContext.current
    val style = remember { MapStyleOptions(DARK_MAP_STYLE) }
    val mapProps = remember(style, buildings, trafficAll) {
        MapProperties(
            isTrafficEnabled = trafficAll,
            isMyLocationEnabled = false,
            mapStyleOptions = style,
            // Los edificios 3D son lo más pesado para la pantalla del carro; la vista sigue inclinada en 3D
            isBuildingEnabled = buildings,
            minZoomPreference = 3f,
            maxZoomPreference = 19f,
        )
    }
    val mapUi = remember {
        MapUiSettings(
            zoomControlsEnabled = false,
            myLocationButtonEnabled = false,
            mapToolbarEnabled = false,
            compassEnabled = false,
            tiltGesturesEnabled = true,
            indoorLevelPickerEnabled = false,
        )
    }
    val markerState = remember { MarkerState(bogota) }
    LaunchedEffect(location) {
        location?.let { markerState.position = LatLng(it.latitude, it.longitude) }
    }

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraState,
        // Se crean una sola vez (antes se rehacían cada segundo y ponían lento el mapa)
        properties = mapProps,
        uiSettings = mapUi,
    ) {
        route?.let { r ->
            // La línea de la ruta solo se recorta cada ~30 tramos (antes se redibujaba completa cada segundo)
            val from = ((progress?.segIndex ?: 0) / 30) * 30
            val rest = remember(r, from) {
                r.points.subList(from.coerceAtMost(r.points.size - 1).coerceAtLeast(0), r.points.size).ifEmpty { r.points }
            }
            Polyline(points = rest, color = Color(0x334C8DF6), width = 54f, zIndex = 0f)   // brillo
            Polyline(points = rest, color = Color(0xFF1A4FA3), width = 32f, zIndex = 1f)   // borde
            Polyline(points = rest, color = Color(0xFF6AA7FF), width = 20f, zIndex = 2f)   // ruta
            // Tramos lentos (naranja) y con trancón (rojo) encima
            val spans = remember(r, from) {
                r.traffic.filter { it.speed != "NORMAL" && it.endIdx > from }.mapNotNull { span ->
                    val a = maxOf(span.startIdx, from).coerceAtMost(r.points.size - 1)
                    val b = span.endIdx.coerceAtMost(r.points.size - 1)
                    if (b > a) r.points.subList(a, b + 1) to (span.speed == "TRAFFIC_JAM") else null
                }
            }
            spans.forEach { (pts, jam) ->
                val c = if (jam) Color(0xFFFF4D5E) else Color(0xFFFFB547)
                Polyline(points = pts, color = c.copy(alpha = 0.28f), width = 46f, zIndex = 3f)   // brillo
                Polyline(points = pts, color = c, width = 20f, zIndex = 4f)
            }
        }
        destination?.let { d ->
            val dState = remember(d) { MarkerState(d.latLng) }
            Marker(state = dState, title = d.name, zIndex = 5f)
        }
        if (hasLocationPermission && location != null) {
            val car = remember { BitmapDescriptorFactory.fromBitmap(makeCar(ctx)) }
            val car3d = remember { BitmapDescriptorFactory.fromBitmap(makeCar3D(ctx)) }
            LaunchedEffect(progress?.snapped) { progress?.let { markerState.position = it.snapped } }
            val heading = when {
                progress != null -> progress.bearing
                location.hasBearing() && location.hasSpeed() && location.speed > 2f -> location.bearing
                else -> cameraState.position.bearing
            }
            if (is3D) {
                // Carro 3D de pie sobre la vía, visto desde atrás (gira con la diferencia entre tu rumbo y la cámara)
                Marker(
                    state = markerState,
                    icon = car3d,
                    anchor = Offset(0.5f, 0.62f),
                    flat = false,
                    rotation = ((heading - cameraState.position.bearing + 540f) % 360f) - 180f,
                    zIndex = 10f,
                )
            } else {
                // En 2D (norte arriba): el carro visto desde el techo, acostado sobre el mapa
                Marker(
                    state = markerState,
                    icon = car,
                    anchor = Offset(0.5f, 0.5f),
                    flat = true,
                    rotation = heading,
                    zIndex = 10f,
                )
            }
        }
    }
}

/** Carro 3D (renderizado) visto desde atrás y arriba, para la vista inclinada. */
private fun makeCar3D(context: android.content.Context): Bitmap {
    val src = android.graphics.BitmapFactory.decodeResource(context.resources, com.yeison.joylauncher.R.drawable.car_joy_3d)
    val w = (62 * context.resources.displayMetrics.density).toInt().coerceAtLeast(32)
    val h = (w * src.height.toFloat() / src.width).toInt()
    return Bitmap.createScaledBitmap(src, w, h, true)
}

/** Tu carro: Joy blanco visto desde arriba (la imagen trae su sombra), ~32 dp de carro. */
private fun makeCar(context: android.content.Context): Bitmap {
    val src = android.graphics.BitmapFactory.decodeResource(context.resources, com.yeison.joylauncher.R.drawable.car_joy)
    val w = (40 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
    val h = (w * src.height.toFloat() / src.width).toInt()
    return Bitmap.createScaledBitmap(src, w, h, true)
}

/** Círculo azul con borde blanco y flecha blanca (tu ubicación). */
private fun makePuck(): Bitmap {
    val size = 150
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val cx = size / 2f
    p.color = 0x2E4C8DF6
    c.drawCircle(cx, cx, cx, p)
    p.color = 0xFFFFFFFF.toInt()
    c.drawCircle(cx, cx, 44f, p)
    p.color = 0xFF2F7BF5.toInt()
    c.drawCircle(cx, cx, 38f, p)
    p.color = 0xFFFFFFFF.toInt()
    val arrow = android.graphics.Path().apply {
        moveTo(cx, cx - 24f)
        lineTo(cx + 18f, cx + 20f)
        lineTo(cx, cx + 10f)
        lineTo(cx - 18f, cx + 20f)
        close()
    }
    p.strokeJoin = android.graphics.Paint.Join.ROUND
    p.style = android.graphics.Paint.Style.FILL_AND_STROKE
    p.strokeWidth = 4f
    c.drawPath(arrow, p)
    return bmp
}

// ============================== BARRA DE APPS ==============================

@Composable
internal fun AppRail(
    now: Date,
    railApps: List<String>,
    onRemoveApp: (String) -> Unit,
    musicShown: Boolean,
    onHome: () -> Unit,
    onMusic: () -> Unit,
    onApps: () -> Unit,
) {
    val s = rememberSkin()
    val time = remember(now.time / 1000) { SimpleDateFormat("h:mm", Locale("es", "CO")).format(now) }
    Column(
        Modifier
            .width(80.dp)
            .fillMaxHeight()
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(time, color = s.cream, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter)
        Spacer(Modifier.height(5.dp))
        // La consola: un canal hundido con las teclas adentro. Si hay muchas, se encogen lo justo para caber
        BoxWithConstraints(Modifier.weight(1f).width(68.dp)) {
            val add = railApps.size < Prefs.MAX_RAIL
            val count = 3 + railApps.size + if (add) 1 else 0
            val key = ((maxHeight.value - 24f) / count - 11f).coerceIn(38f, 54f).dp
            val round = key * .31f
            fun up(kind: Key) = Modifier.size(key).key(s, kind, round)
            Column(Modifier.fillMaxSize().console(s, 24.dp).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(11.dp, Alignment.CenterVertically)) {
                    Box(up(if (musicShown) Key.UP else Key.ACTIVE).clickable(onClick = onHome), contentAlignment = Alignment.Center) { Art(R.drawable.joy_mapa, "Mapa", Modifier.size(key * .84f)) }
                    Box(up(if (musicShown) Key.ACTIVE else Key.UP).clickable(onClick = onMusic), contentAlignment = Alignment.Center) { Art(R.drawable.joy_audifonos, "Música", Modifier.size(key * .84f)) }
                    railApps.forEach { pkg -> RailAppTile(pkg, up(Key.UP), key, onRemove = { onRemoveApp(pkg) }) }
                    if (add) Box(up(Key.EMPTY).clickable(onClick = onApps), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, "Agregar app a la barra", tint = s.dim, modifier = Modifier.size(26.dp))
                    }
                }
                Box(Modifier.width(38.dp).height(1.5.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, s.line, Color.Transparent))))
                Spacer(Modifier.height(7.dp))
                Box(up(Key.UP).clickable(onClick = onApps), contentAlignment = Alignment.Center) { Art(R.drawable.joy_apps, "Todas las apps", Modifier.size(key * .84f)) }
            }
        }
    }
}

@Composable
private fun ArrowIcon(color: Color, size: Dp = 28.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val p = Path().apply {
            moveTo(12 * s, 2.6f * s)
            lineTo(20 * s, 20 * s)
            lineTo(12 * s, 16.6f * s)
            lineTo(4 * s, 20 * s)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
private fun CircleButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    val s = rememberSkin()
    Box(Modifier.size(52.dp).scenePanel(s, 26.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }
}

/** La calle por donde vas, con su brújula. En pantallas angostas solo el nombre. */
@Composable
internal fun StreetPill(street: String, heading: Float?, max: Dp, modifier: Modifier) {
    val s = rememberSkin(); val wide = max >= 150.dp
    Row(modifier.widthIn(max = max).height(48.dp).scenePanel(s, 24.dp).padding(start = 6.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).compass(s, heading))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(street, color = s.cream, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (heading != null && wide) Text(com.yeison.joylauncher.data.SkinTones.toward(heading), color = s.dim, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Respuestas del asistente en inglés cuando le hablas en inglés. */
private fun toEnglish(es: String): String {
    Regex("^Te faltan (\\d+) minutos y (.+)\\. Llegas a las (.+)$").find(es)?.let { m ->
        val d = m.groupValues[2].replace("kilómetros", "kilometers").replace("metros", "meters").replace(",", ".")
        return "${m.groupValues[1]} minutes and $d to go. You'll arrive at ${m.groupValues[3]}"
    }
    return when {
        es.startsWith("No encontré la app ") -> "I couldn't find the app " + es.removePrefix("No encontré la app ")
        es.startsWith("No encontré ") -> "I couldn't find " + es.removePrefix("No encontré ")
        es.startsWith("Vamos a ") -> "Let's go to " + es.removePrefix("Vamos a ")
        es.startsWith("Poniendo ") -> "Playing " + es.removePrefix("Poniendo ")
        es == "Listo, cancelé la ruta" -> "Done, I canceled the route"
        es == "No hay ninguna ruta activa" -> "There's no active route"
        es == "No tengo Spotify instalado" -> "Spotify isn't installed"
        es == "Listo" -> "Done"
        es.startsWith("No te entendí") -> "Sorry, I didn't get that. You can say: take me to, play music, next song or cancel the route"
        else -> es
    }
}

/** "la primera", "la segunda", "el tercero", "la más cerca", "esa" → posición en la lista. */
private fun ordinalPick(text: String): Int? {
    val t = Actions.norm(text)
    val words = listOf(
        Regex("\\b(primer[oa]?|uno|una|1|first|la mas cerca(na)?|el mas cerca(no)?|esa|ese|esa misma|that one)\\b") to 0,
        Regex("\\b(segund[oa]|dos|2|second)\\b") to 1,
        Regex("\\b(tercer[oa]?|tres|3|third)\\b") to 2,
        Regex("\\b(cuart[oa]|cuatro|4|fourth)\\b") to 3,
        Regex("\\b(quint[oa]|cinco|5|fifth)\\b") to 4,
        Regex("\\b(sext[oa]|seis|6|sixth)\\b") to 5,
    )
    // Solo si la frase es corta (una elección), no una orden nueva
    if (t.split(" ").size > 6) return null
    for ((rx, i) in words.reversed()) if (rx.containsMatchIn(t)) return i
    return null
}

// ============================== LUGARES CERCANOS ==============================

@Composable
internal fun NearbyPanel(title: String, places: List<Place>, distance: (Place) -> String?, onPick: (Place) -> Unit, onClose: () -> Unit) {
    val s = rememberSkin()
    val shape = RoundedCornerShape(28.dp)
    val mint = s.accent
    Column(
        Modifier
            .padding(top = 74.dp, bottom = 14.dp, end = 14.dp)
            .width(320.dp)
            .fillMaxHeight()
            .shadow(24.dp, shape, ambientColor = Color(0x66000000), spotColor = Color(0x66000000))
            .clip(shape)
            .background(s.panel)
            .border(1.dp, s.line, shape)
            .clickable(enabled = false) {}
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)) {
            val t = title.lowercase()
            Icon(
                when {
                    "gasol" in t || "bomba" in t -> Icons.Rounded.LocalGasStation
                    "restaur" in t || "comer" in t || "comida" in t -> Icons.Rounded.Restaurant
                    else -> Icons.Rounded.Place
                },
                null, tint = mint, modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("CERCA DE TI · ${places.size}", color = s.dim, fontSize = 11.sp, letterSpacing = 1.5.sp, lineHeight = 13.sp)
                Text(title.ifBlank { "Lugares" }, color = s.cream, fontSize = 18.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(s.hill).clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Close, "Cerrar", tint = s.dim, modifier = Modifier.size(18.dp)) }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(places.size) { i ->
                val p = places[i]
                val first = i == 0
                val rs = RoundedCornerShape(18.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(rs)
                        .background(s.hill)
                        .border(1.dp, if (first) s.accent else Color.Transparent, rs)
                        .clickable { onPick(p) }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(if (first) s.fill else s.panel),
                        contentAlignment = Alignment.Center
                    ) { Text("${i + 1}", color = if (first) s.ink else s.cream, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = s.cream, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.address, color = s.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    distance(p)?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(it, color = s.cream, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Text("Toca uno para marcar la ruta", color = s.dim, fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ============================== VELOCIDAD / CLIMA / GEMINI ==============================

@Composable
private fun MessageCard(m: Messages.Msg, onReply: () -> Unit, onClose: () -> Unit) {
    val s = rememberSkin()
    Column(
        Modifier
            .fillMaxWidth()
            .scenePanel(s, 22.dp)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF25D366)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Chat, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(m.sender, color = s.cream, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(m.app, color = s.dim, fontSize = 12.sp)
            }
            Icon(
                Icons.Rounded.Close, "Cerrar", tint = s.dim,
                modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(6.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(m.text, color = s.cream, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
        if (m.reply != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(s.well)
                    .clickable(onClick = onReply)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Mic, null, tint = s.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Responder por voz", color = s.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun FasterRouteCard(minutes: Int, onTake: () -> Unit, onClose: () -> Unit) {
    val s = rememberSkin()
    Row(
        Modifier.fillMaxWidth().scenePanel(s, 22.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.AltRoute, null, tint = s.accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Ruta $minutes min más rápida", color = s.cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Hay tráfico en la ruta actual", color = s.dim, fontSize = 12.sp)
        }
        Text(
            "Tomar", color = s.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(s.fill).clickable(onClick = onTake)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Icon(Icons.Rounded.Close, "Cerrar", tint = s.dim,
            modifier = Modifier.padding(start = 6.dp).size(30.dp).clip(CircleShape).clickable(onClick = onClose).padding(5.dp))
    }
}

@Composable
internal fun UpdateCard(tag: String, downloading: Boolean, percent: Int, error: String?, onUpdate: () -> Unit) {
    val s = rememberSkin()
    Row(
        Modifier
            .fillMaxWidth()
            .scenePanel(s, 22.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.SystemUpdate, null, tint = s.accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (downloading) "Descargando $percent%" else "Versión nueva $tag", color = s.cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(error ?: "Se instala encima, sin perder nada", color = s.dim, fontSize = 12.sp, maxLines = 2)
        }
        if (!downloading) {
            Spacer(Modifier.width(8.dp))
            Text(
                "Actualizar", color = s.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(s.fill).clickable(onClick = onUpdate)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
internal fun SpeedWeather(parts: com.yeison.joylauncher.data.Board.Parts, onWidth: (Int) -> Unit, speed: Int, limit: Int?, weather: Weather?, now: Date, tripMinutes: Int?, modifier: Modifier) {
    val s = rememberSkin()
    val over = limit != null && speed > limit + 5
    val es = Locale("es", "CO")
    val hora = remember(now.time / 1000) { SimpleDateFormat("h:mm", es).format(now) }
    val ampm = remember(now.time / 60000) { SimpleDateFormat("a", es).format(now).replace(".", "").replace(" ", "").lowercase() }
    val fecha = remember(now.time / 60000) { SimpleDateFormat("EEE d MMM", es).format(now).replace(".", "").replaceFirstChar { it.uppercase() } }
    Row(modifier.onSizeChanged { onWidth(it.width) }, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        // Velocímetro de aguja
        Box {
        SpeedDial(86.dp, speed, over)
        // Señal de límite de velocidad (como las de la calle)
        if (limit != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 9.dp, y = (-11).dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(4.dp, Color(0xFFE53935), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("$limit", color = Color(0xFF111111), fontSize = if (limit >= 100) 12.sp else 14.sp, fontWeight = FontWeight.Black)
            }
        }
        }
        // Tablero: hora real · clima · tiempo del viaje, en una sola tarjeta de vidrio
        Row(
            Modifier
                .height(80.dp)
                .scenePanel(s, 22.dp, listOf(com.yeison.joylauncher.data.Topo.Peak(.82f, .86f, 65f, 1f), com.yeison.joylauncher.data.Topo.Peak(.1f, .1f, 46f, .5f)), show = .34f)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Hora
            Column(verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(hora, color = s.cream, fontSize = 31.sp, fontWeight = FontWeight.SemiBold, lineHeight = 31.sp, fontFamily = Neon.letter)
                    Spacer(Modifier.width(3.dp))
                    Text(ampm, color = s.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, modifier = Modifier.padding(bottom = 3.dp))
                }
                Text(fecha, color = s.dim, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1)
            }
            // Clima
            if (weather != null && parts.weather) {
                Spacer(Modifier.width(8.dp))
                val minute = remember(now.time / 60000) { java.util.Calendar.getInstance().apply { time = now }.let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) } }
                Row(Modifier.fillMaxHeight().sunArc(s, minute).padding(start = 17.dp, end = 15.dp, top = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(43.dp).weatherArt(weather.code, weather.isDay))
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text("${weather.tempC}°", color = s.cream, fontSize = 23.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp, fontFamily = Neon.letter)
                        if (parts.label) Text(weather.label, color = s.dim, fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1)
                    }
                }
            }
            // Tiempo del viaje (solo cuando vas con ruta)
            if (tripMinutes != null) {
                DashDivider()
                Column {
                    val h = tripMinutes / 60; val m = tripMinutes % 60
                    Text(if (h > 0) "${h}h ${m}m" else "$m min", color = s.accent, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp, fontFamily = Neon.letter)
                    Text("de viaje", color = s.dim, fontSize = 11.sp, fontFamily = Neon.letter)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AssistantBar(
    listening: Boolean,
    heard: String,
    message: String?,
    wakeOn: Boolean,
    wakeReady: Boolean,
    wakeInfo: String?,
    onToggleWake: () -> Unit,
    onMic: () -> Unit,
    onHome: () -> Unit,
    onNearby: (String) -> Unit,
    modifier: Modifier,
) {
    val s = rememberSkin()
    // El botón que acabas de pedir, tocando o hablando: se ilumina unos segundos
    var chosen by remember { mutableStateOf(-1) }
    var going by remember { mutableStateOf(0) }
    val said = rememberUpdatedState(heard)
    var wasListening by remember { mutableStateOf(false) }
    LaunchedEffect(listening) {
        if (listening) { wasListening = true; chosen = -1; going = 0 }
        else if (wasListening) { wasListening = false; if (said.value.isNotBlank()) { chosen = com.yeison.joylauncher.data.JoyScene.chip(said.value); going++ } }
    }
    LaunchedEffect(going) { if (going > 0) { delay(4000); going = 0; chosen = -1 } }
    val motion = rememberSceneMotion(listening)
    fun pick(i: Int, act: () -> Unit) { chosen = i; going++; act() }
    val pill = RoundedCornerShape(40.dp)
    BoxWithConstraints(modifier.widthIn(max = 400.dp).fillMaxWidth()) {
        val tight = maxWidth < 380.dp
        val label = if (listening) "TE ESCUCHO" else "JOY"
        val idle = !listening && message == null && !(wakeOn && wakeInfo != null)
        val text = when {
            listening -> if (heard.isNotBlank()) "“$heard”" else if (tight) "Dime…" else "Dime a dónde vamos…"
            message != null -> message
            wakeOn && wakeInfo != null -> wakeInfo
            else -> if (tight) "¿A dónde vamos?" else "¿A dónde vamos, Yeison?"
        }
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(80.dp)
                    .shadow(14.dp, pill, ambientColor = Color(0x66000000), spotColor = Color(0x66000000))
                    .scenePanel(s, 40.dp, listOf(com.yeison.joylauncher.data.Topo.Peak(.86f, .5f, 88f, 1.5f), com.yeison.joylauncher.data.Topo.Peak(.38f, 1.05f, 58f, .6f), com.yeison.joylauncher.data.Topo.Peak(.07f, .14f, 42f, .4f)), 11, .6f)
                    .combinedClickable(onClick = onMic, onLongClick = onToggleWake)
                    .padding(start = 26.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = s.accent, fontSize = 11.sp, letterSpacing = 2.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter)
                        if (wakeOn && wakeReady && !listening) {
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.size(6.dp).clip(CircleShape).background(s.accent))
                        }
                    }
                    // Con la letra del celular en grande no cabía y salía "¿A dónde vamo…": se encoge lo justo
                    var fit by remember(text, tight) { mutableStateOf(1f) }
                    Text(text, color = s.cream, fontSize = (if (idle) 19.sp else 15.sp) * fit, lineHeight = if (idle) 23.sp else 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter,
                        maxLines = if (idle) 1 else 2, overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow && fit > .72f) fit -= .06f })
                    if (idle) Text("Toca y dime el lugar", color = s.dim, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                MicButton(74.dp, listening, null, if (listening) "Dejar de escuchar" else "Hablar", motion)
            }
            Spacer(Modifier.height(8.dp))
            // Accesos rápidos
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fun lit(i: Int) = if (chosen < 0) 0 else if (chosen == i) 1 else -1
                val chip = Modifier.weight(1f).height(48.dp)
                SceneChip("Casa", "Ir ya", JoyHouse, lit(0), chip) { pick(0, onHome) }
                SceneChip("Gasolina", "Cerca", JoyPump, lit(1), chip) { pick(1) { onNearby("gasolineras") } }
                SceneChip("Comer", "Cerca", JoyFork, lit(2), chip) { pick(2) { onNearby("restaurantes") } }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RailAppTile(pkg: String, modifier: Modifier, size: Dp, onRemove: () -> Unit) {
    val context = LocalContext.current
    val icon = remember(pkg) {
        runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(128, 128) }.getOrNull()
    } ?: return
    Box(modifier.combinedClickable(onClick = { Apps.launch(context, pkg) }, onLongClick = onRemove), contentAlignment = Alignment.Center) {
        Image(icon.asImageBitmap(), null, modifier = Modifier.size(size * .72f).clip(RoundedCornerShape(size * .22f)))
    }
}

// ============================== MÚSICA ==============================

/**
 * Barra de música: lee lo que suena en Spotify (o cualquier app) sin conectarse a ninguna cuenta.
 * Escucha los cambios aquí adentro: cambiar de canción no vuelve a dibujar el mapa.
 */
@Composable
internal fun MediaCard(media: MediaHub, navigating: Boolean, width: Dp) {
    val s = rememberSkin()
    val context = LocalContext.current
    val np by media.state.collectAsState()
    val hasAccess by media.hasAccess.collectAsState()
    val mode = com.yeison.joylauncher.media.MusicBar.mode(hasAccess, np.title, navigating)
    if (mode == com.yeison.joylauncher.media.MusicBar.Mode.HIDDEN) return
    val base = Modifier.scenePanel(s, 18.dp)

    if (mode == com.yeison.joylauncher.media.MusicBar.Mode.ASK_ACCESS || mode == com.yeison.joylauncher.media.MusicBar.Mode.IDLE) {
        Row(
            Modifier
                .width(minOf(width, 290.dp))
                .height(50.dp)
                .then(base)
                .clickable {
                    if (hasAccess) Apps.launch(context, Apps.SPOTIFY)
                    else runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                .padding(start = 5.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(40.dp).key(s, Key.UP, 13.dp), contentAlignment = Alignment.Center) { Art(R.drawable.joy_audifonos, null, Modifier.size(28.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (hasAccess) "Poner música" else "Activar la música", color = s.cream, fontSize = 14.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (hasAccess) "Abrir Spotify" else "Toca para dar permiso", color = s.dim, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (hasAccess && width >= 270.dp) Box(Modifier.padding(horizontal = 8.dp).size(76.dp, 28.dp).waves(s, "Joy") { 0f })
            Knob(40.dp, Icons.Rounded.PlayArrow, "Abrir la música", null)
        }
        return
    }

    val compact = mode == com.yeison.joylauncher.media.MusicBar.Mode.COMPACT
    var fraction by remember { mutableStateOf(0f) }
    LaunchedEffect(np.title, np.isPlaying, np.durationMs) {
        fun read() = if (np.durationMs > 0) (media.currentPosition().toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f
        fraction = read()
        while (np.isPlaying && np.durationMs > 0) { delay(1000); fraction = read() }   // en pausa no gasta
    }
    Row(
        Modifier
            .width(width)
            .height(if (compact) 50.dp else 58.dp)
            .then(base)
            .padding(start = 6.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // La carátula, en su marco
        Box(
            Modifier
                .size(if (compact) 40.dp else 46.dp)
                .key(s, Key.UP, 13.dp)
                .clickable { Apps.launch(context, np.packageName.ifBlank { Apps.SPOTIFY }) }
                .padding(1.5.dp),
            contentAlignment = Alignment.Center
        ) {
            val art = np.art
            if (art != null) {
                val img = remember(art) { art.asImageBitmap() }
                Image(img, "Abrir la app de música", contentScale = ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(11.5.dp)))
            } else Art(R.drawable.joy_audifonos, "Abrir la app de música", Modifier.size(if (compact) 26.dp else 32.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(np.title, color = s.cream, fontSize = if (compact) 13.5.sp else 15.sp, lineHeight = if (compact) 15.sp else 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Sin duración (una emisora) no hay avance que mostrar: va el artista
            if (np.durationMs > 0) {
                Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
                Box(Modifier.fillMaxWidth().height(if (compact) 18.dp else 22.dp).waves(s, np.title + np.artist) { fraction })
            } else if (np.artist.isNotBlank()) Text(np.artist, color = s.dim, fontSize = 12.sp, lineHeight = 15.sp, fontFamily = Neon.letter,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        // Los controles, en su canal hundido; el play sobresale
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().padding(vertical = if (compact) 2.dp else 3.dp).console(s, 20.dp))
            Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (width >= 280.dp) MediaButton(Icons.Rounded.SkipPrevious, "Anterior", 38.dp) { media.previous() } else Spacer(Modifier.width(3.dp))
                Knob(if (compact) 40.dp else 44.dp, if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pausar" else "Reproducir", { media.playPause() })
                MediaButton(Icons.Rounded.SkipNext, "Siguiente", 38.dp) { media.next() }
            }
        }
    }
}

@Composable
private fun MediaButton(icon: ImageVector, label: String, size: Dp = 56.dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = rememberSkin().cream, modifier = Modifier.size(size * 0.62f))
    }
}

// ============================== CAJÓN DE APPS ==============================

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppDrawer(pinned: List<String>, onTogglePin: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { Apps.loadAll(context) }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xF5000000))
            .padding(horizontal = 40.dp, vertical = 32.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Apps", color = JoyColors.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text("Mantén presionada una app para ponerla o quitarla de la barra", color = JoyColors.TextDim, fontSize = 13.sp)
            }
            CircleButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, "Cerrar", tint = rememberSkin().cream, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(apps, key = { it.packageName }) { app ->
                val isPinned = app.packageName in pinned
                Column(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isPinned) Color(0x228AB4F8) else Color.Transparent)
                        .combinedClickable(
                            onClick = {
                                onClose()
                                Apps.launch(context, app.packageName)
                            },
                            onLongClick = { onTogglePin(app.packageName) }
                        )
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(app.icon.asImageBitmap(), null, modifier = Modifier.size(58.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(app.label, color = JoyColors.TextSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isPinned) Text("En la barra", color = JoyColors.Accent, fontSize = 11.sp)
                }
            }
        }
    }
}

// ============================== BÚSQUEDA Y RUTA ==============================

@Composable
private fun SearchScreen(near: LatLng?, onClose: () -> Unit, onPicked: (Place) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val searchContext = LocalContext.current
    var editRef by remember { mutableStateOf<android.widget.EditText?>(null) }
    fun hideKeyboard() {
        val v = editRef ?: return
        (v.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(v.windowToken, 0)
        v.clearFocus()
    }

    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(350)
        loading = true
        results = com.yeison.joylauncher.data.OfflineTrip.suggest(searchContext, query, near)
        error = if (results.isEmpty() && Nav.lastError != null) "No se pudo buscar. Revisa internet o que la clave tenga Places API (New)." else null
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xF7000000))
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleButton(onClick = onClose) {
                Icon(Icons.Rounded.ArrowBack, "Volver", tint = rememberSkin().cream, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Row(
                Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(Pill)
                    .background(JoyColors.CardSolid)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = JoyColors.TextDim, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                // Campo nativo para que el teclado NO ocupe toda la pantalla en horizontal
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        android.widget.EditText(ctx).apply {
                            background = null
                            setPadding(0, 0, 0, 0)
                            setTextColor(0xFFE8EAED.toInt())
                            setHintTextColor(0xFF9AA0A6.toInt())
                            hint = "¿A dónde vamos?"
                            textSize = 18f
                            isSingleLine = true
                            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or
                                android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                                android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
                            addTextChangedListener(object : android.text.TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                                override fun afterTextChanged(s: android.text.Editable?) { query = s?.toString() ?: "" }
                            })
                            setOnEditorActionListener { _, _, _ -> hideKeyboard(); true }
                            editRef = this
                            requestFocus()
                            postDelayed({
                                (ctx.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                                    .showSoftInput(this, 0)
                            }, 250)
                        }
                    },
                    update = { if (it.text.toString() != query) it.setText(query) },
                    modifier = Modifier.weight(1f)
                )
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close, "Borrar", tint = JoyColors.TextDim,
                        modifier = Modifier
                            .size(22.dp)
                            .clickable { query = "" }
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        error?.let { Text(it, color = Color(0xFFF28B82), fontSize = 14.sp, modifier = Modifier.padding(bottom = 10.dp)) }
        if (loading && results.isEmpty()) Text("Buscando…", color = JoyColors.TextDim, fontSize = 15.sp)
        if (results.isNotEmpty()) Text(
            "Toca \"Buscar\" en el teclado para esconderlo y ver todas",
            color = JoyColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(results.size) { i ->
                val sug = results[i]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            hideKeyboard()
                            scope.launch {
                                loading = true
                                val p = com.yeison.joylauncher.data.OfflineTrip.open(sug)
                                loading = false
                                if (p != null) onPicked(p) else error = "No se pudo abrir ese lugar."
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(JoyColors.Control),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Place, null, tint = JoyColors.Accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(sug.title, color = JoyColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (sug.subtitle.isNotBlank()) Text(sug.subtitle, color = JoyColors.TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TripBar(
    status: String?,
    place: Place,
    route: RouteInfo?,
    progress: Progress?,
    tripTotal: Double,
    voiceOn: Boolean,
    onVoice: () -> Unit,
    onNextVoice: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier,
) {
    val s = rememberSkin()
    // Lo que falta, en vivo: distancia por la ruta y tiempo proporcional con tráfico
    val remainingM = progress?.remainingMeters ?: route?.meters?.toDouble()
    val remainingS = if (route != null && remainingM != null && route.meters > 0)
        (route.seconds * (remainingM / route.meters)).toInt() else null
    val minutes = remainingS?.let { (it + 59) / 60 }
    val eta = remainingS?.let {
        SimpleDateFormat("h:mm a", Locale("es", "CO")).format(Date(System.currentTimeMillis() + it * 1000L))
    }
    // Avance sobre el viaje completo (desde donde arrancaste), no sobre el último recálculo
    val total = maxOf(tripTotal, route?.meters?.toDouble() ?: 0.0)
    val done = if (total > 0 && remainingM != null) (1f - (remainingM / total).toFloat()).coerceIn(0f, 1f) else 0f
    val etaTime = remainingS?.let { Date(System.currentTimeMillis() + it * 1000L) }
    val etaClock = etaTime?.let { SimpleDateFormat("h:mm", Locale("es", "CO")).format(it) }
    val etaAmPm = etaTime?.let { SimpleDateFormat("a", Locale("es", "CO")).format(it) }
    val distText = remainingM?.let { RouteGeometry.formatDistance(it) }
    val distNum = distText?.substringBeforeLast(' ')
    val distUnit = distText?.substringAfterLast(' ', "")

    // Diseño: el tiempo que falta en grande dentro de un anillo que se llena con el viaje
    val mint = s.accent
    val dim = s.dim
    val sub = s.dim
    val shape = RoundedCornerShape(28.dp)
    val ring by androidx.compose.animation.core.animateFloatAsState(
        done, androidx.compose.animation.core.tween(900), label = "ring"
    )
    // En el último minuto el anillo late suavecito
    var beat by remember { mutableStateOf(0f) }
    val lastMin = minutes != null && minutes <= 1
    LaunchedEffect(lastMin) {
        if (!lastMin) { beat = 0f; return@LaunchedEffect }
        val start = withFrameNanos { it }
        while (true) withFrameNanos { t ->
            val ph = ((t - start) / 1_000_000f / 700f) % 2f
            beat = if (ph < 1f) ph else 2f - ph
        }
    }
    Column(
        modifier
            .width(330.dp)
            .shadow(24.dp, shape, ambientColor = Color(0x66000000), spotColor = Color(0x66000000))
            .scenePanel(s, 28.dp, listOf(com.yeison.joylauncher.data.Topo.Peak(.8f, .3f, 90f, 1.2f), com.yeison.joylauncher.data.Topo.Peak(.1f, .95f, 60f, .7f)), 17, .32f)
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(124.dp).graphicsLayer { val k = 1f + 0.035f * beat; scaleX = k; scaleY = k },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val sw = 10.dp.toPx()
                    val inset = sw / 2 + 3.dp.toPx()
                    val arc = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                    val tl = Offset(inset, inset)
                    drawArc(s.line, 0f, 360f, false, tl, arc,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                    if (minutes != null) {
                        val sweep = 360f * ring.coerceIn(0.01f, 1f)
                        drawArc(s.fill, -90f, sweep, false, tl, arc,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        val ang = Math.toRadians((-90f + sweep).toDouble())
                        val r = arc.width / 2
                        val c = Offset(center.x + (r * kotlin.math.cos(ang)).toFloat(), center.y + (r * kotlin.math.sin(ang)).toFloat())
                        drawCircle(s.panel, 7.dp.toPx(), c)
                        drawCircle(s.fill, 7.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                    }
                    drawCircle(s.panel, arc.width / 2 - sw / 2 - 4.dp.toPx(), center)
                }
                if (minutes == null) {
                    CircularProgressIndicator(color = mint, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val h = minutes / 60; val m = minutes % 60
                        Text(
                            if (h > 0) "$h:${m.toString().padStart(2, '0')}" else "$minutes",
                            color = s.cream,
                            fontSize = if (h > 0) 36.sp else if (minutes >= 100) 42.sp else 56.sp,
                            lineHeight = 56.sp, fontWeight = FontWeight.Medium, letterSpacing = (-2).sp
                        )
                        Text(if (h > 0) "HORAS" else "MIN", color = mint, fontSize = 11.sp, letterSpacing = 2.5.sp, lineHeight = 12.sp)
                    }
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("LLEGADA", color = dim, fontSize = 11.sp, letterSpacing = 1.5.sp, lineHeight = 13.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(etaClock ?: "--", color = s.cream, fontSize = 24.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp)
                    Spacer(Modifier.width(4.dp))
                    Text((etaAmPm ?: "").replace(".", "").replace(" ", "").lowercase(), color = sub, fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 4.dp))
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(s.line))
                Spacer(Modifier.height(10.dp))
                Text("DISTANCIA", color = dim, fontSize = 11.sp, letterSpacing = 1.5.sp, lineHeight = 13.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(distNum ?: "--", color = s.cream, fontSize = 24.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp)
                    Spacer(Modifier.width(4.dp))
                    Text(distUnit ?: "", color = sub, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Place, null, tint = s.red, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (minutes == null) (status ?: "Calculando ruta…") else if (route?.offline == true) "Sin internet · " + place.name else place.name,
                color = s.cream, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (minutes != null) {
                Spacer(Modifier.width(8.dp))
                Text("${(done * 100).toInt()}%", color = dim, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        // Barra segmentada: voz · guardar · terminar
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(s.well).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(14.dp))
                    .combinedClickable(onClick = onVoice, onLongClick = onNextVoice),
                contentAlignment = Alignment.Center
            ) {
                Icon(if (voiceOn) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                    if (voiceOn) "Silenciar voz" else "Activar voz",
                    tint = if (voiceOn) s.cream else s.dim, modifier = Modifier.size(22.dp))
            }
            Box(Modifier.width(1.dp).height(24.dp).background(s.line))
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onSave),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.FavoriteBorder, "Guardar lugar", tint = s.cream, modifier = Modifier.size(22.dp)) }
            Box(Modifier.width(1.dp).height(24.dp).background(s.line))
            Row(
                Modifier.weight(1.4f).height(46.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onCancel),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Close, null, tint = s.red, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Terminar", color = s.red, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun TripStat(label: String, value: String, unit: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Color(0xFF8C96A6), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = Color.White, fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            if (unit.isNotBlank()) {
                Spacer(Modifier.width(4.dp))
                Text(unit, color = Color(0xFFAEB7C4), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 3.dp))
            }
        }
    }
}

@Composable
internal fun ManeuverBanner(step: com.yeison.joylauncher.data.Step?, meters: Double) {
    val s = rememberSkin()
    Row(
        Modifier
            .fillMaxWidth()
            .scenePanel(s, 24.dp, listOf(com.yeison.joylauncher.data.Topo.Peak(.9f, .2f, 70f, 1.1f), com.yeison.joylauncher.data.Topo.Peak(.45f, 1f, 50f, .6f)), 21, .4f)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Knob(58.dp, maneuverIcon(step?.maneuver), "Próximo giro", null)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(RouteGeometry.formatDistance(meters), color = s.cream, fontSize = 26.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, fontFamily = Neon.letter)
            Text(
                step?.instruction?.ifBlank { null } ?: "Sigue derecho hasta tu destino",
                color = s.dim, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun maneuverIcon(m: String?): ImageVector = when (m) {
    "TURN_LEFT" -> Icons.Rounded.TurnLeft
    "TURN_RIGHT" -> Icons.Rounded.TurnRight
    "TURN_SLIGHT_LEFT" -> Icons.Rounded.TurnSlightLeft
    "TURN_SLIGHT_RIGHT" -> Icons.Rounded.TurnSlightRight
    "TURN_SHARP_LEFT" -> Icons.Rounded.TurnSharpLeft
    "TURN_SHARP_RIGHT" -> Icons.Rounded.TurnSharpRight
    "UTURN_LEFT" -> Icons.Rounded.UTurnLeft
    "UTURN_RIGHT" -> Icons.Rounded.UTurnRight
    "RAMP_LEFT" -> Icons.Rounded.RampLeft
    "RAMP_RIGHT" -> Icons.Rounded.RampRight
    "FORK_LEFT" -> Icons.Rounded.ForkLeft
    "FORK_RIGHT" -> Icons.Rounded.ForkRight
    "MERGE" -> Icons.Rounded.Merge
    "ROUNDABOUT_LEFT" -> Icons.Rounded.RoundaboutLeft
    "ROUNDABOUT_RIGHT" -> Icons.Rounded.RoundaboutRight
    else -> Icons.Rounded.Straight
}

// ============================== AJUSTES ==============================

@Composable
private fun SettingsPanel(
    wakeStatus: String,
    wakeHeard: String,
    micResult: String?,
    onMicTest: () -> Unit,
    trafficLabel: String,
    onTraffic: () -> Unit,
    buildingsLabel: String,
    onBuildings: () -> Unit,
    voiceChannelLabel: String,
    onVoiceChannel: () -> Unit,
    gpsStatus: String,
    onGpsFix: () -> Unit,
    onSendTrip: () -> Unit,
    sensLabel: String,
    onSens: () -> Unit,
    spotifyLabel: String,
    onSpotify: () -> Unit,
    voiceLabel: String,
    onNextVoice: () -> Unit,
    onTestVoice: () -> Unit,
    naturalVoice: @Composable () -> Unit,
    wakeOn: Boolean,
    onToggleWake: () -> Unit,
    onClose: () -> Unit,
    extras: @Composable () -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .width(460.dp)
                .padding(vertical = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(JoyColors.CardSolid)
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ajustes", color = JoyColors.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                CircleButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, "Cerrar", tint = rememberSkin().cream, modifier = Modifier.size(22.dp))
                }
            }
            // Voz
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Voz de la guía", color = JoyColors.TextDim, fontSize = 13.sp)
                naturalVoice()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.RecordVoiceOver, null, tint = JoyColors.Accent, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(voiceLabel, color = JoyColors.Text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsButton("Cambiar voz", Icons.Rounded.SkipNext, primary = true, onClick = onNextVoice)
                    SettingsButton("Probar", Icons.Rounded.VolumeUp, primary = false, onClick = onTestVoice)
                }
            }
            val freeMap = com.yeison.joylauncher.data.FreeMap.available(LocalContext.current)
            if (!freeMap) SettingsButton(trafficLabel, Icons.Rounded.Traffic, primary = false, onClick = onTraffic)
            if (freeMap) {
                val ctxS = LocalContext.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsButton("Carro −", Icons.Rounded.ZoomOut, primary = false) {
                        val p = Prefs(ctxS); p.carScale = (p.carScale / 1.25f).coerceAtLeast(9f)
                    }
                    SettingsButton("Carro +", Icons.Rounded.ZoomIn, primary = false) {
                        val p = Prefs(ctxS); p.carScale = (p.carScale * 1.25f).coerceAtMost(45f)
                    }
                }
                Text("Tamaño del carro en el mapa", color = JoyColors.TextDim, fontSize = 12.sp)
            }
            SettingsButton(voiceChannelLabel, Icons.Rounded.VolumeUp, primary = false, onClick = onVoiceChannel)
            Text("Si no oyes la voz, toca este botón para cambiar el canal (y prueba)", color = JoyColors.TextDim, fontSize = 12.sp)
            // GPS
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF202226))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("GPS", color = JoyColors.TextDim, fontSize = 13.sp)
                Text(gpsStatus, color = if (gpsStatus.contains("⚠") || gpsStatus.startsWith("No")) Color(0xFFF6AEA9) else JoyColors.Text, fontSize = 14.sp)
                if (gpsStatus.contains("APROXIMADA") || gpsStatus.startsWith("No"))
                    SettingsButton("Arreglar permiso de ubicación", Icons.Rounded.MyLocation, primary = true, onClick = onGpsFix)
                TripRecorder(onSendTrip)
            }
            extras()
            // Diagnóstico
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF202226))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Mapa: OpenFreeMap © OpenMapTiles © OpenStreetMap", color = JoyColors.TextDim, fontSize = 11.sp)
            }
        }
    }
}

/** Casa/Trabajo, mensajes, velocidad, mapas sin internet, actualizaciones y arranque. */
@Composable
private fun ExtrasSettings(here: LatLng?, streetName: String?, routePoints: List<LatLng>?, freeMap: Boolean, onGo: (Place) -> Unit = {}, onHello: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    var tick by remember { mutableStateOf(0) }
    val home = remember(tick) { Favorites.get(ctx, Favorites.Kind.HOME) }
    val work = remember(tick) { Favorites.get(ctx, Favorites.Kind.WORK) }
    var readMsgs by remember { mutableStateOf(prefs.readMessages) }
    var speedAlert by remember { mutableStateOf(prefs.speedAlert) }
    val offline by OfflineMaps.state.collectAsState()
    val upd by Updater.state.collectAsState()
    fun toast(t: String) = android.widget.Toast.makeText(ctx, t, android.widget.Toast.LENGTH_SHORT).show()
    @Composable
    fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF202226)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = {
                Text(title, color = JoyColors.TextDim, fontSize = 13.sp)
                content()
            }
        )
    }

    Section("Lugares favoritos") {
        Text("Casa: " + (home?.address?.ifBlank { "guardada" } ?: "sin guardar"), color = JoyColors.Text, fontSize = 14.sp)
        Text("Trabajo: " + (work?.address?.ifBlank { "guardado" } ?: "sin guardar"), color = JoyColors.Text, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsButton("Aquí es mi casa", Icons.Rounded.Home, primary = true) {
                if (here == null) toast("Todavía no tengo tu ubicación")
                else { Favorites.save(ctx, Favorites.Kind.HOME, here, streetName ?: ""); tick++; toast("Casa guardada") }
            }
            SettingsButton("Aquí es mi trabajo", Icons.Rounded.Work, primary = false) {
                if (here == null) toast("Todavía no tengo tu ubicación")
                else { Favorites.save(ctx, Favorites.Kind.WORK, here, streetName ?: ""); tick++; toast("Trabajo guardado") }
            }
        }
        Text("Después solo di: “Oye Joy, llévame a la casa”. También: “guarda el destino como trabajo”.", color = JoyColors.TextDim, fontSize = 12.sp)

        // Lugares con nombre propio
        val customs = remember(tick) { Favorites.customs(ctx) }
        Text("Mis lugares", color = JoyColors.TextDim, fontSize = 13.sp)
        if (customs.isEmpty()) Text("Todavía no tienes lugares guardados.", color = JoyColors.Text, fontSize = 14.sp)
        customs.forEach { f ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF202226))
                    .clickable { onGo(Place(f.name, f.address, f.latLng)) }   // tocar el lugar = ir allá
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Favorite, null, tint = Color(0xFFFF6B8B), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.name, color = JoyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (f.address.isNotBlank()) Text(f.address, color = JoyColors.TextDim, fontSize = 12.sp, maxLines = 1)
                }
                Icon(Icons.Rounded.DeleteOutline, "Borrar", tint = JoyColors.TextDim,
                    modifier = Modifier.size(36.dp).clip(CircleShape).clickable { Favorites.deleteCustom(ctx, f.name); tick++; toast("Borrado") }.padding(6.dp))
            }
        }
        var newName by remember { mutableStateOf("") }
        androidx.compose.material3.OutlinedTextField(
            value = newName, onValueChange = { newName = it }, singleLine = true,
            label = { Text("Nombre (ej: Casa de mis papás)") },
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                cursorColor = Color(0xFF7CC4FF),
                focusedBorderColor = Color(0xFF7CC4FF), unfocusedBorderColor = Color(0xFF5A6272),
                focusedLabelColor = Color(0xFF7CC4FF), unfocusedLabelColor = Color(0xFF9AA3B2),
                focusedContainerColor = Color(0xFF14171C), unfocusedContainerColor = Color(0xFF14171C)
            ),
            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 17.sp),
            modifier = Modifier.fillMaxWidth()
        )
        SettingsButton("Guardar mi ubicación con ese nombre", Icons.Rounded.AddLocationAlt, primary = true) {
            when {
                newName.isBlank() -> toast("Escribe un nombre primero")
                here == null -> toast("Todavía no tengo tu ubicación")
                else -> { Favorites.saveCustom(ctx, newName, here, streetName ?: ""); toast("Guardado: $newName"); newName = ""; tick++ }
            }
        }
        Text("Toca un lugar para ir. También puedes dejar presionado el mapa o tocar ♡ en el viaje para guardar. Por voz: estando allá di “Oye Joy, guarda aquí como la casa de mis papás”. Luego: “Oye Joy, llévame a la casa de mis papás”.", color = JoyColors.TextDim, fontSize = 12.sp)
    }

    var mapTheme by remember { mutableStateOf(prefs.mapTheme) }
    Section("Mapa") {
        SettingsButton(
            when (mapTheme) { "day" -> "Mapa: siempre de día"; "night" -> "Mapa: siempre de noche"; else -> "Mapa: automático (día / noche)" },
            if (mapTheme == "night") Icons.Rounded.DarkMode else Icons.Rounded.LightMode, primary = true
        ) {
            mapTheme = when (mapTheme) { "auto" -> "day"; "day" -> "night"; else -> "auto" }
            prefs.mapTheme = mapTheme
        }
        Text("Automático: claro de 6 a. m. a 6 p. m. y oscuro de noche.", color = JoyColors.TextDim, fontSize = 12.sp)
        var routeColor by remember { mutableStateOf(prefs.routeColor) }
        val order = listOf("ice", "pearl", "mint", "lavender")
        val names = mapOf("ice" to "azul", "pearl" to "blanco perla", "mint" to "menta suave", "lavender" to "lavanda suave")
        SettingsButton("Color de la ruta: " + (names[routeColor] ?: "azul"), Icons.Rounded.Palette, primary = false) {
            routeColor = order[(order.indexOf(routeColor) + 1) % order.size]
            prefs.routeColor = routeColor
        }
        Text("Toca para probar otro color. Se cambia al instante en el mapa.", color = JoyColors.TextDim, fontSize = 12.sp)
    }

    Section("Mensajes y avisos") {
        SettingsButton(if (readMsgs) "Leer mensajes de WhatsApp: sí" else "Leer mensajes de WhatsApp: no", Icons.Rounded.Chat, primary = readMsgs) {
            readMsgs = !readMsgs; prefs.readMessages = readMsgs
        }
        Text("Lee en voz alta lo que te llega por WhatsApp y Telegram. Para responder di: “Oye Joy, respóndele que voy en camino”. Usa el mismo “Acceso a notificaciones” de la música.", color = JoyColors.TextDim, fontSize = 12.sp)
        SettingsButton(if (speedAlert) "Aviso de velocidad y fotomultas: sí" else "Aviso de velocidad y fotomultas: no", Icons.Rounded.Speed, primary = speedAlert) {
            speedAlert = !speedAlert; prefs.speedAlert = speedAlert
        }
        Text("El límite sale cuando la calle lo tiene registrado (OpenStreetMap). Las cámaras son las que publica la Agencia Nacional de Seguridad Vial. Si ves otra, di al pasar: “aquí hay una cámara”. Si ya no está: “quita la cámara”.", color = JoyColors.TextDim, fontSize = 12.sp)
    }

    if (freeMap) Section("Mapa sin internet") {
        if (offline.text.isNotBlank()) Text(offline.text, color = Color(0xFF81C995), fontSize = 14.sp)
        if (offline.busy) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { offline.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Color(0xFF2EE08A), trackColor = Color(0x22FFFFFF)
            )
            SettingsButton("Detener descarga", Icons.Rounded.Close, primary = false) { OfflineMaps.stop() }
        } else {
            val saved = remember(offline) { OfflineMaps.placesSaved(ctx) }
            if (saved) Text("Quindío y Risaralda: guardados", color = Color(0xFF81C995), fontSize = 14.sp)
            else SettingsButton("Descargar Quindío y Risaralda (25 MB)", Icons.Rounded.Download, primary = true) { ctx.getSharedPreferences("joy_map", 0).edit().remove("places_off").commit(); OfflineMaps.keepPlaces(ctx, quiet = false) }
            SettingsButton("Descargar donde estoy (12 km)", Icons.Rounded.Download, primary = false) {
                if (here == null) toast("Todavía no tengo tu ubicación") else OfflineMaps.downloadArea(ctx, here)
            }
            if (routePoints != null) SettingsButton("Descargar la ruta actual", Icons.Rounded.Route, primary = false) {
                OfflineMaps.downloadRoute(ctx, routePoints)
            }
            SettingsButton("Borrar mapas descargados", Icons.Rounded.Delete, primary = false) { OfflineMaps.clearAll(ctx) }
        }
        Text("Quindío y Risaralda se guardan solos la primera vez que hay internet. Sin señal verás el mapa y tu carro; buscar y calcular rutas sí necesita internet.", color = JoyColors.TextDim, fontSize = 12.sp)
    }

    Section("App") {
        Text("Versión ${BuildConfig.VERSION_NAME}", color = JoyColors.Text, fontSize = 14.sp)
        // Datos reales del equipo (los lee del sistema, no de la página de "Información")
        val hw = remember {
            val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val total = mi.totalMem / 1_073_741_824.0
            val free = mi.availMem / 1_073_741_824.0
            val cores = Runtime.getRuntime().availableProcessors()
            val chip = runCatching { if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else android.os.Build.HARDWARE }.getOrDefault(android.os.Build.HARDWARE)
            "Memoria RAM real: %.1f GB (libre ahora: %.1f GB)\nProcesador: %s · %d núcleos · Android %s".format(total, free, chip, cores, android.os.Build.VERSION.RELEASE)
        }
        Text(hw, color = JoyColors.TextDim, fontSize = 13.sp)
        upd.error?.let { Text(it, color = Color(0xFF81C995), fontSize = 13.sp) }
        if (upd.available != null) {
            SettingsButton(if (upd.downloading) "Descargando ${upd.percent}%" else "Actualizar a ${upd.available!!.tag}", Icons.Rounded.SystemUpdate, primary = true) {
                if (!upd.downloading) scope.launch { Updater.install(ctx) }
            }
        } else SettingsButton("Buscar actualización", Icons.Rounded.SystemUpdate, primary = false) {
            scope.launch { Updater.check(ctx, force = true) }
        }
        SettingsButton("Abrir siempre al prender el carro", Icons.Rounded.PowerSettingsNew, primary = false) {
            runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { toast("Busca en Ajustes → Apps → Apps predeterminadas → App de inicio") }
        }
        // ¿Android la abre sola? Si no es la app de inicio, al prender el carro sale otra pantalla y no hay saludo
        val isHome = remember {
            ctx.packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME),
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == ctx.packageName
        }
        Text(if (isHome) "✔ Joy es la app de inicio" else "⚠ Joy NO es la app de inicio: al prender el carro no se abre sola ni saluda",
            color = if (isHome) Color(0xFF81C995) else Color(0xFFFFB547), fontSize = 13.sp)
        // Tu propio video o foto en la intro
        var mine by remember { mutableStateOf(com.yeison.joylauncher.data.MyIntro.get(ctx) != null) }
        var savingIntro by remember { mutableStateOf(false) }
        var introMsg by remember { mutableStateOf<String?>(null) }
        fun keep(uri: android.net.Uri?) {
            if (uri == null || savingIntro) return
            savingIntro = true; introMsg = null
            scope.launch {
                introMsg = withContext(kotlinx.coroutines.Dispatchers.IO) { com.yeison.joylauncher.data.MyIntro.save(ctx, uri) }
                mine = com.yeison.joylauncher.data.MyIntro.get(ctx) != null; savingIntro = false
            }
        }
        val pickDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { keep(it) }
        val pickAny = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { keep(it) }
        SettingsButton(if (savingIntro) "Guardando…" else if (mine) "Cambiar mi video o foto" else "Poner mi video o foto", Icons.Rounded.AutoAwesome, primary = false) {
            // Algunas pantallas de carro no traen el explorador de Android: se prueba con el que haya
            if (!savingIntro) runCatching { pickDoc.launch(arrayOf("video/*", "image/*")) }.recoverCatching { pickAny.launch("*/*") }
                .onFailure { introMsg = "Esta pantalla no trae explorador de archivos. Instala uno y vuelve a intentar" }
        }
        if (mine && !savingIntro) SettingsButton("Volver a la intro de Joy", Icons.Rounded.Delete, primary = false) { com.yeison.joylauncher.data.MyIntro.clear(ctx); mine = false; introMsg = "Listo, volvió la intro de Joy" }
        Text(introMsg ?: "Es el fondo de la intro. Mejor acostado, de unos 5 segundos y en 1080p. Queda solo en esta pantalla y sale sin sonido.", color = if (introMsg != null) Color(0xFFFFB547) else JoyColors.TextDim, fontSize = 12.sp)
        SettingsButton("Ver el saludo", Icons.Rounded.RecordVoiceOver, primary = false) { onHello() }
        Text(remember { com.yeison.joylauncher.data.PowerWatch.note(ctx) }, color = JoyColors.TextDim, fontSize = 12.sp)
        Text("Escoge “Joy Launcher” como app de inicio: así abre sola al prender la pantalla y con el botón de inicio.", color = JoyColors.TextDim, fontSize = 12.sp)
    }
}

@Composable
internal fun SettingsButton(label: String, icon: ImageVector, primary: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(48.dp)
            .clip(Pill)
            .background(if (primary) Color(0xFF2F7BF5) else JoyColors.Control)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

data class Arrival(val name: String, val minutes: Int, val meters: Double)

/** Pantalla de llegada: ondas, check animado y resumen del viaje. Elegante, sin exagerar. */
@Composable
private fun ArrivalOverlay(a: Arrival, onClose: () -> Unit) {
    val enter = remember { androidx.compose.animation.core.Animatable(0f) }
    val burst = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { enter.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 220f)) }
        burst.animateTo(1f, androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "arr")
    val wave = inf.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(
        androidx.compose.animation.core.tween(2200, easing = androidx.compose.animation.core.LinearEasing)), label = "w")
    val accent = Color(0xFF4ADE9A)
    Box(
        Modifier.fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xCC07121F), Color(0xF0050A12))))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer {
            val e = enter.value; alpha = e.coerceIn(0f, 1f); scaleX = 0.85f + 0.15f * e; scaleY = 0.85f + 0.15f * e
        }) {
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = center; val maxR = size.minDimension / 2
                    // Ondas que salen del círculo
                    for (k in 0 until 3) {
                        val t = (wave.value + k / 3f) % 1f
                        drawCircle(accent.copy(alpha = (1f - t) * 0.35f), radius = maxR * (0.36f + 0.64f * t), center = c,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
                    }
                    // Destellos que salen al llegar (una sola vez)
                    val b = burst.value
                    if (b < 1f) for (i in 0 until 18) {
                        val ang = Math.toRadians(i * 20.0 + 8)
                        val r = maxR * (0.4f + 0.6f * b)
                        val col = if (i % 3 == 0) Color.White else if (i % 3 == 1) accent else Color(0xFF7CC4FF)
                        drawCircle(col.copy(alpha = (1f - b)), radius = (5f - 3f * b).dp.toPx(),
                            center = androidx.compose.ui.geometry.Offset(c.x + (r * kotlin.math.cos(ang)).toFloat(), c.y + (r * kotlin.math.sin(ang)).toFloat()))
                    }
                    // Círculo central
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF34D399), Color(0xFF0E8F62)), center = c, radius = maxR * 0.34f), radius = maxR * 0.34f, center = c)
                    // Check que se dibuja
                    val p = ((enter.value - 0.2f) / 0.8f).coerceIn(0f, 1f)
                    val s = maxR * 0.34f
                    val p1 = androidx.compose.ui.geometry.Offset(c.x - s * 0.42f, c.y + s * 0.02f)
                    val p2 = androidx.compose.ui.geometry.Offset(c.x - s * 0.1f, c.y + s * 0.34f)
                    val p3 = androidx.compose.ui.geometry.Offset(c.x + s * 0.48f, c.y - s * 0.3f)
                    val w = 7.dp.toPx()
                    val f1 = (p * 2f).coerceIn(0f, 1f); val f2 = ((p - 0.5f) * 2f).coerceIn(0f, 1f)
                    drawLine(Color.White, p1, androidx.compose.ui.geometry.Offset(p1.x + (p2.x - p1.x) * f1, p1.y + (p2.y - p1.y) * f1), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    if (f2 > 0f) drawLine(Color.White, p2, androidx.compose.ui.geometry.Offset(p2.x + (p3.x - p2.x) * f2, p2.y + (p3.y - p2.y) * f2), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("¡Llegaste!", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(a.name, color = Color(0xFFB9C3D6), fontSize = 20.sp, maxLines = 1)
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF)).padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${a.minutes} min", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                if (a.meters > 0) {
                    Text("   ·   ", color = Color(0xFF7D8799), fontSize = 18.sp)
                    Text(RouteGeometry.formatDistance(a.meters), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("   ·   ", color = Color(0xFF7D8799), fontSize = 18.sp)
                Text("Viaje completado", color = accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SavePlaceDialog(place: Place, fromMap: Boolean, onSave: (String) -> Unit, onGo: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(place.name) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1B1E24),
        title = { Text(if (fromMap) "¿Qué quieres hacer con este punto?" else "Guardar en mis lugares", color = Color.White, fontSize = 20.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("Nombre (ej: Casa de mis papás)") },
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        cursorColor = Color(0xFF7CC4FF),
                        focusedBorderColor = Color(0xFF7CC4FF), unfocusedBorderColor = Color(0xFF5A6272),
                        focusedLabelColor = Color(0xFF7CC4FF), unfocusedLabelColor = Color(0xFF9AA3B2),
                        focusedContainerColor = Color(0xFF14171C), unfocusedContainerColor = Color(0xFF14171C)
                    ),
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 17.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Después solo di: “llévame a …” con ese nombre.", color = Color(0xFF9AA3B2), fontSize = 13.sp)
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { if (name.isNotBlank()) onSave(name.trim()) }) {
                Text("Guardar", color = Color(0xFF7CC4FF), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                if (fromMap) androidx.compose.material3.TextButton(onClick = onGo) { Text("Ir aquí", color = Color(0xFF4ADE9A), fontSize = 16.sp) }
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancelar", color = Color(0xFF9AA3B2), fontSize = 16.sp) }
            }
        }
    )
}

@Composable
private fun DashDivider() {
    Spacer(Modifier.width(10.dp))
    Box(Modifier.width(1.dp).height(40.dp).background(rememberSkin().line))
    Spacer(Modifier.width(12.dp))
}
