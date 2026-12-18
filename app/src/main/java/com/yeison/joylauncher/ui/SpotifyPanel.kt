package com.yeison.joylauncher.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yeison.joylauncher.data.Actions
import com.yeison.joylauncher.data.Spotify
import com.yeison.joylauncher.data.SpotifyLib
import com.yeison.joylauncher.data.SpotifyLib.Album
import com.yeison.joylauncher.data.SpotifyLib.Artist
import com.yeison.joylauncher.data.SpotifyLib.Playlist
import com.yeison.joylauncher.data.SpotifyLib.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pantallas del panel de Spotify. */
sealed class SpScreen {
    object Home : SpScreen()
    object Search : SpScreen()
    object Library : SpScreen()
    object Liked : SpScreen()
    data class ArtistPage(val id: String, val name: String, val image: String?) : SpScreen()
    data class AlbumPage(val id: String, val name: String, val image: String?) : SpScreen()
    data class PlaylistPage(val pl: Playlist) : SpScreen()
}

/** Lo que se ve en el panel queda guardado aunque lo cierres (no recarga todo cada vez). */
object SpNav {
    val stack = mutableStateListOf<SpScreen>(SpScreen.Home)
    fun open(s: SpScreen) { stack.clear(); stack.add(SpScreen.Home); if (s != SpScreen.Home) stack.add(s) }
}

private object SpCache {
    var recent by mutableStateOf<List<Track>?>(null)
    var topArtists by mutableStateOf<List<Artist>?>(null)
    var playlists by mutableStateOf<List<Playlist>?>(null)
    var liked by mutableStateOf<List<Track>?>(null)
    var albums by mutableStateOf<List<Album>?>(null)
    var query by mutableStateOf("")
    var result by mutableStateOf<SpotifyLib.SearchResult?>(null)
    val artistAll = HashMap<String, List<Track>>()
    val artistTop = HashMap<String, List<Track>>()
    val artistAlbums = HashMap<String, List<Album>>()
    val playlistTracks = HashMap<String, List<Track>>()
    var homeLoadedAt = 0L
}

private val Green = Color(0xFF1ED760)
private val Bg = Color(0xFA0E0F12)
private val Card = Color(0xFF1A1C21)
private val Dim = Color(0xFFA7A7A7)

