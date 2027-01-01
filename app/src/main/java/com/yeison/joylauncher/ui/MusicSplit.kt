package com.yeison.joylauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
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

/** Franja donde la música y el mapa se funden, como parte del alto de la pantalla. */
const val MUSIC_FADE = 0.38f

/** Bajada suave (sin escalones ni una raya donde empieza o termina). */
fun softFade(color: Color, from: Float, to: Float): Array<Pair<Float, Color>> = Array(17) { i ->
    val t = i / 16f; val s = t * t * (3 - 2 * t)
    (from + (to - from) * t) to color.copy(alpha = color.alpha * (1 - s))
}

/** El mapa se alarga por debajo de la música lo que mide la franja. */
fun Modifier.underMusic(on: Boolean) = this.layout { m, c ->
    val extra = if (on) (c.maxHeight * MUSIC_FADE).toInt() else 0
    val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra, minHeight = c.maxHeight))
    layout(c.maxWidth, c.maxHeight) { p.place(-extra, 0) }
}

/** Fondo redondeado a la izquierda que se deshace hacia el mapa: nunca se le ve el borde derecho. */
private fun Modifier.melt(color: Color, corner: androidx.compose.ui.unit.Dp) = drawBehind {
    val r = androidx.compose.ui.geometry.CornerRadius(corner.toPx())
    drawRoundRect(Brush.horizontalGradient(*softFade(color, 0.25f, 0.92f)), cornerRadius = r)
}

/** La tarjeta [i] se va desvaneciendo al pasar por el borde, encima del mapa. */
private fun Modifier.fadeOut(state: androidx.compose.foundation.lazy.LazyListState, i: Int) = graphicsLayer {
    val info = state.layoutInfo; val it = info.visibleItemsInfo.firstOrNull { v -> v.index == i } ?: return@graphicsLayer
    alpha = cardAlpha((it.offset - info.viewportStartOffset + it.size / 2f) / info.viewportSize.width.coerceAtLeast(1))
}

/** Opacidad según por dónde va el centro de la tarjeta (0 = izquierda, 1 = borde derecho). */
fun cardAlpha(at: Float): Float { val t = ((at - 0.78f) / 0.27f).coerceIn(0f, 1f); return 1f - t * t * (3 - 2 * t) }

/**
 * La música, al lado del mapa: tus playlists con todas sus canciones, tus Me gusta y buscar. Lo que suena, siempre a la mano.
 * Solo le pregunta a Spotify al abrirla, y lo que trae se queda guardado un rato.
 */
