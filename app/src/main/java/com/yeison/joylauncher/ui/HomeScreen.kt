package com.yeison.joylauncher.ui

import android.Manifest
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
import androidx.compose.ui.text.input.ImeAction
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import com.yeison.joylauncher.data.Place
import com.yeison.joylauncher.data.RouteInfo
import com.yeison.joylauncher.data.Suggestion
import com.yeison.joylauncher.data.Street
import com.yeison.joylauncher.data.Weather
import com.yeison.joylauncher.data.WeatherApi
import com.yeison.joylauncher.media.MediaHub
import com.yeison.joylauncher.media.NowPlaying
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Pill = RoundedCornerShape(50)

@Composable
fun HomeScreen(media: MediaHub, location: LocationHub) {
    val context = LocalContext.current
    var showDrawer by remember { mutableStateOf(false) }
    var is3D by remember { mutableStateOf(true) }
    var follow by remember { mutableStateOf(true) }
    var showMusic by remember { mutableStateOf(true) }
    var showSearch by remember { mutableStateOf(false) }
    var destination by remember { mutableStateOf<Place?>(null) }
    var route by remember { mutableStateOf<RouteInfo?>(null) }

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
        hasLocation = result.values.any { it }
        if (hasLocation) location.start()
    }
    LaunchedEffect(Unit) {
        if (!hasLocation) {
            permLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    // ---- Revisar acceso a música al volver a la app ----
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) media.checkAccess()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Es el launcher: atrás cierra el cajón de apps y nunca cierra la pantalla principal
    BackHandler { showDrawer = false; showSearch = false }

    val nowPlaying by media.state.collectAsState()
    val hasMediaAccess by media.hasAccess.collectAsState()
    val loc by location.location.collectAsState()
    val speed by location.speedKmh.collectAsState()

    // ---- Reloj ----
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date(); delay(1000)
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

    // ---- Ruta: se recalcula cada 2 min con el tráfico ----
    LaunchedEffect(destination) {
        val dest = destination ?: run { route = null; return@LaunchedEffect }
        while (true) {
            val l = location.location.value
            if (l != null) Nav.route(LatLng(l.latitude, l.longitude), dest.latLng)?.let { route = it }
            delay(120_000)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(JoyColors.Background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(top = 8.dp, end = 8.dp, bottom = 8.dp)
        ) {
            AppRail(
                now = now,
                musicShown = showMusic,
                onHome = { follow = true; showDrawer = false },
                onMusic = { showMusic = !showMusic },
                onApps = { showDrawer = true },
            )

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(JoyColors.MapBg)
            ) {
                MapPanel(
                    hasLocationPermission = hasLocation,
                    location = loc,
                    is3D = is3D,
                    follow = follow,
                    onUserMoved = { follow = false },
                    route = route,
                    destination = destination,
                )

                // Niebla arriba para que el horizonte 3D se pierda
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .background(Brush.verticalGradient(listOf(JoyColors.MapBg, Color.Transparent)))
                )

                if (showMusic) {
                    MediaCard(
                        np = nowPlaying,
                        hasAccess = hasMediaAccess,
                        media = media,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                            .width(380.dp)
                    )
                }

                // Calle actual
                if (street != null) {
                    Row(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(start = 330.dp, top = 14.dp)
                            .height(44.dp)
                            .clip(Pill)
                            .background(JoyColors.Card)
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Navigation, null, tint = JoyColors.Accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(street ?: "", color = JoyColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        heading?.let {
                            Spacer(Modifier.width(8.dp))
                            Text(it, color = JoyColors.TextDim, fontSize = 13.sp, maxLines = 1)
                        }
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
                            Icon(Icons.Rounded.Search, "Buscar destino", tint = JoyColors.Text, modifier = Modifier.size(24.dp))
                        }
                        CircleButton(onClick = { is3D = !is3D; follow = true }) {
                            Text(if (is3D) "2D" else "3D", color = JoyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    AnimatedVisibility(visible = !follow) {
                        CircleButton(onClick = { follow = true }) {
                            Icon(Icons.Rounded.MyLocation, "Centrar", tint = JoyColors.Text, modifier = Modifier.size(22.dp))
                        }
                    }
                }

                SpeedWeather(
                    speed = speed,
                    weather = weather,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                )

                val dest = destination
                if (dest != null) {
                    TripBar(
                        place = dest,
                        route = route,
                        onWaze = { Nav.openInWaze(context, dest.latLng) },
                        onCancel = { destination = null; route = null },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    )
                } else {
                    GeminiBar(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = showDrawer, enter = fadeIn(), exit = fadeOut()) {
            AppDrawer(onClose = { showDrawer = false })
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
    }
}

// ============================== MAPA ==============================

@Composable
private fun MapPanel(
    hasLocationPermission: Boolean,
    location: android.location.Location?,
    is3D: Boolean,
    follow: Boolean,
    onUserMoved: () -> Unit,
    route: RouteInfo?,
    destination: Place?,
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

    LaunchedEffect(cameraState.isMoving) {
        if (cameraState.isMoving && cameraState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) {
            onUserMoved()
        }
    }

    // Vista 3D: cámara inclinada detrás de ti y girando hacia donde vas
    LaunchedEffect(location, follow, is3D) {
        val l = location ?: return@LaunchedEffect
        if (!follow) return@LaunchedEffect
        val moving = l.hasSpeed() && l.speed > 2.5f
        val bearing = when {
            !is3D -> 0f
            moving && l.hasBearing() -> l.bearing
            else -> cameraState.position.bearing
        }
        val target = CameraPosition.Builder()
            .target(LatLng(l.latitude, l.longitude))
            .zoom(if (is3D) 17.5f else 16f)
            .tilt(if (is3D) 60f else 0f)
            .bearing(bearing)
            .build()
        runCatching { cameraState.animate(CameraUpdateFactory.newCameraPosition(target), 900) }
    }

    val ctx = LocalContext.current
    val style = remember { MapStyleOptions(DARK_MAP_STYLE) }
    val markerState = remember { MarkerState(bogota) }
    LaunchedEffect(location) {
        location?.let { markerState.position = LatLng(it.latitude, it.longitude) }
    }

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraState,
        properties = MapProperties(
            isTrafficEnabled = true,
            isMyLocationEnabled = false,
            mapStyleOptions = style,
            isBuildingEnabled = true,
        ),
        uiSettings = MapUiSettings(
            zoomControlsEnabled = false,
            myLocationButtonEnabled = false,
            mapToolbarEnabled = false,
            compassEnabled = false,
            tiltGesturesEnabled = true,
        ),
    ) {
        route?.let { r ->
            Polyline(points = r.points, color = Color(0xFF0B3D7A), width = 30f, zIndex = 1f)
            Polyline(points = r.points, color = Color(0xFF4C8DF6), width = 18f, zIndex = 2f)
        }
        destination?.let { d ->
            val dState = remember(d) { MarkerState(d.latLng) }
            Marker(state = dState, title = d.name, zIndex = 5f)
        }
        if (hasLocationPermission && location != null) {
            val car = remember { BitmapDescriptorFactory.fromBitmap(makeCar(ctx)) }
            // El carro va "acostado" sobre el mapa (flat) y apunta hacia donde vas
            Marker(
                state = markerState,
                icon = car,
                anchor = Offset(0.5f, 0.5f),
                flat = true,
                rotation = if (location.hasBearing()) location.bearing else cameraState.position.bearing,
                zIndex = 10f,
            )
        }
    }
}

/** Tu carro: Joy blanco visto desde arriba, escalado a ~46 dp de ancho. */
private fun makeCar(context: android.content.Context): Bitmap {
    val src = android.graphics.BitmapFactory.decodeResource(context.resources, com.yeison.joylauncher.R.drawable.car_joy)
    val w = (46 * context.resources.displayMetrics.density).toInt().coerceAtLeast(24)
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
private fun AppRail(
    now: Date,
    musicShown: Boolean,
    onHome: () -> Unit,
    onMusic: () -> Unit,
    onApps: () -> Unit,
) {
    val context = LocalContext.current
    val time = remember(now.time / 1000) { SimpleDateFormat("h:mm", Locale("es", "CO")).format(now) }
    Column(
        Modifier
            .width(80.dp)
            .fillMaxHeight()
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(time, color = JoyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            Box {
                AppTile(listOf(Color(0xFFFFFFFF), Color(0xFFE3E8EF)), onClick = onHome) { PinIcon() }
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = (-12).dp)
                        .size(width = 4.dp, height = 12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(JoyColors.Accent)
                )
            }
            AppTile(listOf(Color(0xFF5FDBFF), Color(0xFF1BA8E0)), onClick = { Apps.openWaze(context) }) { ArrowIcon(Color.White) }
            Box {
                AppTile(listOf(Color(0xFF3BE27A), Color(0xFF14A44A)), onClick = onMusic) { BarsIcon(Color(0xFF06331A), 28.dp) }
                if (musicShown) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .offset(x = (-12).dp)
                            .size(width = 4.dp, height = 12.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF3BE27A))
                    )
                }
            }
            AppTile(listOf(Color(0xFF5EE08A), Color(0xFF1E9E4E)), onClick = { Apps.openDialer(context) }) {
                Icon(Icons.Rounded.Phone, "Teléfono", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        Box(
            Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(Color(0xFF1F2124))
                .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(17.dp))
                .clickable(onClick = onApps),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(24.dp)) {
                val s = size.width / 24f
                val r = CornerRadius(2.5f * s)
                drawRoundRect(JoyColors.Accent, Offset(3 * s, 3 * s), Size(8 * s, 8 * s), r)
                drawRoundRect(JoyColors.Text, Offset(13 * s, 3 * s), Size(8 * s, 8 * s), r)
                drawRoundRect(JoyColors.Text, Offset(3 * s, 13 * s), Size(8 * s, 8 * s), r)
                drawRoundRect(JoyColors.Text, Offset(13 * s, 13 * s), Size(8 * s, 8 * s), r)
            }
        }
    }
}

@Composable
private fun AppTile(colors: List<Color>, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun PinIcon() {
    Canvas(Modifier.size(32.dp)) {
        val s = size.width / 32f
        val pin = Path().apply {
            moveTo(16 * s, 29 * s)
            cubicTo(16 * s, 29 * s, 7 * s, 20.8f * s, 7 * s, 13.8f * s)
            cubicTo(7 * s, 8.8f * s, 11 * s, 4.8f * s, 16 * s, 4.8f * s)
            cubicTo(21 * s, 4.8f * s, 25 * s, 8.8f * s, 25 * s, 13.8f * s)
            cubicTo(25 * s, 20.8f * s, 16 * s, 29 * s, 16 * s, 29 * s)
            close()
        }
        drawPath(pin, Brush.verticalGradient(listOf(Color(0xFF5B9BFF), Color(0xFF1A5FE0))))
        drawCircle(Color.White, 3.6f * s, Offset(16 * s, 13.6f * s))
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
private fun BarsIcon(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        val r = CornerRadius(1.5f * s)
        drawRoundRect(color, Offset(3 * s, 9 * s), Size(3 * s, 6 * s), r)
        drawRoundRect(color, Offset(8 * s, 5 * s), Size(3 * s, 14 * s), r)
        drawRoundRect(color, Offset(13 * s, 7.5f * s), Size(3 * s, 9 * s), r)
        drawRoundRect(color, Offset(18 * s, 10 * s), Size(3 * s, 4 * s), r)
    }
}

@Composable
private fun CircleButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(JoyColors.Card)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

// ============================== VELOCIDAD / CLIMA / GEMINI ==============================

@Composable
private fun SpeedWeather(speed: Int, weather: Weather?, modifier: Modifier) {
    Row(
        modifier
            .height(52.dp)
            .clip(Pill)
            .background(JoyColors.Card)
            .padding(start = 6.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Text("$speed", color = Color(0xFF202124), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text("km/h", color = JoyColors.Text, fontSize = 14.sp)
        if (weather != null) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.width(1.dp).height(22.dp).background(JoyColors.Divider))
            Spacer(Modifier.width(12.dp))
            Icon(weatherIcon(weather), null, tint = JoyColors.TextSoft, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("${weather.tempC}°", color = JoyColors.Text, fontSize = 14.sp)
        }
    }
}

private fun weatherIcon(w: Weather): ImageVector = when (w.code) {
    0 -> if (w.isDay) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay
    1, 2, 3 -> Icons.Rounded.Cloud
    45, 48 -> Icons.Rounded.Dehaze
    95, 96, 99 -> Icons.Rounded.Thunderstorm
    in 51..82 -> Icons.Rounded.WaterDrop
    else -> Icons.Rounded.Cloud
}

@Composable
private fun GeminiBar(modifier: Modifier) {
    val context = LocalContext.current
    Row(
        modifier
            .width(340.dp)
            .height(60.dp)
            .clip(Pill)
            .background(Color(0xF7202226))
            .border(1.dp, Color(0x598AB4F8), Pill)
            .clickable { Apps.openGemini(context) }
            .padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(30.dp)) {
            val s = size.width / 24f
            val p = Path().apply {
                moveTo(12 * s, 1.5f * s)
                cubicTo(12.6f * s, 7.4f * s, 16.6f * s, 11.4f * s, 22.5f * s, 12 * s)
                cubicTo(16.6f * s, 12.6f * s, 12.6f * s, 16.6f * s, 12 * s, 22.5f * s)
                cubicTo(11.4f * s, 16.6f * s, 7.4f * s, 12.6f * s, 1.5f * s, 12 * s)
                cubicTo(7.4f * s, 11.4f * s, 11.4f * s, 7.4f * s, 12 * s, 1.5f * s)
                close()
            }
            drawPath(
                p,
                Brush.linearGradient(
                    listOf(Color(0xFF4C8DF6), Color(0xFF9B72F2), Color(0xFFE26B9A)),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Gemini", color = JoyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("¿En qué te ayudo?", color = JoyColors.TextDim, fontSize = 13.sp)
        }
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF5B9BFF), Color(0xFF2F6FE0)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Mic, "Hablar", tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

// ============================== MÚSICA ==============================

@Composable
private fun MediaCard(np: NowPlaying, hasAccess: Boolean, media: MediaHub, modifier: Modifier) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .clip(shape)
            .background(JoyColors.Card)
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!hasAccess) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicBadge()
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Activa el control de música", color = JoyColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Toca y activa \"Joy Launcher\" en Acceso a notificaciones", color = JoyColors.TextDim, fontSize = 13.sp)
                }
            }
            return@Column
        }

        val appName = remember(np.packageName) {
            if (np.packageName.isBlank()) "Música" else Apps.label(context, np.packageName)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicBadge()
            Spacer(Modifier.width(10.dp))
            Text(appName, color = JoyColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { Apps.launch(context, np.packageName.ifBlank { Apps.SPOTIFY }) },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.OpenInNew, "Abrir", tint = JoyColors.TextSoft, modifier = Modifier.size(18.dp))
            }
        }

        if (np.title.isBlank()) {
            Text(
                "Nada sonando · toca para abrir Spotify", color = JoyColors.TextDim, fontSize = 15.sp,
                modifier = Modifier.clickable { Apps.launch(context, Apps.SPOTIFY) }
            )
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(JoyColors.Control),
                contentAlignment = Alignment.Center
            ) {
                val art = np.art
                if (art != null) {
                    Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.MusicNote, null, tint = JoyColors.TextDim, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    np.title, color = JoyColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(np.artist, color = JoyColors.TextDim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        var position by remember { mutableLongStateOf(0L) }
        LaunchedEffect(np.title, np.isPlaying) {
            while (true) {
                position = media.currentPosition(); delay(500)
            }
        }
        val progress = if (np.durationMs > 0) (position.toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(JoyColors.Track)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(JoyColors.Text)
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MediaButton(Icons.Rounded.SkipPrevious, "Anterior") { media.previous() }
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF4A4F55), Color(0xFF33373C))))
                    .clickable { media.playPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    "Reproducir o pausar", tint = JoyColors.Text, modifier = Modifier.size(34.dp)
                )
            }
            MediaButton(Icons.Rounded.SkipNext, "Siguiente") { media.next() }
        }
    }
}