@Composable
fun SpotifyPanel(
    connected: Boolean,
    onConnect: () -> Unit,
    onClose: () -> Unit,
    onTouch: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val wake = remember { { Actions.mediaKey(ctx, android.view.KeyEvent.KEYCODE_MEDIA_PLAY) } }
    var player by remember { mutableStateOf<SpotifyLib.Player?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    LaunchedEffect(connected, refreshTick) {
        if (!connected) return@LaunchedEffect
        while (true) { player = SpotifyLib.player(ctx) ?: player; delay(3000) }
    }
    fun afterPlay(ok: Boolean, what: String) {
        if (ok) { onMessage(what); scope.launch { delay(900); refreshTick++ } }
        else onMessage(Spotify.lastError ?: SpotifyLib.lastError ?: "No pude ponerla")
    }
    val actions = remember {
        SpActions(
            playTracks = { list, i -> scope.launch { afterPlay(SpotifyLib.playTracks(ctx, list, i, wake), "Poniendo ${list.getOrNull(i)?.name ?: ""}") } },
            playContext = { uri, track, label -> scope.launch { afterPlay(SpotifyLib.playContext(ctx, uri, track, wake), "Poniendo $label") } },
            open = { s -> SpNav.stack.add(s) },
        )
    }
    val current = SpNav.stack.lastOrNull() ?: SpScreen.Home
    val shape = RoundedCornerShape(26.dp)

    Column(
        modifier
            .padding(top = 14.dp, bottom = 14.dp, end = 14.dp)
            .width(470.dp)
            .fillMaxHeight()
            .clip(shape)
            .background(Bg)
            .border(1.dp, Color(0x22FFFFFF), shape)
            .pointerInput(Unit) {
                awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); onTouch() } }
            }
    ) {
        // ---- Encabezado ----
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (SpNav.stack.size > 1) {
                RoundIcon(Icons.Rounded.ArrowBack, "Atrás") { SpNav.stack.removeAt(SpNav.stack.lastIndex) }
            } else {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.GraphicEq, null, tint = Green, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                when (current) {
                    SpScreen.Home -> "Spotify"
                    SpScreen.Search -> "Buscar"
                    SpScreen.Library -> "Tu biblioteca"
                    SpScreen.Liked -> "Tus me gusta"
                    is SpScreen.ArtistPage -> ""
                    is SpScreen.AlbumPage -> ""
                    is SpScreen.PlaylistPage -> ""
                },
                color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
            )
            RoundIcon(Icons.Rounded.Close, "Cerrar", onClose)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!connected) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Conecta tu Spotify para verlo todo aquí", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    Pill("Conectar Spotify", Icons.Rounded.Link, filled = true, onClick = onConnect)
                }
            } else when (val s = current) {
                SpScreen.Home -> HomeSp(actions)
                SpScreen.Search -> SearchSp(actions, player?.trackUri)
                SpScreen.Library -> LibrarySp(actions)
                SpScreen.Liked -> LikedSp(actions, player?.trackUri)
                is SpScreen.ArtistPage -> ArtistSp(s, actions, player?.trackUri)
                is SpScreen.AlbumPage -> AlbumSp(s, actions, player?.trackUri)
                is SpScreen.PlaylistPage -> PlaylistSp(s, actions, player?.trackUri)
            }
        }

        // ---- Reproductor ----
        MiniPlayer(player, onRefresh = { refreshTick++ }, onMessage = onMessage)

        // ---- Pestañas ----
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            val root = SpNav.stack.firstOrNull { it == SpScreen.Search || it == SpScreen.Library } ?: SpScreen.Home
            TabItem("Inicio", Icons.Rounded.Home, root == SpScreen.Home) { SpNav.stack.clear(); SpNav.stack.add(SpScreen.Home) }
            TabItem("Buscar", Icons.Rounded.Search, root == SpScreen.Search) { SpNav.stack.clear(); SpNav.stack.add(SpScreen.Search) }
            TabItem("Biblioteca", Icons.Rounded.LibraryMusic, root == SpScreen.Library) { SpNav.stack.clear(); SpNav.stack.add(SpScreen.Library) }
        }
    }
}

private class SpActions(
    val playTracks: (List<Track>, Int) -> Unit,
    val playContext: (String, String?, String) -> Unit,
    val open: (SpScreen) -> Unit,
)

// ============================== PANTALLAS ==============================

@Composable
private fun HomeSp(a: SpActions) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        if (System.currentTimeMillis() - SpCache.homeLoadedAt > 5 * 60_000) {
            SpCache.homeLoadedAt = System.currentTimeMillis()
            SpCache.recent = SpotifyLib.recent(ctx)
            SpCache.topArtists = SpotifyLib.topArtists(ctx)
            SpCache.playlists = SpotifyLib.myPlaylists(ctx)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        if (Spotify.needsReconnect(ctx)) item { ReconnectBanner(ctx) }
        item { SectionTitle("Escuchado recientemente") }
        item {
            val list = SpCache.recent
            when {
                list == null -> LoadingRow()
                list.isEmpty() -> EmptyText("Aún no hay nada reciente")
                else -> LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(list) { i, t -> CoverCard(t.image, t.name, t.artist) { a.playTracks(list, i) } }
                }
            }
        }
        item { SectionTitle("Tus artistas") }
        item {
            val list = SpCache.topArtists
            when {
                list == null -> LoadingRow()
                list.isEmpty() -> EmptyText("Escucha un poco más y aquí salen tus artistas")
                else -> LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(list) { ar -> ArtistBubble(ar) { a.open(SpScreen.ArtistPage(ar.id, ar.name, ar.image)) } }
                }
            }
        }
        item { SectionTitle("Tus playlists") }
        val pls = SpCache.playlists
        if (pls == null) item { LoadingRow() }
        else {
            item { LikedRow { a.open(SpScreen.Liked) } }
            items(pls.take(8)) { p -> PlaylistRow(p) { a.open(SpScreen.PlaylistPage(p)) } }
        }
    }
}