@Composable
fun MusicSplit(media: MediaHub, driving: Boolean, startTab: Int = 0, listening: Boolean, message: String?, onMic: () -> Unit, onFullMap: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val connected by Spotify.connected.collectAsState()
    val np by media.state.collectAsState()
    val scope = rememberCoroutineScope()
    val deck = rememberDeck(media)
    var open by remember { mutableStateOf(if (startTab == 1) Spotify.LIKED else null) }   // la lista abierta
    var searching by remember { mutableStateOf(startTab == 2) }
    var lists by remember { mutableStateOf(Spotify.library.playlists) }
    val row = rememberLazyListState()
    var note by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }   // lo último que tocaste (para marcarlo)
    var retry by remember { mutableIntStateOf(0) }
    var why by remember { mutableStateOf<String?>(null) }      // por qué no salió la lista (se queda en pantalla)
    val relog = { runCatching { Spotify.login(ctx) }.onFailure { note = "No encontré un navegador para entrar a Spotify" }; Unit }
    LaunchedEffect(connected, retry) {
        if (!connected) { open = null; searching = false; return@LaunchedEffect }
        if (!Spotify.library.playlists.isNullOrEmpty()) { lists = Spotify.library.playlists; return@LaunchedEffect }
        // Primero las de la última vez; las de ahora llegan apenas haya internet, sin tocar nada
        if (lists.isNullOrEmpty()) lists = Spotify.savedPlaylists(ctx).ifEmpty { null }
        var wait = 2_000L
        while (true) {
            val l = Spotify.playlists(ctx); val e = Spotify.lastError
            if (l.isNotEmpty()) { lists = l; Spotify.keepPlaylists(ctx, l); why = null; break }
            why = e; if (lists == null) lists = emptyList()
            if (e != Spotify.OFFLINE) break
            delay(wait); wait = (wait * 3 / 2).coerceAtMost(10_000)
        }
    }
    androidx.compose.runtime.DisposableEffect(connected) { if (connected) Spotify.hold(ctx); onDispose { Spotify.release(ctx) } }
    LaunchedEffect(note) { if (note != null) { delay(8000); note = null } }
    androidx.activity.compose.BackHandler(open != null || searching) { if (open != null) open = null else searching = false }
    val wake = { Actions.mediaKey(ctx, android.view.KeyEvent.KEYCODE_MEDIA_PLAY) }
    var busy by remember { mutableStateOf<String?>(null) }     // "Poniendo…": que se vea que sí te oyó
    var fail by remember { mutableStateOf<Triple<String, String, String>?>(null) }   // qué pasó, detalle y qué era
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    fun play(id: String, name: String, what: suspend () -> Boolean) {
        picked = id; fail = null; busy = "Poniendo $name…"
        job[0]?.cancel()      // tocaste otra: la de antes ya no va
        job[0] = scope.launch {
            val ok = what(); busy = null
            if (!ok) { picked = null; fail = Triple(Spotify.lastError ?: "No se pudo poner", Spotify.trace, id) }
            else {
                deck.refresh()
                val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
                if (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0) note = "Ya está sonando, pero el volumen está en cero"
            }
        }
    }
    fun start(s: Spotify.Source, l: List<Spotify.SpTrack>, t: Spotify.SpTrack?, mix: Boolean?) = play(t?.uri ?: s.uri, t?.name ?: s.name) { Spotify.playSource(ctx, s, l, t, mix, wake) }
    // El fondo toma el color de la carátula
    val tint = remember(np.art) {
        np.art?.let { b -> runCatching { Color(android.graphics.Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0)) }.getOrNull() } ?: Color(0xFF8A1040)
    }
    Scaled(
        modifier.drawBehind {
            // Fondo firme donde se lee, y en la última franja se deshace hasta que solo queda el mapa
            val edge = 1f - size.height * MUSIC_FADE / size.width
            drawRect(Brush.horizontalGradient(*softFade(Ink, edge, 1f)))
            drawRect(Brush.radialGradient(*softFade(tint.copy(alpha = 0.5f), 0f, 1f), center = Offset(size.width * 0.24f, size.height * 0.28f), radius = size.width * 0.74f))
            drawRect(Brush.radialGradient(*softFade(Color(0x990A2A5C), 0f, 1f), center = Offset(size.width * 0.55f, size.height), radius = size.width * 0.45f))
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            val src = open
            when {
                src != null && connected -> SongsPage(src, deck, picked, onBack = { open = null }, onLogin = relog, onPlay = { l, t, mix -> start(src, l, t, mix) })
                searching && connected -> SearchPage(deck, picked, driving, listening, onMic, onBack = { searching = false }, onOpen = { open = it },
                    onPlay = { l, i -> play(l[i].uri, l[i].name) { Spotify.playList(ctx, l, i, wake) } })
                else -> Column(Modifier.fillMaxSize()) {
                    Player(deck)
                    Row(Modifier.fillMaxWidth().padding(start = 40.dp, end = 86.dp).height(80.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column(Modifier.width(IntrinsicSize.Max).padding(vertical = 4.dp)) {
                            Text("Playlists", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1)
                            Spacer(Modifier.height(5.dp)); Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Neon.Red))
                        }
                        if (connected) {
                            Chip("Me gusta", Icons.Rounded.Favorite) { open = Spotify.LIKED }
                            // Manejando no se escribe: se dice
                            Chip("Buscar", Icons.Rounded.Search) { if (driving) onMic() else searching = true }
                        }
                        Spacer(Modifier.weight(1f))
                        MicButton(76.dp, listening, onMic, "Pedir una canción")
                    }
                    Box(Modifier.fillMaxWidth().weight(1f).padding(top = 10.dp, bottom = 18.dp)) {
                        if (!connected) Connect(onConnect = relog, onOpen = { Apps.launch(ctx, Apps.SPOTIFY) })
                        else lists.let { l ->
                            if (l == null) Hint("Trayendo tus playlists…")
                            else if (l.isEmpty()) Retry(why ?: "No encontré playlists en tu cuenta", relog) { lists = null; retry++ }
                            else LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(start = 40.dp, end = 150.dp), modifier = Modifier.fillMaxHeight()) {
                                itemsIndexed(l, key = { _, p -> p.uri }) { i, p ->
                                    val s = Spotify.Source(Spotify.Kind.PLAYLIST, p.name, p.uri, p.image)
                                    Box(Modifier.fadeOut(row, i)) { Card(s, i, 150, picked == p.uri, onPlay = { start(s, emptyList(), null, null) }) { open = s } }
                                }
                            }
                        }
                    }
                }
            }
            fail?.let { (msg, detail, uri) ->
                Failed(msg, detail, Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp, start = 20.dp, end = 110.dp), onOpen = { fail = null; if (!Spotify.openApp(ctx, uri)) note = "No pude abrir Spotify" }, onClose = { fail = null })
            } ?: (busy ?: note ?: message?.takeIf { it.isNotBlank() })?.let {
                Text(it, color = Color.White, fontSize = 18.sp, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 24.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xF7221624)).border(1.dp, Neon.Red.copy(alpha = 0.6f), RoundedCornerShape(24.dp)).padding(horizontal = 22.dp, vertical = 13.dp))
            }
        }
    }
}