@Composable
private fun MusicBadge() {
    Box(
        Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3BE27A), Color(0xFF14A44A)))),
        contentAlignment = Alignment.Center
    ) { BarsIcon(Color(0xFF06331A), 15.dp) }
}

@Composable
private fun MediaButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = JoyColors.Text, modifier = Modifier.size(34.dp))
    }
}

// ============================== CAJÓN DE APPS ==============================

@Composable
private fun AppDrawer(onClose: () -> Unit) {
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
            Text("Apps", color = JoyColors.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            CircleButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, "Cerrar", tint = JoyColors.Text, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(apps, key = { it.packageName }) { app ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onClose()
                            Apps.launch(context, app.packageName)
                        }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(app.icon.asImageBitmap(), null, modifier = Modifier.size(58.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(app.label, color = JoyColors.TextSoft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(350)
        loading = true
        results = Nav.autocomplete(query, near)
        error = if (results.isEmpty() && Nav.lastError != null) "No se pudo buscar. Revisa internet o que la clave tenga Places API (New)." else null
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xF7000000))
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleButton(onClick = onClose) {
                Icon(Icons.Rounded.ArrowBack, "Volver", tint = JoyColors.Text, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Row(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(Pill)
                    .background(JoyColors.CardSolid)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = JoyColors.TextDim, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("¿A dónde vamos?", color = JoyColors.TextDim, fontSize = 18.sp)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = JoyColors.Text, fontSize = 18.sp),
                        cursorBrush = SolidColor(JoyColors.Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {}),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                    )
                }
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
        Spacer(Modifier.height(18.dp))
        error?.let { Text(it, color = Color(0xFFF28B82), fontSize = 14.sp, modifier = Modifier.padding(bottom = 10.dp)) }
        if (loading && results.isEmpty()) Text("Buscando…", color = JoyColors.TextDim, fontSize = 15.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(results.size) { i ->
                val sug = results[i]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            scope.launch {
                                loading = true
                                val p = Nav.place(sug.placeId)
                                loading = false
                                if (p != null) onPicked(p) else error = "No se pudo abrir ese lugar."
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(JoyColors.Control),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Place, null, tint = JoyColors.Accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(sug.title, color = JoyColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (sug.subtitle.isNotBlank()) Text(sug.subtitle, color = JoyColors.TextDim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun TripBar(place: Place, route: RouteInfo?, onWaze: () -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    val minutes = route?.let { (it.seconds + 59) / 60 }
    val km = route?.let { it.meters / 1000.0 }
    val eta = route?.let {
        SimpleDateFormat("h:mm a", Locale("es", "CO")).format(Date(System.currentTimeMillis() + it.seconds * 1000L))
    }
    Row(
        modifier
            .width(500.dp)
            .height(64.dp)
            .clip(Pill)
            .background(Color(0xF7202226))
            .border(1.dp, Color(0x598AB4F8), Pill)
            .padding(start = 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onCancel),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Close, "Cancelar ruta", tint = JoyColors.TextSoft, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    if (minutes != null) "$minutes min" else "Calculando…",
                    color = Color(0xFF81C995), fontSize = 18.sp, fontWeight = FontWeight.Bold
                )
                if (km != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(String.format(Locale("es", "CO"), "%.1f km · llegas %s", km, eta), color = JoyColors.TextDim, fontSize = 14.sp)
                }
            }
            Text(place.name, color = JoyColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(
            Modifier
                .height(48.dp)
                .clip(Pill)
                .background(Brush.linearGradient(listOf(Color(0xFF5FDBFF), Color(0xFF1BA8E0))))
                .clickable(onClick = onWaze)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArrowIcon(Color.White, 20.dp)
            Spacer(Modifier.width(8.dp))
            Text("Guía con voz", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
