package com.yeison.joylauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeison.joylauncher.data.Actions
import com.yeison.joylauncher.data.Apps
import com.yeison.joylauncher.data.Spotify
import com.yeison.joylauncher.media.MediaHub
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Ink = Color(0xFF0B0A14)
private val Soft = Color(0xFFA9ADC2)
private val Tile = RoundedCornerShape(20.dp)
/** Colores para lo que no trae carátula (o mientras llega). */
private val Mix = listOf(Color(0xFF1F6FE0) to Color(0xFF25C4B8), Color(0xFFE8483F) to Color(0xFFFFB04A), Color(0xFF6A3DF0) to Color(0xFFE05AC0),
    Color(0xFF0F8F6A) to Color(0xFFB6DC4C), Color(0xFF7A3D1F) to Color(0xFFE2A04A), Color(0xFF1C2B66) to Color(0xFF7F8DF0))

/**
 * La música, al lado del mapa: tus playlists, tus Me gusta y buscar. Lo que suena, siempre abajo.
 * Solo le pregunta a Spotify al abrirla, y lo que trae se queda guardado mientras Joy esté prendida.
 */
@Composable
fun MusicSplit(media: MediaHub, driving: Boolean, listening: Boolean, message: String?, onMic: () -> Unit, onFullMap: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val connected by Spotify.connected.collectAsState()
    val np by media.state.collectAsState()
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var lists by remember { mutableStateOf(Spotify.library.playlists) }
    var liked by remember { mutableStateOf(Spotify.library.liked) }
    var found by remember { mutableStateOf<List<Spotify.SpTrack>?>(null) }
    var query by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }   // lo último que tocaste (para marcarlo)
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(connected, tab, retry) {
        if (!connected) return@LaunchedEffect
        if (tab == 0 && lists.isNullOrEmpty()) Spotify.playlists(ctx).let { l -> lists = l; if (l.isNotEmpty()) Spotify.library.playlists = l else note = Spotify.lastError }
        if (tab == 1 && liked.isNullOrEmpty()) Spotify.liked(ctx).let { l -> liked = l; if (l.isNotEmpty()) Spotify.library.liked = l else note = Spotify.lastError }
    }
    LaunchedEffect(note) { if (note != null) { delay(8000); note = null } }
    val wake = { Actions.mediaKey(ctx, android.view.KeyEvent.KEYCODE_MEDIA_PLAY) }
    fun play(id: String, what: suspend () -> Boolean) {
        picked = id
        scope.launch { if (!what()) { note = Spotify.lastError ?: "No se pudo poner"; picked = null } }
    }
    // El fondo toma el color de la carátula
    val tint = remember(np.art) {
        np.art?.let { b -> runCatching { Color(android.graphics.Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0)) }.getOrNull() } ?: Color(0xFF2F6FD0)
    }
    Scaled(
        modifier.background(Ink).drawBehind {
            drawRect(Brush.radialGradient(listOf(tint.copy(alpha = 0.55f), Color.Transparent), Offset(size.width * 0.08f, size.height * 0.95f), size.width * 0.9f))
            drawRect(Brush.radialGradient(listOf(tint.copy(alpha = 0.28f), Color.Transparent), Offset(size.width * 0.95f, 0f), size.width * 0.7f))
        }
    ) {
        Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 20.dp, top = 20.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Playlists", "Me gusta", "Buscar").forEachIndexed { i, t ->
                    Box(
                        Modifier.press { tab = i }.height(50.dp).clip(CircleShape).background(if (tab == i) Color.White else Color(0x1AFFFFFF)).padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(t, color = if (tab == i) Color(0xFF12101C) else Color(0xFFDFE2EE), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.press(onMic).size(54.dp).clip(CircleShape).background(if (listening) Color(0xFFE0506E) else Color(0xFF2F7BF5)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Mic, "Pedir una canción", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 14.dp, bottom = 12.dp)) {
                when {
                    !connected -> Connect(onConnect = { runCatching { Spotify.login(ctx) }.onFailure { note = "No encontré un navegador para entrar a Spotify" } }, onOpen = { Apps.launch(ctx, Apps.SPOTIFY) })
                    tab == 0 -> lists.let { l ->
                        if (l == null) Hint("Trayendo tus playlists…")
                        else if (l.isEmpty()) Retry(Spotify.lastError ?: "No encontré playlists en tu cuenta") { lists = null; retry++ }
                        else LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(4.dp)) {
                            items(l, key = { it.uri }) { p ->
                                Column(Modifier.press { play(p.uri) { Spotify.playContext(ctx, p.uri, wake) } }) {
                                    Cover(p.image, picked == p.uri, l.indexOf(p).toString(), Modifier.fillMaxWidth().aspectRatio(1.28f))
                                    Text(p.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                    Text(if (p.count > 0) "${p.count} canciones" else "Playlist", color = Soft, fontSize = 14.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                    tab == 1 -> liked.let { l ->
                        if (l == null) Hint("Trayendo tus Me gusta…")
                        else if (l.isEmpty()) Retry(Spotify.lastError ?: "Todavía no tienes canciones en Me gusta") { liked = null; retry++ }
                        else Songs(l, np.title) { i -> play(l[i].uri) { Spotify.playList(ctx, l, i, wake) } }
                    }
                    else -> Column {
                        val kb = LocalSoftwareKeyboardController.current
                        fun go() { val q = query.trim(); if (q.isEmpty()) return; kb?.hide(); scope.launch { note = "Buscando $q…"; found = Spotify.find(ctx, q); note = Spotify.lastError } }
                        if (driving) Row(
                            Modifier.press(onMic).fillMaxWidth().height(84.dp).clip(Tile).background(Brush.linearGradient(listOf(Color(0xFF3B86FF), Color(0xFF1B49BC)))).padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Mic, null, tint = Color.White, modifier = Modifier.size(32.dp)); Spacer(Modifier.width(14.dp))
                            Column { Text("Vas manejando: dímelo", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text("Toca y di “pon” y la canción o el artista", color = Color(0xFFDBE7FF), fontSize = 15.sp) }
                        } else Row(
                            Modifier.fillMaxWidth().height(58.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).border(1.dp, Color(0x26FFFFFF), CircleShape).padding(start = 20.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(1f)) {
                                if (query.isEmpty()) Text("Canción o artista", color = Soft, fontSize = 18.sp)
                                BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(Color.White, 18.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }), modifier = Modifier.fillMaxWidth())
                            }
                            Round(Icons.Rounded.Search, "Buscar", 46, Color(0xFF2F7BF5), Color.White) { go() }
                        }
                        Spacer(Modifier.height(10.dp))
                        found?.let { l -> if (l.isEmpty()) Hint(Spotify.lastError ?: "No encontré eso") else Songs(l, np.title) { i -> play(l[i].uri) { Spotify.playList(ctx, l, i, wake) } } }
                    }
                }
                (note ?: message?.takeIf { it.isNotBlank() })?.let {
                    Text(it, color = Color.White, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(18.dp)).background(Color(0xF5262A3C)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 11.dp))
                }
            }
            NowBar(media)
        }
    }
}

@Composable
private fun Cover(image: String?, on: Boolean, name: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val (from, to) = Mix[Math.floorMod(name.hashCode(), Mix.size)]
    Box(modifier.clip(Tile).background(Brush.linearGradient(listOf(from, to))).then(if (on) Modifier.border(3.dp, Color.White, Tile) else Modifier), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color(0xB3FFFFFF), modifier = Modifier.size(34.dp))
        // Pequeñas y sin transparencia: ocupan una octava parte de la memoria
        if (image != null) coil.compose.AsyncImage(
            model = remember(image) { coil.request.ImageRequest.Builder(ctx).data(image).size(200).bitmapConfig(android.graphics.Bitmap.Config.RGB_565).allowHardware(false).build() },
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun Songs(l: List<Spotify.SpTrack>, now: String, onPlay: (Int) -> Unit) {
    val cur = Actions.norm(now)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        itemsIndexed(l) { i, t ->
            val on = cur.isNotEmpty() && Actions.norm(t.name) == cur
            Row(
                Modifier.press { onPlay(i) }.fillMaxWidth().height(70.dp).clip(Tile).background(if (on) Color(0x33FFFFFF) else Color(0x12FFFFFF)).padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))) { Cover(t.image, false, t.name, Modifier.fillMaxSize()) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = Soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(if (on) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow, null, tint = if (on) Color.White else Color(0x88FFFFFF), modifier = Modifier.padding(horizontal = 8.dp).size(28.dp))
            }
        }
    }
}