/** Por qué no sonó. Se queda hasta que la cierres, con el detalle para poder arreglarlo. */
@Composable
private fun Failed(msg: String, detail: String, modifier: Modifier, onOpen: () -> Unit, onClose: () -> Unit) =
    Column(modifier.fillMaxWidth().clip(Tile).background(Color(0xFA221624)).border(1.dp, Neon.Red.copy(alpha = 0.6f), Tile).padding(horizontal = 24.dp, vertical = 18.dp)) {
        Text("No sonó", color = Neon.Rose, fontSize = 16.sp, fontFamily = Neon.letter)
        Text(msg, color = Color.White, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (detail.isNotBlank()) Text(detail, color = Color(0x99FFFFFF), fontSize = 13.sp, lineHeight = 16.sp, fontFamily = Neon.letter, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { Big("Abrir en Spotify", Neon.Red, onOpen); Big("Cerrar", Color(0x26FFFFFF), onClose) }
    }

@Composable
private fun Chip(t: String, icon: ImageVector, onClick: () -> Unit) = Row(Modifier.press(onClick).height(46.dp).clip(CircleShape).background(Color(0x17FFFFFF)).padding(start = 14.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, tint = Neon.Rose, modifier = Modifier.size(21.dp)); Spacer(Modifier.width(8.dp))
    Text(t, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1)
}

/** Una playlist o un álbum. Tocarla la abre; el botón rojo la pone de una. */
@Composable
private fun Card(s: Spotify.Source, i: Int, width: Int, on: Boolean, onPlay: (() -> Unit)?, onClick: () -> Unit) =
    Box(Modifier.press(onClick).width(width.dp).fillMaxHeight().clip(Tile).then(if (on) Modifier.border(3.dp, Neon.Red, Tile) else Modifier)) {
        Cover(s.image, i, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.38f to Color.Transparent, 1f to Color(0xE6000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 10.dp, bottom = 12.dp)) {
            Text(s.name, color = Color.White, fontSize = if (width < 140) 17.sp else 20.sp, lineHeight = if (width < 140) 19.sp else 22.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (s.detail.isNotBlank()) Text(s.detail, color = Color(0xB3FFFFFF), fontSize = 13.sp, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onPlay != null) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { NeonButton(Icons.Rounded.PlayArrow, "Poner ${s.name}", 46.dp, Neon.Red, onPlay, glow = false, iconSize = 28.dp) }
    }

/** Una lista abierta: todas sus canciones para bajar y escoger. */
@Composable
private fun SongsPage(src: Spotify.Source, deck: Deck, picked: String?, onBack: () -> Unit, onLogin: () -> Unit, onPlay: (List<Spotify.SpTrack>, Spotify.SpTrack?, Boolean?) -> Unit) {
    val ctx = LocalContext.current
    var songs by remember(src.uri) { mutableStateOf(Spotify.library.songs(src.uri)) }
    var why by remember(src.uri) { mutableStateOf<String?>(null) }
    var retry by remember(src.uri) { mutableIntStateOf(0) }
    val ls = remember(src.uri) { androidx.compose.foundation.lazy.LazyListState() }
    LaunchedEffect(src.uri, retry) {
        suspend fun more(): Boolean {
            val s = Spotify.songs(ctx, src, songs) ?: run { why = Spotify.lastError ?: "Sin conexión con Spotify"; return false }
            songs = s; Spotify.library.keep(src.uri, s); return true
        }
        while (songs == null && !more()) { if (why != Spotify.OFFLINE) return@LaunchedEffect; delay(3_000) }
        // Lo demás se va trayendo a medida que bajas
        snapshotFlow { ls.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            while (songs?.next != null && last >= (songs?.list?.size ?: 0) - 12) if (!more()) break
        }
    }
    Column(Modifier.fillMaxSize()) {
        val l = songs?.list.orEmpty()
        Row(Modifier.fillMaxWidth().height(132.dp).padding(start = 22.dp, end = 80.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Back(onBack); Spacer(Modifier.width(12.dp))
            Box(Modifier.size(92.dp).clip(RoundedCornerShape(22.dp))) {
                if (src.kind == Spotify.Kind.LIKED) Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Neon.Red, Color(0xFF6A3DF0)))), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(42.dp)) }
                else Cover(src.image, src.name.length, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(src.name, color = Color.White, fontSize = if (src.name.length > 16) 24.sp else 30.sp, lineHeight = if (src.name.length > 16) 27.sp else 33.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis)
                songs?.let { Text(if (it.total == 1) "1 canción" else "${it.total} canciones", color = Neon.Rose, fontSize = 17.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter) }
            }
            NeonButton(Icons.Rounded.Shuffle, "Mezclar", 54.dp, Color(0x24FFFFFF), { onPlay(l, null, true) }, glow = false, iconSize = 27.dp)
            Spacer(Modifier.width(12.dp))
            NeonButton(Icons.Rounded.PlayArrow, "Poner todo", 68.dp, Neon.Red, { onPlay(l, null, false) }, iconSize = 42.dp)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (songs == null && why == null) Hint("Trayendo las canciones…")
            else if (songs == null) Retry(why!!, onLogin) { why = null; retry++ }
            else if (l.isEmpty()) Hint("Aquí no hay canciones todavía")
            else SongList(l, deck, picked, ls, songs?.next != null) { onPlay(l, l[it], null) }
        }
        Mini(deck)
    }
}

/** Buscar mientras escribes: canciones, álbumes y playlists. */
@Composable
private fun SearchPage(deck: Deck, picked: String?, driving: Boolean, listening: Boolean, onMic: () -> Unit, onBack: () -> Unit, onOpen: (Spotify.Source) -> Unit, onPlay: (List<Spotify.SpTrack>, Int) -> Unit) {
    val ctx = LocalContext.current
    val kb = LocalSoftwareKeyboardController.current
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<Spotify.Results?>(null) }
    var state by remember { mutableStateOf<String?>(null) }
    val row = rememberLazyListState()
    LaunchedEffect(query) {
        val q = query.trim(); if (q.length < 2) { state = null; return@LaunchedEffect }
        delay(600); if (found == null) state = "Buscando…"
        val r = Spotify.find(ctx, q); found = r
        state = if (r == null) Spotify.lastError ?: "Sin conexión con Spotify" else if (r.songs.isEmpty() && r.sources.isEmpty()) "No encontré “$q”" else null
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(96.dp).padding(start = 22.dp, end = 80.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Back(onBack)
            Row(Modifier.weight(1f).height(58.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).border(1.dp, Color(0x2EFFFFFF), CircleShape).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = Neon.Rose, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(if (driving) "Vas manejando: dímelo" else "Canción, artista o playlist", color = Color(0x80FFFFFF), fontSize = 20.sp, fontFamily = Neon.letter, maxLines = 1)
                    BasicTextField(query, { query = it }, enabled = !driving, singleLine = true, textStyle = TextStyle(Color.White, 20.sp, fontFamily = Neon.letter), cursorBrush = androidx.compose.ui.graphics.SolidColor(Neon.Red),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { kb?.hide() }), modifier = Modifier.fillMaxWidth())
                }
            }
            MicButton(74.dp, listening, onMic, "Pedir una canción")
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val r = found
            if (state != null) Hint(state!!)
            else if (r == null) Hint("Escribe o dime qué quieres oír")
            else Column(Modifier.fillMaxSize()) {
                if (r.sources.isNotEmpty()) LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 22.dp, end = 150.dp), modifier = Modifier.height(132.dp)) {
                    itemsIndexed(r.sources) { i, s -> Box(Modifier.fadeOut(row, i)) { Card(s, i, 132, false, null) { kb?.hide(); onOpen(s) } } }
                }
                SongList(r.songs, deck, picked, rememberLazyListState(), false) { kb?.hide(); onPlay(r.songs, it) }
            }
        }
        Mini(deck)
    }
}