@Composable
private fun SearchSp(a: SpActions, nowUri: String?) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(SpCache.query) {
        val q = SpCache.query.trim()
        if (q.length < 2) return@LaunchedEffect
        delay(450)
        loading = true
        SpotifyLib.search(ctx, q)?.let { SpCache.result = it }
        loading = false
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = Color(0xFF121212), modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (SpCache.query.isEmpty()) Text("¿Qué quieres escuchar?", color = Color(0xFF6A6A6A), fontSize = 16.sp)
                BasicTextField(
                    value = SpCache.query, onValueChange = { SpCache.query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color(0xFF121212), fontSize = 16.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(Green),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (loading) CircularProgressIndicator(color = Green, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            else if (SpCache.query.isNotEmpty()) Icon(Icons.Rounded.Close, "Borrar", tint = Color(0xFF121212),
                modifier = Modifier.size(22.dp).clickable { SpCache.query = ""; SpCache.result = null })
        }
        val r = SpCache.result
        if (r == null) {
            EmptyText("Busca canciones, artistas, álbumes o playlists")
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            r.artists.firstOrNull()?.let { top ->
                item {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card)
                            .clickable { a.open(SpScreen.ArtistPage(top.id, top.name, top.image)) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Thumb(top.image, 64.dp, CircleShape)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(top.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Artista · ver todas sus canciones", color = Dim, fontSize = 13.sp)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = Dim)
                    }
                }
            }
            if (r.tracks.isNotEmpty()) {
                item { SectionTitle("Canciones") }
                itemsIndexed(r.tracks.take(12)) { i, t -> SpRow(null, t, t.uri == nowUri) { a.playTracks(r.tracks, i) } }
            }
            if (r.artists.size > 1) {
                item { SectionTitle("Artistas") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(r.artists) { ar -> ArtistBubble(ar) { a.open(SpScreen.ArtistPage(ar.id, ar.name, ar.image)) } }
                    }
                }
            }
            if (r.albums.isNotEmpty()) {
                item { SectionTitle("Álbumes") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(r.albums) { al -> CoverCard(al.image, al.name, "${al.artist} · ${al.year}") { a.open(SpScreen.AlbumPage(al.id, al.name, al.image)) } }
                    }
                }
            }
            if (r.playlists.isNotEmpty()) {
                item { SectionTitle("Playlists") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(r.playlists) { p -> CoverCard(p.image, p.name, p.owner) { a.open(SpScreen.PlaylistPage(p)) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySp(a: SpActions) {
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    LaunchedEffect(tab) {
        when (tab) {
            0 -> if (SpCache.playlists == null) SpCache.playlists = SpotifyLib.myPlaylists(ctx)
            1 -> if (SpCache.albums == null) SpCache.albums = SpotifyLib.savedAlbums(ctx)
            2 -> if (SpCache.topArtists == null) SpCache.topArtists = SpotifyLib.topArtists(ctx)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Playlists", tab == 0) { tab = 0 }
            Chip("Álbumes", tab == 1) { tab = 1 }
            Chip("Artistas", tab == 2) { tab = 2 }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (Spotify.needsReconnect(ctx)) item { ReconnectBanner(ctx) }
            when (tab) {
                0 -> {
                    item { LikedRow { a.open(SpScreen.Liked) } }
                    val l = SpCache.playlists
                    if (l == null) item { LoadingRow() } else items(l) { p -> PlaylistRow(p) { a.open(SpScreen.PlaylistPage(p)) } }
                }
                1 -> {
                    val l = SpCache.albums
                    if (l == null) item { LoadingRow() }
                    else if (l.isEmpty()) item { EmptyText("No tienes álbumes guardados") }
                    else items(l) { al -> ListRow(al.image, al.name, "${al.artist} · ${al.year}", RoundedCornerShape(8.dp)) { a.open(SpScreen.AlbumPage(al.id, al.name, al.image)) } }
                }
                else -> {
                    val l = SpCache.topArtists
                    if (l == null) item { LoadingRow() }
                    else items(l) { ar -> ListRow(ar.image, ar.name, "Artista", CircleShape) { a.open(SpScreen.ArtistPage(ar.id, ar.name, ar.image)) } }
                }
            }
        }
    }
}

@Composable
private fun LikedSp(a: SpActions, nowUri: String?) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(SpCache.liked) }
    LaunchedEffect(Unit) { if (SpCache.liked == null) SpCache.liked = SpotifyLib.liked(ctx) { list = it }; list = SpCache.liked }
    TrackListPage(
        cover = null, coverBrush = Brush.linearGradient(listOf(Color(0xFF4A2BD1), Color(0xFF8FB8E8))), coverIcon = Icons.Rounded.Favorite,
        title = "Tus me gusta", subtitle = list?.let { "${it.size} canciones" } ?: "Cargando…",
        tracks = list, nowUri = nowUri, numbered = false,
        onPlay = { i -> list?.let { a.playTracks(it, i) } },
        onShuffle = { list?.let { a.playTracks(it.shuffled(), 0) } },
    )
}

@Composable
private fun ArtistSp(s: SpScreen.ArtistPage, a: SpActions, nowUri: String?) {
    val ctx = LocalContext.current
    var image by remember(s.id) { mutableStateOf(s.image) }
    var top by remember(s.id) { mutableStateOf(SpCache.artistTop[s.id]) }
    var albums by remember(s.id) { mutableStateOf(SpCache.artistAlbums[s.id]) }
    var all by remember(s.id) { mutableStateOf(SpCache.artistAll[s.id]) }
    var loadingAll by remember(s.id) { mutableStateOf(SpCache.artistAll[s.id] == null) }
    var errorMsg by remember(s.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(s.id) {
        SpotifyLib.artistInfo(ctx, s.id)?.image?.let { image = it }
        // Solo se guarda en memoria lo que sí cargó (si falló, la próxima vez lo vuelve a intentar)
        if (top.isNullOrEmpty()) { val t = SpotifyLib.artistTop(ctx, s.id, s.name); top = t; if (t.isNotEmpty()) SpCache.artistTop[s.id] = t }
        if (albums.isNullOrEmpty()) { val a = SpotifyLib.artistAlbums(ctx, s.id); albums = a; if (a.isNotEmpty()) SpCache.artistAlbums[s.id] = a }
        if (all.isNullOrEmpty()) {
            val res = SpotifyLib.artistAllTracks(ctx, s.id) { partial -> all = partial }
            // Si la discografía no cargó, al menos quedan las populares
            all = res.ifEmpty { top.orEmpty() }
            if (res.isNotEmpty()) SpCache.artistAll[s.id] = res
        }
        loadingAll = false
        if (all.isNullOrEmpty()) errorMsg = SpotifyLib.lastError ?: "Spotify no devolvió canciones de este artista"
    }
    // "Reproducir": primero las populares y luego el resto de su música
    fun everything(): List<Track> {
        val t = top.orEmpty(); val ids = t.map { it.uri }.toSet()
        return t + all.orEmpty().filter { it.uri !in ids }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(190.dp)) {
                if (image != null) AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                else Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color(0xFF3A2D6E), Color(0xFF1B3B66)))))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0x66000000), Bg))))
                Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = 10.dp)) {
                    Text(s.name, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 34.sp)
                    val n = all?.size
                    Text(
                        if (n == null) "Cargando su música…" else if (loadingAll) "$n canciones · cargando más…" else "$n canciones",
                        color = Color(0xFFD0D0D0), fontSize = 13.sp
                    )
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayCircleButton { everything().takeIf { it.isNotEmpty() }?.let { a.playTracks(it, 0) } }
                Pill("Aleatorio", Icons.Rounded.Shuffle, filled = false) { everything().takeIf { it.isNotEmpty() }?.let { a.playTracks(it.shuffled(), 0) } }
            }
        }
        val t = top
        if (!t.isNullOrEmpty()) {
            item { SectionTitle("Populares") }
            itemsIndexed(t) { i, tr -> SpRow(i + 1, tr, tr.uri == nowUri) { a.playTracks(everything(), i) } }
        }
        val al = albums
        if (!al.isNullOrEmpty()) {
            item { SectionTitle("Discografía") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(al) { x -> CoverCard(x.image, x.name, listOf(x.year, tipo(x.type)).filter { it.isNotBlank() }.joinToString(" · ")) { a.open(SpScreen.AlbumPage(x.id, x.name, x.image)) } }
                }
            }
        }
        val list = all
        item {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Todas las canciones" + (list?.let { " · ${it.size}" } ?: ""), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (loadingAll) CircularProgressIndicator(color = Green, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            }
        }
        if (list == null) item { LoadingRow() }
        else if (list.isEmpty() && !loadingAll) item { EmptyText(errorMsg ?: "No encontré canciones") }
        else itemsIndexed(list, key = { _, tr -> tr.uri }) { i, tr -> SpRow(null, tr, tr.uri == nowUri, showAlbum = true) { a.playTracks(list, i) } }
    }
}