@Composable
private fun Hint(t: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(t, color = Soft, fontSize = 18.sp) }

@Composable
private fun Retry(t: String, onClick: () -> Unit) = Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
    Text(t, color = Color(0xFFDFE2EE), fontSize = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    Spacer(Modifier.height(16.dp))
    Pill2("Intentar otra vez", Color(0xFF2F7BF5), onClick)
}

@Composable
private fun Pill2(t: String, bg: Color, onClick: () -> Unit) =
    Box(Modifier.press(onClick).height(54.dp).clip(CircleShape).background(bg).padding(horizontal = 26.dp), contentAlignment = Alignment.Center) { Text(t, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }

@Composable
private fun Connect(onConnect: () -> Unit, onOpen: () -> Unit) = Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
    Box(Modifier.size(84.dp).clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Color(0xFFFF7A59), Color(0xFFD83A7C)))), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(46.dp))
    }
    Spacer(Modifier.height(16.dp))
    Text("Tu música, aquí mismo", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    Text("Conecta Spotify una sola vez para ver tus playlists", color = Soft, fontSize = 17.sp)
    Spacer(Modifier.height(20.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Pill2("Conectar Spotify", Color(0xFF2F7BF5), onConnect); Pill2("Abrir Spotify", Color(0x26FFFFFF), onOpen) }
}

@Composable
private fun Round(icon: ImageVector, label: String, size: Int, bg: Color, tint: Color, onClick: () -> Unit) =
    Box(Modifier.press(onClick).size(size.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { Icon(icon, label, tint = tint, modifier = Modifier.size((size * 0.56f).dp)) }

/** Lo que está sonando, de cualquier app. */
@Composable
private fun NowBar(media: MediaHub) {
    val ctx = LocalContext.current
    val np by media.state.collectAsState()
    val access by media.hasAccess.collectAsState()
    val shape = RoundedCornerShape(28.dp)
    var f by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(np.title, np.isPlaying, np.durationMs) {
        fun read() = if (np.durationMs > 0) (media.currentPosition().toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f
        f = read()
        while (np.isPlaying && np.durationMs > 0) { delay(1000); f = read() }
    }
    Row(
        Modifier.fillMaxWidth().height(98.dp).clip(shape).background(Color(0xF21B1A29)).border(1.dp, Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x0DFFFFFF))), shape).padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.press { Apps.launch(ctx, np.packageName.ifBlank { Apps.SPOTIFY }) }.size(70.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF2A2A40)), contentAlignment = Alignment.Center) {
            val art = np.art
            if (art != null) Image(remember(art) { art.asImageBitmap() }, "Abrir la app", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Rounded.MusicNote, null, tint = Soft, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.width(14.dp))
        if (!access) {
            Text("Toca para darle permiso a Joy de manejar la música", color = Color.White, fontSize = 16.sp, maxLines = 2, modifier = Modifier.weight(1f).press {
                runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
            return@Row
        }
        Column(Modifier.weight(1f)) {
            Text(np.title.ifBlank { "Escoge algo para empezar" }, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (np.artist.isNotBlank()) Text(np.artist, color = Color(0xFFB5B8CA), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (np.durationMs > 0) Box(Modifier.padding(top = 9.dp).fillMaxWidth().height(5.dp).drawBehind {
                val r = CornerRadius(size.height); drawRoundRect(Color(0x26FFFFFF), cornerRadius = r); drawRoundRect(Color.White, size = Size(size.width * f, size.height), cornerRadius = r)
            })
        }
        Spacer(Modifier.width(8.dp))
        Round(Icons.Rounded.SkipPrevious, "Anterior", 54, Color.Transparent, Color.White) { media.previous() }
        Round(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Pausar o seguir", 66, Color.White, Color(0xFF12101C)) { if (media.hasSession()) media.playPause() else Spotify.resume(ctx) }
        Round(Icons.Rounded.SkipNext, "Siguiente", 54, Color.Transparent, Color.White) { media.next() }
    }
}

/** Lo que va encima del mapa cuando está al lado de la música: solo lo necesario para manejar. */
@Composable
fun SplitMap(turn: ImageVector?, distance: String, instruction: String, speedKmh: Int, limit: Int?, eta: String?, detail: String, warning: String?, onFullMap: () -> Unit) {
    val chip = RoundedCornerShape(26.dp); val dark = Color(0xF210131D)
    Scaled(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(16.dp)) {
            Column(Modifier.align(Alignment.TopCenter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (turn != null) Row(
                    Modifier.fillMaxWidth().clip(chip).background(Brush.linearGradient(listOf(Color(0xFF3B86FF), Color(0xFF1B49BC)))).padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(turn, null, tint = Color.White, modifier = Modifier.size(50.dp)); Spacer(Modifier.width(14.dp))
                    Column { Text(distance, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp); Text(instruction, color = Color(0xFFE2EBFF), fontSize = 17.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
                if (warning != null) Text(warning, color = Color(0xFF1A1300), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, modifier = Modifier.clip(CircleShape).background(Color(0xFFF5B301)).padding(horizontal = 18.dp, vertical = 11.dp))
            }
            Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val over = limit != null && speedKmh > limit
                Column(Modifier.size(84.dp).clip(chip).background(if (over) Color(0xF2B3212F) else dark), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text("$speedKmh", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 33.sp); Text("km/h", color = Color(0xFFB5B8CA), fontSize = 13.sp)
                }
                if (eta != null) Column(Modifier.height(84.dp).clip(chip).background(dark).padding(horizontal = 20.dp), Arrangement.Center) {
                    Text(eta, color = Color(0xFF6EE7B7), fontSize = 25.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp, maxLines = 1); Text(detail, color = Color(0xFFB5B8CA), fontSize = 14.sp, maxLines = 1)
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).press(onFullMap).size(84.dp).clip(chip).background(dark), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.OpenInFull, "Mapa completo", tint = Color.White, modifier = Modifier.size(34.dp))
            }
        }
    }
}