@Composable
private fun Back(onClick: () -> Unit) = NeonButton(Icons.Rounded.ArrowBack, "Volver", 54.dp, Color(0x24FFFFFF), onClick, glow = false, iconSize = 28.dp)

/** Canciones hacia abajo, en renglones grandes para el dedo. */
@Composable
private fun SongList(l: List<Spotify.SpTrack>, deck: Deck, picked: String?, state: androidx.compose.foundation.lazy.LazyListState, more: Boolean, onPlay: (Int) -> Unit) {
    val cur = Actions.norm(deck.title)
    LazyColumn(state = state, contentPadding = PaddingValues(start = 22.dp, end = 0.dp, top = 6.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxSize()) {
        itemsIndexed(l, key = { _, t -> t.uri }) { i, t ->
            val on = if (cur.isNotEmpty()) Actions.norm(t.name) == cur else picked == t.uri
            Row(Modifier.press { onPlay(i) }.fillMaxWidth().height(70.dp).then(if (on) Modifier.melt(Neon.Red.copy(alpha = 0.42f), 20.dp) else Modifier).padding(start = 8.dp, end = 118.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(15.dp))) {
                    Cover(t.image, i, Modifier.fillMaxSize(), 26)
                    // La que suena se marca en su carátula, no con una caja encima del mapa
                    if (on) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.GraphicEq, "Sonando", tint = Color.White, modifier = Modifier.size(32.dp)) }
                }
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(t.name, color = Color.White, fontSize = 21.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = if (on) Neon.Rose else Color(0x99FFFFFF), fontSize = 16.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (more) item { Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) { Text("Trayendo más…", color = Color(0x80FFFFFF), fontSize = 17.sp, fontFamily = Neon.letter) } }
    }
}

