package com.yeison.joylauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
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
import androidx.compose.ui.geometry.Offset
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

private val Ink = Neon.Ink
private val Tile = RoundedCornerShape(26.dp)
/** Colores para lo que no trae carátula (o mientras llega). */
private val Mix = listOf(Color(0xFF1F6FE0) to Color(0xFF25C4B8), Color(0xFFE8483F) to Color(0xFFFFB04A), Color(0xFF6A3DF0) to Color(0xFFE05AC0),
    Color(0xFF0F8F6A) to Color(0xFFB6DC4C), Color(0xFF7A3D1F) to Color(0xFFE2A04A), Color(0xFF1C2B66) to Color(0xFF7F8DF0))

/**
 * La música, al lado del mapa: tus playlists, tus Me gusta y buscar. Lo que suena, siempre abajo.
 * Solo le pregunta a Spotify al abrirla, y lo que trae se queda guardado mientras Joy esté prendida.
 */
@Composable
fun MusicSplit(media: MediaHub, driving: Boolean, startTab: Int = 0, listening: Boolean, message: String?, onMic: () -> Unit, onFullMap: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val connected by Spotify.connected.collectAsState()
    val np by media.state.collectAsState()
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(startTab) }
    var lists by remember { mutableStateOf(Spotify.library.playlists) }
    var liked by remember { mutableStateOf(Spotify.library.liked) }
    var found by remember { mutableStateOf<List<Spotify.SpTrack>?>(null) }
    var query by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }   // lo último que tocaste (para marcarlo)
    var retry by remember { mutableIntStateOf(0) }
    var why by remember { mutableStateOf<String?>(null) }      // por qué no salió la lista (se queda en pantalla)
    val relog = { runCatching { Spotify.login(ctx) }.onFailure { note = "No encontré un navegador para entrar a Spotify" }; Unit }
    // Conectaste de nuevo: se piden otra vez las listas
    LaunchedEffect(connected) { if (connected) { if (lists?.isEmpty() == true) lists = null; if (liked?.isEmpty() == true) liked = null } }
    LaunchedEffect(connected, tab, retry) {
        if (!connected) return@LaunchedEffect
        if (tab == 0 && lists.isNullOrEmpty()) Spotify.playlists(ctx).let { l -> lists = l; if (l.isNotEmpty()) Spotify.library.playlists = l else why = Spotify.lastError }
        if (tab == 1 && liked.isNullOrEmpty()) Spotify.liked(ctx).let { l -> liked = l; if (l.isNotEmpty()) Spotify.library.liked = l else why = Spotify.lastError }
    }
    LaunchedEffect(note) { if (note != null) { delay(8000); note = null } }
    val wake = { Actions.mediaKey(ctx, android.view.KeyEvent.KEYCODE_MEDIA_PLAY) }
    fun play(id: String, what: suspend () -> Boolean) {
        picked = id
        scope.launch { if (!what()) { note = Spotify.lastError ?: "No se pudo poner"; picked = null } }
    }
    // El fondo toma el color de la carátula
    val tint = remember(np.art) {
        np.art?.let { b -> runCatching { Color(android.graphics.Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0)) }.getOrNull() } ?: Color(0xFF8A1040)
    }
    Scaled(
        modifier.background(Ink).drawBehind {
            drawRect(Brush.radialGradient(listOf(tint.copy(alpha = 0.5f), Color.Transparent), Offset(size.width * 0.24f, size.height * 0.28f), size.width * 0.72f))
            drawRect(Brush.radialGradient(listOf(Color(0x990A2A5C), Color.Transparent), Offset(size.width * 0.85f, size.height), size.width * 0.6f))
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Player(media)
                Row(Modifier.fillMaxWidth().padding(start = 40.dp, end = 26.dp).height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    listOf("Playlists", "Me gusta", "Buscar").forEachIndexed { i, t ->
                        if (tab == 2 && i < 2 && connected && !driving) Box(Modifier.press { tab = i }.size(46.dp).clip(CircleShape).background(Color(0x17FFFFFF)), contentAlignment = Alignment.Center) {
                            Icon(if (i == 0) Icons.Rounded.LibraryMusic else Icons.Rounded.Favorite, t, tint = Color(0xCCFFFFFF), modifier = Modifier.size(24.dp))
                        } else if (!(tab == 2 && i == 2 && connected && !driving)) Column(Modifier.press { tab = i }.width(IntrinsicSize.Max).padding(vertical = 4.dp)) {
                            Text(t, color = if (tab == i) Color.White else Color(0x80FFFFFF), fontSize = 23.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1)
                            Spacer(Modifier.height(5.dp))
                            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(if (tab == i) Neon.Red else Color.Transparent))
                        }
                    }
                    if (tab == 2 && connected && !driving) {
                        val kb = LocalSoftwareKeyboardController.current
                        fun go() { val q = query.trim(); if (q.isEmpty()) return; kb?.hide(); scope.launch { note = "Buscando $q…"; found = Spotify.find(ctx, q); note = Spotify.lastError } }
                        Row(Modifier.weight(1f).height(52.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).border(1.dp, Color(0x2EFFFFFF), CircleShape).padding(start = 20.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                if (query.isEmpty()) Text("Canción o artista", color = Color(0x80FFFFFF), fontSize = 19.sp, fontFamily = Neon.letter, maxLines = 1)
                                BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(Color.White, 19.sp, fontFamily = Neon.letter), cursorBrush = androidx.compose.ui.graphics.SolidColor(Neon.Red),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }), modifier = Modifier.fillMaxWidth())
                            }
                            NeonButton(Icons.Rounded.Search, "Buscar", 42.dp, Neon.Red, { go() }, glow = false)
                        }
                    } else Spacer(Modifier.weight(1f))
                    NeonButton(Icons.Rounded.Mic, "Pedir una canción", 50.dp, if (listening) Neon.Red else Color(0x24FFFFFF), onMic, glow = listening)
                }
                Box(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp, bottom = 18.dp)) {
                    when {
                        !connected -> Connect(onConnect = relog, onOpen = { Apps.launch(ctx, Apps.SPOTIFY) })
                        tab == 0 -> lists.let { l ->
                            if (l == null) Hint("Trayendo tus playlists…")
                            else if (l.isEmpty()) Retry(why ?: "No encontré playlists en tu cuenta", relog) { lists = null; retry++ }
                            else LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(start = 40.dp, end = 40.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxHeight()) {
                                itemsIndexed(l, key = { _, p -> p.uri }) { i, p ->
                                    Box(Modifier.press { play(p.uri) { Spotify.playContext(ctx, p.uri, wake) } }.width(150.dp).fillMaxHeight(0.98f).clip(Tile).then(if (picked == p.uri) Modifier.border(3.dp, Neon.Red, Tile) else Modifier)) {
                                        Cover(p.image, i, Modifier.fillMaxSize())
                                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.38f to Color.Transparent, 1f to Color(0xE6000000))))
                                        Text(p.name, color = Color.White, fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(start = 15.dp, end = 10.dp, bottom = 13.dp))
                                    }
                                }
                            }
                        }
                        tab == 1 -> liked.let { l ->
                            if (l == null) Hint("Trayendo tus Me gusta…")
                            else if (l.isEmpty()) Retry(why ?: "Todavía no tienes canciones en Me gusta", relog) { liked = null; retry++ }
                            else Songs(l, np.title) { i -> play(l[i].uri) { Spotify.playList(ctx, l, i, wake) } }
                        }
                        driving && found == null -> Row(Modifier.fillMaxSize().padding(horizontal = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                            NeonButton(Icons.Rounded.Mic, "Hablar", 92.dp, Neon.Red, onMic); Spacer(Modifier.width(24.dp))
                            Column { Text("Vas manejando: dímelo", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter); Text("Toca y di “pon” y la canción o el artista", color = Neon.Rose, fontSize = 18.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter) }
                        }
                        else -> found.let { l -> if (l == null) Hint("Escribe o dime qué quieres oír") else if (l.isEmpty()) Hint(Spotify.lastError ?: "No encontré eso") else Songs(l, np.title) { i -> play(l[i].uri) { Spotify.playList(ctx, l, i, wake) } } }
                    }
                }
            }
            // El borde se deshace contra el mapa (deja pasar los toques)
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Ink, startX = size.width * 0.88f, endX = size.width)) })
            (note ?: message?.takeIf { it.isNotBlank() })?.let {
                Text(it, color = Color.White, fontSize = 18.sp, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).widthIn(max = 520.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xF7221624)).border(1.dp, Neon.Red.copy(alpha = 0.6f), RoundedCornerShape(24.dp)).padding(horizontal = 22.dp, vertical = 13.dp))
            }
        }
    }
}

