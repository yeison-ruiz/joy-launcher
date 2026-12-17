package com.yeison.joylauncher.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.rememberCameraPositionState
import com.yeison.joylauncher.BuildConfig
import com.yeison.joylauncher.data.AppInfo
import com.yeison.joylauncher.data.Apps
import com.yeison.joylauncher.data.LocationHub
import com.yeison.joylauncher.data.Weather
import com.yeison.joylauncher.data.WeatherApi
import com.yeison.joylauncher.media.MediaHub
import com.yeison.joylauncher.media.NowPlaying
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val CardShape = RoundedCornerShape(24.dp)

@Composable
fun HomeScreen(media: MediaHub, location: LocationHub) {
    val context = LocalContext.current
    var showDrawer by remember { mutableStateOf(false) }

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
    BackHandler { showDrawer = false }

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
    val hour = Calendar.getInstance().apply { time = now }.get(Calendar.HOUR_OF_DAY)
    val isNight = hour >= 18 || hour < 6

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

    Box(
        Modifier
            .fillMaxSize()
            .background(JoyColors.Background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SideRail(onApps = { showDrawer = true })

            // ---- Mapa ----
            Box(
                Modifier
                    .weight(0.64f)
                    .fillMaxHeight()
                    .clip(CardShape)
                    .background(JoyColors.Card)
            ) {
                MapPanel(
                    hasLocationPermission = hasLocation,
                    location = loc,
                    isNight = isNight,
                )
                TopInfo(
                    now = now,
                    weather = weather,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                )
                SpeedBadge(
                    speed = speed,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                )
                NavigateButton(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                )
            }

            // ---- Música ----
            Column(
                Modifier
                    .weight(0.36f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MediaCard(
                    np = nowPlaying,
                    hasAccess = hasMediaAccess,
                    media = media,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                QuickApps(modifier = Modifier.fillMaxWidth())
            }
        }

        AnimatedVisibility(visible = showDrawer, enter = fadeIn(), exit = fadeOut()) {
            AppDrawer(onClose = { showDrawer = false })
        }
    }
}

// ============================== MAPA ==============================

@Composable
private fun MapPanel(hasLocationPermission: Boolean, location: android.location.Location?, isNight: Boolean) {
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
        position = CameraPosition.fromLatLngZoom(bogota, 12f)
    }
    var follow by remember { mutableStateOf(true) }
    var is3D by remember { mutableStateOf(true) }

    // Si el usuario mueve el mapa con el dedo, dejamos de seguir el carro
    LaunchedEffect(cameraState.isMoving) {
        if (cameraState.isMoving && cameraState.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) {
            follow = false
        }
    }

    // Seguir el carro: mapa inclinado y girando según la dirección cuando va en movimiento
    // Vista 3D tipo carro nuevo: cámara inclinada detrás del carro, edificios en 3D
    // y el mapa girando hacia donde vamos.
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
            .zoom(if (is3D) (if (moving) 17.5f else 18f) else 15.5f)
            .tilt(if (is3D) 65f else 0f)
            .bearing(bearing)
            .build()
        runCatching { cameraState.animate(CameraUpdateFactory.newCameraPosition(target), 900) }
    }

    val styleOptions = remember(isNight) { if (isNight) MapStyleOptions(NIGHT_MAP_STYLE) else null }

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraState,
        properties = MapProperties(
            isTrafficEnabled = true,
            isMyLocationEnabled = hasLocationPermission,
            mapStyleOptions = styleOptions,
            isBuildingEnabled = true,
        ),
        uiSettings = MapUiSettings(
            zoomControlsEnabled = false,
            myLocationButtonEnabled = false,
            mapToolbarEnabled = false,
            compassEnabled = true,
            tiltGesturesEnabled = true,
        ),
    )

    Column(
        Modifier
            .fillMaxSize()
            .padding(14.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Botón 2D / 3D
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xDD0B0F14))
                .clickable { is3D = !is3D; follow = true },
            contentAlignment = Alignment.Center
        ) {
            Text(if (is3D) "2D" else "3D", color = JoyColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        AnimatedVisibility(visible = !follow) {
            RoundButton(icon = Icons.Rounded.MyLocation, size = 56.dp, onClick = { follow = true })
        }
    }
}