@Composable
private fun AlbumSp(s: SpScreen.AlbumPage, a: SpActions, nowUri: String?) {
    val ctx = LocalContext.current
    var album by remember(s.id) { mutableStateOf<Album?>(null) }
    var tracks by remember(s.id) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(s.id) { val (al, t) = SpotifyLib.albumTracks(ctx, s.id); album = al; tracks = t }
    val uri = album?.uri ?: "spotify:album:${s.id}"
    TrackListPage(
        cover = album?.image ?: s.image, title = s.name,
        subtitle = album?.let { listOf(it.artist, it.year, tracks?.let { t -> "${t.size} canciones" }.orEmpty()).filter { x -> x.isNotBlank() }.joinToString(" · ") } ?: "Cargando…",
        tracks = tracks, nowUri = nowUri, numbered = true,
        onPlay = { i -> tracks?.getOrNull(i)?.let { a.playContext(uri, it.uri, s.name) } },
        onShuffle = { tracks?.let { a.playTracks(it.shuffled(), 0) } },
    )
}

@Composable
private fun PlaylistSp(s: SpScreen.PlaylistPage, a: SpActions, nowUri: String?) {
    val ctx = LocalContext.current
    val pl = s.pl
    var tracks by remember(pl.id) { mutableStateOf(SpCache.playlistTracks[pl.id]) }
    LaunchedEffect(pl.id) {
        if (tracks == null) { val t = SpotifyLib.playlistTracks(ctx, pl.id) { tracks = it }; tracks = t; SpCache.playlistTracks[pl.id] = t }
    }
    TrackListPage(
        cover = pl.image, title = pl.name,
        subtitle = listOf(pl.owner, "${tracks?.size ?: pl.total} canciones").filter { it.isNotBlank() }.joinToString(" · "),
        tracks = tracks, nowUri = nowUri, numbered = false,
        onPlay = { i ->
            val t = tracks ?: return@TrackListPage
            // Playlists de Spotify a veces no dejan ponerse como lista: entonces mandamos las canciones
            if (pl.uri.isNotBlank()) a.playContext(pl.uri, t.getOrNull(i)?.uri, pl.name) else a.playTracks(t, i)
        },
        onShuffle = { tracks?.let { a.playTracks(it.shuffled(), 0) } },
    )
}