/** Lo que está sonando, de cualquier app: carátula redonda con el ecualizador alrededor. */
@Composable
private fun Player(media: MediaHub) {
    val ctx = LocalContext.current
    val np by media.state.collectAsState()
    val access by media.hasAccess.collectAsState()
    var f by remember { mutableFloatStateOf(0f) }
    var beat by remember { mutableIntStateOf(0) }
    // Sin el permiso de música, lo que suena se le pregunta a tu cuenta y los botones van como los del timón
    var web by remember { mutableStateOf<Spotify.Now?>(null) }
    var ask by remember { mutableIntStateOf(0) }
    val connected by Spotify.connected.collectAsState()
    LaunchedEffect(access, connected, ask) {
        if (access || !connected) { web = null; return@LaunchedEffect }
        if (ask > 0) delay(900)
        while (true) { web = Spotify.now(ctx); delay(8000) }
    }
    val playing = if (access) np.isPlaying else web?.playing == true
    fun key(code: Int) { Actions.mediaKey(ctx, code); ask++ }
    LaunchedEffect(np.title, np.isPlaying, np.durationMs, web) {
        fun read() = if (!access) web?.progress ?: 0f else if (np.durationMs > 0) (media.currentPosition().toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f
        f = read()
        // 5 veces por segundo, y solo mientras suena: se repinta el aro, no la pantalla
        while (playing) { delay(200); beat++; if (beat % 5 == 0) f = read() }
    }
    Row(Modifier.fillMaxWidth().height(322.dp).padding(start = 24.dp, top = 14.dp, end = 26.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            PulseRing({ f }, { beat }, playing, Neon.Red, Modifier)
            Box(Modifier.press { Apps.launch(ctx, np.packageName.ifBlank { Apps.SPOTIFY }) }.size(208.dp).clip(CircleShape)) {
                Cover(if (access) null else web?.image, 1, Modifier.fillMaxSize(), 74)
                np.art?.let { art -> Image(remember(art) { art.asImageBitmap() }, "Abrir la app de música", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
        }
        Column(Modifier.weight(1f).padding(start = 22.dp)) {
            val title = (if (access) np.title else web?.title.orEmpty()).ifBlank { "Escoge algo para empezar" }
            val artist = if (access) np.artist else web?.artist.orEmpty()
            Text(title, color = Color.White, fontSize = if (title.length > 26) 30.sp else 38.sp, lineHeight = if (title.length > 26) 33.sp else 41.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (artist.isNotBlank()) Text(artist, color = Neon.Rose, fontSize = 20.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonButton(Icons.Rounded.SkipPrevious, "Anterior", 62.dp, Color.Transparent, { if (access) media.previous() else key(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) }, glow = false, iconSize = 44.dp)
                NeonButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Pausar o seguir", 80.dp, Neon.Red, { if (media.hasSession()) media.playPause() else if (web != null) key(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) else Spotify.resume(ctx) }, iconSize = 46.dp)
                NeonButton(Icons.Rounded.SkipNext, "Siguiente", 62.dp, Color.Transparent, { if (access) media.next() else key(android.view.KeyEvent.KEYCODE_MEDIA_NEXT) }, glow = false, iconSize = 44.dp)
            }
            if (!access) Row(Modifier.padding(top = 14.dp).press { allowMusic(ctx) }.clip(CircleShape).background(Color(0x1FFFFFFF)).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Dar permiso de música", color = Neon.Rose, fontSize = 17.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Cover(image: String?, i: Int, modifier: Modifier, icon: Int = 40) {
    val ctx = LocalContext.current
    val (from, to) = Mix[Math.floorMod(i, Mix.size)]
    Box(modifier.background(Brush.linearGradient(listOf(from, to))), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color(0x99FFFFFF), modifier = Modifier.size(icon.dp))
        // Pequeñas y sin transparencia: ocupan mucha menos memoria
        if (image != null) coil.compose.AsyncImage(
            model = remember(image) { coil.request.ImageRequest.Builder(ctx).data(image).size(200).bitmapConfig(android.graphics.Bitmap.Config.RGB_565).allowHardware(false).build() },
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** Canciones en dos renglones que corren de lado. */
@Composable
private fun Songs(l: List<Spotify.SpTrack>, now: String, onPlay: (Int) -> Unit) {
    val cur = Actions.norm(now)
    LazyHorizontalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 40.dp, end = 40.dp), modifier = Modifier.fillMaxSize()) {
        items(l.size) { i ->
            val t = l[i]; val on = cur.isNotEmpty() && Actions.norm(t.name) == cur
            Row(
                Modifier.press { onPlay(i) }.width(262.dp).fillMaxHeight().clip(Tile).background(if (on) Neon.Red.copy(alpha = 0.28f) else Color(0x14FFFFFF)).then(if (on) Modifier.border(2.dp, Neon.Red, Tile) else Modifier).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(18.dp))) { Cover(t.image, i, Modifier.fillMaxSize(), 28) }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, color = Color.White, fontSize = 19.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = Color(0x99FFFFFF), fontSize = 16.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Abre la pantalla del permiso. En Android 13 o más, a las apps instaladas por APK hay que desbloqueárselo primero. */
internal fun allowMusic(ctx: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT >= 33) android.widget.Toast.makeText(ctx, "Si Joy sale en gris: Ajustes → Aplicaciones → Joy Launcher → los tres puntos → Permitir ajustes restringidos", android.widget.Toast.LENGTH_LONG).show()
    val new = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
    runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(new)) }
        .recoverCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(new)) }
}

@Composable
private fun Hint(t: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(t, color = Color(0x99FFFFFF), fontSize = 21.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter) }

@Composable
private fun Retry(t: String, onLogin: () -> Unit, onClick: () -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Text(t, color = Color.White, fontSize = 20.sp, fontFamily = Neon.letter, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Big("Intentar otra vez", Neon.Red, onClick); Big("Volver a conectar", Color(0x26FFFFFF), onLogin) }
}

@Composable
private fun Big(t: String, bg: Color, onClick: () -> Unit) =
    Box(Modifier.press(onClick).height(58.dp).clip(CircleShape).background(bg).padding(horizontal = 28.dp), contentAlignment = Alignment.Center) { Text(t, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1) }

@Composable
private fun Connect(onConnect: () -> Unit, onOpen: () -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 40.dp), Arrangement.Center) {
    Text("Conecta tu Spotify", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter)
    Text("Una sola vez, y aquí salen tus playlists", color = Neon.Rose, fontSize = 19.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter)
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Big("Conectar", Neon.Red, onConnect); Big("Abrir Spotify", Color(0x26FFFFFF), onOpen) }
}

/** Lo que va encima del mapa cuando está al lado de la música: solo lo necesario para manejar. */
@Composable
fun SplitMap(turn: ImageVector?, distance: String, instruction: String, speedKmh: Int, limit: Int?, eta: String?, detail: String, warning: String?, onFullMap: () -> Unit) {
    Scaled(Modifier.fillMaxSize().drawBehind {
        // El mapa se funde con la música, y arriba y abajo se oscurece para que se lea
        drawRect(Brush.horizontalGradient(listOf(Ink, Color.Transparent), 0f, size.width * 0.24f))
        drawRect(Brush.verticalGradient(0f to Color(0xE6050813), 0.32f to Color.Transparent, 0.74f to Color.Transparent, 1f to Color(0xD9050813)))
    }) {
        Box(Modifier.fillMaxSize().padding(start = 18.dp, end = 26.dp, top = 28.dp, bottom = 28.dp)) {
            Column(Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (turn != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    NeonButton(turn, "Próximo giro", 76.dp, Neon.Blue, null, iconSize = 50.dp); Spacer(Modifier.width(16.dp))
                    Column {
                        Text(distance, color = Color.White, fontSize = 38.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1)
                        Text(instruction, color = Neon.Sky, fontSize = 19.sp, lineHeight = 22.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (warning != null) Text(warning, color = Color(0xFF1A1300), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFFFFC02E)).padding(horizontal = 18.dp, vertical = 11.dp))
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val over = limit != null && speedKmh > limit
                Column(Modifier.size(94.dp).then(if (over) Modifier.glow(Neon.Red) else Modifier).clip(CircleShape).background(Color(0xD9050813)).border(3.dp, if (over) Neon.Red else Neon.Blue, CircleShape), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text("$speedKmh", color = Color.White, fontSize = 35.sp, lineHeight = 37.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter); Text("km/h", color = Neon.Sky, fontSize = 14.sp, lineHeight = 16.sp, fontFamily = Neon.letter)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    if (eta != null) { Text(eta, color = Color.White, fontSize = 27.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1); Text(detail, color = Neon.Sky, fontSize = 17.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1) }
                }
                NeonButton(Icons.Rounded.OpenInFull, "Mapa completo", 66.dp, Color(0x2EFFFFFF), onFullMap, glow = false, iconSize = 30.dp)
            }
        }
    }
}