@Composable
private fun TopInfo(now: Date, weather: Weather?, modifier: Modifier) {
    val time = remember(now.time / 1000) { SimpleDateFormat("h:mm", Locale("es", "CO")).format(now) }
    val ampm = remember(now.time / 60000) { SimpleDateFormat("a", Locale("es", "CO")).format(now) }
    val date = remember(now.time / 60000) {
        SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "CO")).format(now).replaceFirstChar { it.uppercase() }
    }
    Row(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xCC0B0F14))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(time, color = JoyColors.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(4.dp))
                Text(ampm, color = JoyColors.TextDim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
            }
            Text(date, color = JoyColors.TextDim, fontSize = 13.sp)
        }
        if (weather != null) {
            Spacer(Modifier.width(18.dp))
            Box(Modifier.width(1.dp).height(40.dp).background(JoyColors.CardBorder))
            Spacer(Modifier.width(18.dp))
            Icon(weatherIcon(weather), null, tint = JoyColors.Warning, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(8.dp))
            Column {
                Text("${weather.tempC}°", color = JoyColors.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text(weather.label, color = JoyColors.TextDim, fontSize = 12.sp)
            }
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
private fun SpeedBadge(speed: Int, modifier: Modifier) {
    Column(
        modifier
            .size(92.dp)
            .clip(CircleShape)
            .background(Color(0xDD0B0F14))
            .border(3.dp, if (speed > 80) JoyColors.Warning else JoyColors.Accent, CircleShape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("$speed", color = JoyColors.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text("km/h", color = JoyColors.TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun NavigateButton(modifier: Modifier) {
    val context = LocalContext.current
    Row(
        modifier
            .clip(RoundedCornerShape(30.dp))
            .background(JoyColors.Waze)
            .clickable { Apps.openWaze(context) }
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Navigation, null, tint = Color(0xFF06222E), modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Text("¿A dónde vamos?", color = Color(0xFF06222E), fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

// ============================== MÚSICA ==============================

@Composable
private fun MediaCard(np: NowPlaying, hasAccess: Boolean, media: MediaHub, modifier: Modifier) {
    val context = LocalContext.current
    Box(
        modifier
            .clip(CardShape)
            .background(JoyColors.Card)
            .border(1.dp, JoyColors.CardBorder, CardShape)
    ) {
        // Fondo con la carátula desenfocada
        np.art?.let { bmp ->
            Image(
                bmp.asImageBitmap(), null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(40.dp)
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(Color(0x99000000), Color(0xEE07090D)))
                    )
            )
        }

        if (!hasAccess) {
            Column(
                Modifier
                    .fillMaxSize()
                    .clickable {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.MusicNote, null, tint = JoyColors.Accent, modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(10.dp))
                Text("Activa el control de música", color = JoyColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Toca aquí y activa \"Joy Launcher\" en Acceso a notificaciones",
                    color = JoyColors.TextDim, fontSize = 13.sp
                )
            }
            return@Box
        }

        if (np.title.isBlank()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .clickable { Apps.launch(context, Apps.SPOTIFY) }
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.LibraryMusic, null, tint = JoyColors.Spotify, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(10.dp))
                Text("Nada sonando", color = JoyColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Toca para abrir Spotify", color = JoyColors.TextDim, fontSize = 13.sp)
            }
            return@Box
        }

        // Progreso
        var position by remember { mutableLongStateOf(0L) }
        LaunchedEffect(np.title, np.isPlaying) {
            while (true) {
                position = media.currentPosition(); delay(500)
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val art = np.art
                Box(
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(JoyColors.CardBorder)
                        .clickable { if (np.packageName.isNotBlank()) Apps.launch(context, np.packageName) },
                    contentAlignment = Alignment.Center
                ) {
                    if (art != null) {
                        Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = JoyColors.TextDim, modifier = Modifier.size(48.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                np.title, color = JoyColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                np.artist, color = JoyColors.TextDim, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            if (np.durationMs > 0) {
                LinearProgressIndicator(
                    progress = { (position.toFloat() / np.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = JoyColors.Text,
                    trackColor = Color(0x33FFFFFF),
                )
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt(position), color = JoyColors.TextDim, fontSize = 11.sp)
                    Text(fmt(np.durationMs), color = JoyColors.TextDim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundButton(Icons.Rounded.SkipPrevious, 56.dp, onClick = { media.previous() }, filled = false)
                RoundButton(
                    if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 72.dp,
                    onClick = { media.playPause() }, accent = true
                )
                RoundButton(Icons.Rounded.SkipNext, 56.dp, onClick = { media.next() }, filled = false)
            }
        }
    }
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

// ============================== APPS ==============================

@Composable
private fun QuickApps(modifier: Modifier) {
    val context = LocalContext.current
    Row(
        modifier
            .clip(CardShape)
            .background(JoyColors.Card)
            .border(1.dp, JoyColors.CardBorder, CardShape)
            .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        QuickApp("Waze", Icons.Rounded.Navigation, JoyColors.Waze) { Apps.openWaze(context) }
        QuickApp("Maps", Icons.Rounded.Map, Color(0xFF34A853)) { Apps.launch(context, Apps.GMAPS) }
        QuickApp("Spotify", Icons.Rounded.LibraryMusic, JoyColors.Spotify) { Apps.launch(context, Apps.SPOTIFY) }
        QuickApp("Ajustes", Icons.Rounded.Settings, JoyColors.TextDim) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
private fun QuickApp(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, color = JoyColors.TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun SideRail(onApps: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier
            .width(76.dp)
            .fillMaxHeight()
            .clip(CardShape)
            .background(JoyColors.Rail)
            .border(1.dp, JoyColors.CardBorder, CardShape)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        RailButton(Icons.Rounded.Home, active = true) { }
        RailButton(Icons.Rounded.Navigation) { Apps.openWaze(context) }
        RailButton(Icons.Rounded.LibraryMusic) { Apps.launch(context, Apps.SPOTIFY) }
        RailButton(Icons.Rounded.Apps, onClick = onApps)
    }
}

@Composable
private fun RailButton(icon: ImageVector, active: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) JoyColors.AccentSoft else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (active) JoyColors.Accent else JoyColors.TextDim, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector,
    size: Dp,
    onClick: () -> Unit,
    accent: Boolean = false,
    filled: Boolean = true,
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    accent -> JoyColors.Text
                    filled -> Color(0xDD0B0F14)
                    else -> Color.Transparent
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, null,
            tint = if (accent) JoyColors.Background else JoyColors.Text,
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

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
            .background(Color(0xF207090D))
            .padding(24.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Apps", color = JoyColors.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            RoundButton(Icons.Rounded.Close, 52.dp, onClick = onClose)
        }
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                    Spacer(Modifier.height(6.dp))
                    Text(
                        app.label, color = JoyColors.Text, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