@Composable
private fun TrackListPage(
    cover: String?, title: String, subtitle: String, tracks: List<Track>?, nowUri: String?, numbered: Boolean,
    onPlay: (Int) -> Unit, onShuffle: () -> Unit,
    coverBrush: Brush? = null, coverIcon: ImageVector? = null,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(120.dp).clip(RoundedCornerShape(12.dp)).background(coverBrush ?: SolidColor(Card)), contentAlignment = Alignment.Center) {
                    if (cover != null) AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(coverIcon ?: Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(48.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 26.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, color = Dim, fontSize = 13.sp, maxLines = 2)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayCircleButton { if (!tracks.isNullOrEmpty()) onPlay(0) }
                        Pill("Aleatorio", Icons.Rounded.Shuffle, filled = false) { if (!tracks.isNullOrEmpty()) onShuffle() }
                    }
                }
            }
        }
        if (tracks == null) item { LoadingRow() }
        else if (tracks.isEmpty()) item { EmptyText("Spotify no deja ver las canciones de esta lista") }
        else itemsIndexed(tracks) { i, t -> SpRow(if (numbered) i + 1 else null, t, t.uri == nowUri) { onPlay(i) } }
    }
}

// ============================== REPRODUCTOR ==============================

@Composable
private fun MiniPlayer(p: SpotifyLib.Player?, onRefresh: () -> Unit, onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var liked by remember { mutableStateOf(false) }
    var playingLocal by remember(p?.playing) { mutableStateOf(p?.playing ?: false) }
    LaunchedEffect(p?.trackId) { p?.trackId?.let { liked = SpotifyLib.isLiked(ctx, it) } }
    if (p == null || p.title.isBlank()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF1F2A24), Color(0xFF16181D))))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(p.image, 46.dp, RoundedCornerShape(8.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.artist, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Me gusta",
                tint = if (liked) Green else Color.White,
                modifier = Modifier.size(38.dp).clip(CircleShape).clickable {
                    val id = p.trackId ?: return@clickable
                    val want = !liked; liked = want
                    scope.launch {
                        if (SpotifyLib.setLiked(ctx, id, want)) onMessage(if (want) "Guardada en tus me gusta" else "Quitada de tus me gusta")
                        else { liked = !want; onMessage(SpotifyLib.lastError ?: "Reconecta Spotify en Ajustes para usar el corazón") }
                    }
                }.padding(7.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        val frac = if (p.durationMs > 0) (p.progressMs.toFloat() / p.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color.White))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            CtrlIcon(Icons.Rounded.Shuffle, "Aleatorio", active = p.shuffle) {
                scope.launch { SpotifyLib.setShuffle(ctx, !p.shuffle); onMessage(if (!p.shuffle) "Aleatorio activado" else "Aleatorio apagado"); delay(400); onRefresh() }
            }
            CtrlIcon(Icons.Rounded.SkipPrevious, "Anterior") { Actions.mediaKey(ctx, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS); scope.launch { delay(700); onRefresh() } }
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color.White).clickable {
                    playingLocal = !playingLocal
                    Actions.mediaKey(ctx, if (playingLocal) android.view.KeyEvent.KEYCODE_MEDIA_PLAY else android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
                    scope.launch { delay(700); onRefresh() }
                },
                contentAlignment = Alignment.Center
            ) { Icon(if (playingLocal) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color(0xFF121212), modifier = Modifier.size(30.dp)) }
            CtrlIcon(Icons.Rounded.SkipNext, "Siguiente") { Actions.mediaKey(ctx, android.view.KeyEvent.KEYCODE_MEDIA_NEXT); scope.launch { delay(700); onRefresh() } }
            CtrlIcon(if (p.repeat == "track") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repetir", active = p.repeat != "off") {
                val next = when (p.repeat) { "off" -> "context"; "context" -> "track"; else -> "off" }
                scope.launch {
                    SpotifyLib.setRepeat(ctx, next)
                    onMessage(when (next) { "context" -> "Repetir la lista"; "track" -> "Repetir esta canción"; else -> "Sin repetir" })
                    delay(400); onRefresh()
                }
            }
        }
    }
}