/** Lo que suena y cómo manejarlo. Con el permiso de música sale de Android; sin él, se le pregunta a tu cuenta y los botones van como los del timón. */
@Stable
class Deck {
    var title by mutableStateOf(""); var artist by mutableStateOf("")
    var art by mutableStateOf<android.graphics.Bitmap?>(null); var image by mutableStateOf<String?>(null)
    var playing by mutableStateOf(false); var access by mutableStateOf(false); var app by mutableStateOf("")
    var progress by mutableFloatStateOf(0f); var beat by mutableIntStateOf(0)
    internal var ask by mutableIntStateOf(0)
    var previous: () -> Unit = {}; var toggle: () -> Unit = {}; var next: () -> Unit = {}
    fun refresh() { ask++ }
}

@Composable
private fun rememberDeck(media: MediaHub): Deck {
    val ctx = LocalContext.current
    val np by media.state.collectAsState()
    val access by media.hasAccess.collectAsState()
    val connected by Spotify.connected.collectAsState()
    var web by remember { mutableStateOf<Spotify.Now?>(null) }
    val d = remember { Deck() }
    LaunchedEffect(access, connected, d.ask) {
        if (access || !connected) { web = null; return@LaunchedEffect }
        if (d.ask > 0) delay(900)
        while (true) { web = Spotify.now(ctx); delay(8000) }
    }
    val w = web
    d.access = access; d.app = np.packageName
    d.title = if (access) np.title else w?.title.orEmpty(); d.artist = if (access) np.artist else w?.artist.orEmpty()
    d.art = if (access) np.art else null; d.image = if (access) null else w?.image; d.playing = if (access) np.isPlaying else w?.playing == true
    fun key(code: Int) { Actions.mediaKey(ctx, code); d.ask++ }
    d.previous = { if (access) media.previous() else key(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
    d.next = { if (access) media.next() else key(android.view.KeyEvent.KEYCODE_MEDIA_NEXT) }
    d.toggle = { if (media.hasSession()) media.playPause() else if (w != null) key(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) else Spotify.resume(ctx) }
    LaunchedEffect(np.title, np.isPlaying, np.durationMs, web) {
        fun read() = if (!access) w?.progress ?: 0f else if (np.durationMs > 0) (media.currentPosition().toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f
        d.progress = read()
        // 5 veces por segundo, y solo mientras suena: se repinta el aro, no la pantalla
        while (d.playing) { delay(200); d.beat++; if (d.beat % 5 == 0) d.progress = read() }
    }
    return d
}

@Composable
private fun DeckArt(d: Deck, icon: Int) {
    Cover(d.image, 1, Modifier.fillMaxSize(), icon)
    d.art?.let { art -> Image(remember(art) { art.asImageBitmap() }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
}

/** Lo que suena, en una barra: para no perderlo mientras escoges. */
@Composable
private fun Mini(d: Deck) {
    Box(Modifier.fillMaxWidth().height(92.dp).padding(start = 18.dp, top = 6.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxSize().melt(Color(0xF0281524), 37.dp).padding(start = 9.dp, end = 96.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).drawBehind {
                // El avance de la canción, alrededor de la carátula
                drawCircle(Color(0x30FFFFFF), style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
                drawArc(Neon.Red, -90f, 360f * d.progress, false, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }.padding(5.dp).clip(CircleShape)) { DeckArt(d, 24) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(d.title.ifBlank { "Nada sonando" }, color = Color.White, fontSize = 19.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (d.artist.isNotBlank()) Text(d.artist, color = Neon.Rose, fontSize = 15.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            NeonButton(Icons.Rounded.SkipPrevious, "Anterior", 50.dp, Color.Transparent, d.previous, glow = false, iconSize = 34.dp)
            NeonButton(if (d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Pausar o seguir", 56.dp, Neon.Red, d.toggle, glow = false, iconSize = 34.dp)
            NeonButton(Icons.Rounded.SkipNext, "Siguiente", 50.dp, Color.Transparent, d.next, glow = false, iconSize = 34.dp)
        }
    }
}

/** Lo que está sonando, de cualquier app: carátula redonda con el ecualizador alrededor. */
@Composable
private fun Player(d: Deck) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().height(302.dp).padding(start = 22.dp, top = 10.dp, end = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            PulseRing({ d.progress }, { d.beat }, d.playing, Neon.Red, Modifier)
            Box(Modifier.press { Apps.launch(ctx, d.app.ifBlank { Apps.SPOTIFY }) }.size(194.dp).clip(CircleShape)) { DeckArt(d, 74) }
        }
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            val title = d.title.ifBlank { "Escoge algo para empezar" }; val artist = d.artist
            Text(title, color = Color.White, fontSize = if (title.length > 20) 28.sp else 36.sp, lineHeight = if (title.length > 20) 31.sp else 39.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (artist.isNotBlank()) Text(artist, color = Neon.Rose, fontSize = 20.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                NeonButton(Icons.Rounded.SkipPrevious, "Anterior", 58.dp, Color.Transparent, d.previous, glow = false, iconSize = 44.dp)
                NeonButton(if (d.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Pausar o seguir", 80.dp, Neon.Red, d.toggle, iconSize = 46.dp)
                NeonButton(Icons.Rounded.SkipNext, "Siguiente", 58.dp, Color.Transparent, d.next, glow = false, iconSize = 44.dp)
            }
            if (!d.access) Row(Modifier.padding(top = 14.dp).press { allowMusic(ctx) }.clip(CircleShape).background(Color(0x1FFFFFFF)).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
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
    if (t == Spotify.OFFLINE) {
        // Tu cuenta sigue conectada: aquí no hay nada que volver a conectar
        Text("Esperando el internet del celular…", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text("Apenas llegue, tu música sale sola", color = Neon.Rose, fontSize = 18.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(14.dp)); Big("Intentar ya", Color(0x26FFFFFF), onClick)
        return@Column
    }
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
fun SplitMap(turn: ImageVector?, distance: String, instruction: String, speedKmh: Int, limit: Int?, eta: String?, detail: String, warning: String?, notice: com.yeison.joylauncher.data.RoadNotice? = null, onFullMap: () -> Unit) {
    Scaled(Modifier.fillMaxSize().drawBehind {
        // Arriba y abajo se oscurece para que se lea; sigue por debajo de la música para que no se note dónde empieza
        val o = size.height * MUSIC_FADE; val at = Offset(-o, 0f); val sz = androidx.compose.ui.geometry.Size(size.width + o, size.height)
        drawRect(Brush.verticalGradient(*softFade(Color(0xE6050813), 0f, 0.36f)), at, sz)
        drawRect(Brush.verticalGradient(*softFade(Color(0xD9050813), 1f, 0.7f).reversedArray()), at, sz)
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
                RoadNoticeCard(notice)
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