// ============================== PIEZAS ==============================

private fun tipo(t: String) = when (t) { "album" -> "Álbum"; "single" -> "Sencillo"; "compilation" -> "Recopilación"; else -> "" }

private fun dur(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

@Composable
private fun SpRow(n: Int?, t: Track, playing: Boolean, showAlbum: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp).clip(RoundedCornerShape(12.dp))
            .background(if (playing) Color(0x221ED760) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (n != null) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                if (playing) Icon(Icons.Rounded.GraphicEq, "Sonando", tint = Green, modifier = Modifier.size(18.dp))
                else Text("$n", color = Color(0xFF8A8A8A), fontSize = 14.sp)
            }
            Spacer(Modifier.width(6.dp))
        }
        Thumb(t.image, 46.dp, RoundedCornerShape(6.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, color = if (playing) Green else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.explicit) {
                    Text("E", color = Color(0xFF121212), fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(2.dp)).background(Color(0xFFB3B3B3)).padding(horizontal = 4.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Text(if (showAlbum && t.album.isNotBlank()) t.album else t.artist, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (t.durationMs > 0) Text(dur(t.durationMs), color = Color(0xFF8A8A8A), fontSize = 12.sp)
    }
}

@Composable
private fun Thumb(url: String?, size: androidx.compose.ui.unit.Dp, shape: androidx.compose.ui.graphics.Shape) {
    Box(Modifier.size(size).clip(shape).background(Card), contentAlignment = Alignment.Center) {
        if (url != null) AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Rounded.MusicNote, null, tint = Color(0xFF8A8A8A), modifier = Modifier.size(size / 2))
    }
}

@Composable
private fun CoverCard(image: String?, title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.width(132.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp)) {
        Thumb(image, 124.dp, RoundedCornerShape(10.dp))
        Spacer(Modifier.height(6.dp))
        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArtistBubble(a: Artist, onClick: () -> Unit) {
    Column(Modifier.width(100.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Thumb(a.image, 92.dp, CircleShape)
        Spacer(Modifier.height(6.dp))
        Text(a.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaylistRow(p: Playlist, onClick: () -> Unit) =
    ListRow(p.image, p.name, listOf("Playlist", p.owner, if (p.total > 0) "${p.total} canciones" else "").filter { it.isNotBlank() }.joinToString(" · "), RoundedCornerShape(8.dp), onClick)

@Composable
private fun LikedRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(Color(0xFF4A2BD1), Color(0xFF8FB8E8)))), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Tus me gusta", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Las canciones que guardaste", color = Dim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ListRow(image: String?, title: String, subtitle: String, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Thumb(image, 54.dp, shape)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SectionTitle(t: String) =
    Text(t, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp))

@Composable
private fun LoadingRow() = Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(color = Green, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
}

@Composable
private fun EmptyText(t: String) = Text(t, color = Dim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))

@Composable
private fun ReconnectBanner(ctx: Context) {
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x221ED760)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Vuelve a conectar Spotify una vez para ver tus me gusta, lo reciente y tus artistas", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Pill("Conectar", Icons.Rounded.Link, filled = true) { Spotify.login(ctx) }
    }
}

@Composable
private fun PlayCircleButton(onClick: () -> Unit) {
    Box(Modifier.size(50.dp).clip(CircleShape).background(Green).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.PlayArrow, "Reproducir", tint = Color(0xFF121212), modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun Pill(label: String, icon: ImageVector, filled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (filled) Green else Color.Transparent)
            .border(1.dp, if (filled) Green else Color(0x55FFFFFF), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (filled) Color(0xFF121212) else Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (filled) Color(0xFF121212) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (selected) Color(0xFF121212) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) Green else Color(0xFF2A2A2A))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

@Composable
private fun RoundIcon(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Icon(icon, desc, tint = Color.White, modifier = Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onClick).padding(9.dp))
}

@Composable
private fun CtrlIcon(icon: ImageVector, desc: String, active: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = if (active) Green else Color.White, modifier = Modifier.size(26.dp))
        if (active) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(4.dp).clip(CircleShape).background(Green))
    }
}

@Composable
private fun TabItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = if (selected) Color.White else Color(0xFF8A8A8A), modifier = Modifier.size(24.dp))
        Text(label, color = if (selected) Color.White else Color(0xFF8A8A8A), fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}
