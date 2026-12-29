package com.yeison.joylauncher.ui

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.yeison.joylauncher.R
import com.yeison.joylauncher.data.Departure
import com.yeison.joylauncher.data.Greeting
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.spring
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val Stage = Color(0xFF030407)

/** Las pantallas nuevas se dibujan siempre sobre 600 de alto: se ven igual en cualquier pantalla. */
@Composable
fun Scaled(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier) {
        val d = androidx.compose.ui.platform.LocalDensity.current
        val k = (maxHeight.value / 600f).coerceIn(0.5f, 2.5f)
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * k, 1f)
        ) { content() }
    }
}

/** Se hunde un poco al tocarlo. */
@Composable
fun Modifier.press(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by androidx.compose.animation.core.animateFloatAsState(if (down) 0.95f else 1f, label = "press")
    return this.graphicsLayer { scaleX = s; scaleY = s }.clickable(src, null, onClick = onClick)
}

/**
 * La intro al prender el carro: se prenden los neones, luego las farolas, y Joy te saluda.
 * La pantalla son dos botones enormes: todo el lado azul es navegar y todo el rojo es música.
 * Se quita al escoger, al arrancar o al minuto.
 */
@Composable
fun WelcomeOverlay(
    moment: Greeting.Moment, name: String, top: String, places: String, song: String,
    speedKmh: () -> Int, listening: Boolean, heard: String,
    onMap: () -> Unit, onMusic: () -> Unit, onMic: () -> Unit, onDone: () -> Unit, onSettled: () -> Unit = {},
) {
    val settled by rememberUpdatedState(onSettled)
    val done by rememberUpdatedState(onDone)
    val busy by rememberUpdatedState(listening)
    val kmh by rememberUpdatedState(speedKmh)
    val text = remember { Animatable(0f) }
    val left = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }
    // Al prender, la pantalla se puede trabar mientras abre todo. La intro empieza cuando ya se ve
    val rolling = remember { androidx.compose.runtime.mutableStateOf(false) }
    val ready = remember { androidx.compose.runtime.mutableStateOf(false) }
    var poster by remember { androidx.compose.runtime.mutableIntStateOf(0) }     // 0 no, 1 aparece despacio, 2 ya
    // Con la pantalla todavía apagada el video se acabaría sin que nadie lo vea
    var awake by remember { androidx.compose.runtime.mutableStateOf(false) }
    val app = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        val pm = app.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        var n = 0
        while (!pm.isInteractive && n < 75) { delay(200); n++ }
        awake = true
        kotlinx.coroutines.withTimeoutOrNull(5000) { androidx.compose.runtime.snapshotFlow { rolling.value }.first { it } }
        val t0 = System.nanoTime(); var prev = androidx.compose.runtime.withFrameNanos { it }; var smooth = 0
        while (smooth < 4 && System.nanoTime() - t0 < 5_000_000_000L) {
            val f = androidx.compose.runtime.withFrameNanos { it }; if (f - prev < 150_000_000L) smooth++ else smooth = 0; prev = f
        }
        ready.value = true
        delay(1300)      // cuando prenden las farolas
        text.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        delay(3000)
        settled()        // ya no se mueve nada: hora de cargar el mapa por detrás
    }
    LaunchedEffect(ready.value) {
        if (!ready.value) return@LaunchedEffect
        delay(2000)
        launch { left.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 180f)) }
        delay(140)
        right.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 180f))
    }
    LaunchedEffect(ready.value) {
        if (!ready.value) return@LaunchedEffect
        val rule = com.yeison.joylauncher.data.IntroRule()
        while (rule.second(kmh(), busy) == null) delay(1000)
        done()
    }
    Scaled(Modifier.fillMaxSize().background(Stage).clickable(remember { MutableInteractionSource() }, null) {}) {
        Box(Modifier.fillMaxSize()) {
            // Video sin sonido (lo dibuja el chip de video, no el procesador). Al acabar queda la última imagen
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val mine = remember { com.yeison.joylauncher.data.MyIntro.get(ctx) }
            if (mine?.kind == com.yeison.joylauncher.data.MyIntro.Kind.PHOTO) MyPhoto(mine.file, ready.value) { rolling.value = true }
            else {
                Poster(poster)      // debajo del video: solo se ve si él no está
                if (awake && !androidx.compose.ui.platform.LocalInspectionMode.current) AndroidView(
                    factory = { StageVideo(it, R.raw.intro_neon, mine?.file, onFirst = { rolling.value = true }, onEnd = { own, how ->
                        // Al acabar queda la foto por debajo: si la pantalla parpadea o se apaga, el carro sigue ahí
                        if (!own) poster = if (how == null) 2 else 1
                        rolling.value = true
                        com.yeison.joylauncher.data.PowerWatch.video(it, how ?: "bien")
                    }) },
                    onRelease = { it.close() }, modifier = Modifier.fillMaxSize())
            }
            if (mine != null) Shades()
            Row(Modifier.fillMaxSize()) {
                Half("Navegar", places, Icons.Rounded.Navigation, Neon.Blue, Neon.Sky, Alignment.Start, { left.value }, Modifier.weight(1f), onMap)
                Half("Música", song, Icons.Rounded.MusicNote, Neon.Red, Neon.Rose, Alignment.End, { right.value }, Modifier.weight(1f), onMusic)
            }
            Column(Modifier.align(Alignment.TopCenter).padding(top = 34.dp).graphicsLayer { alpha = text.value; translationY = (1f - text.value) * -18.dp.toPx() }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(top, color = Neon.Mist, fontSize = 19.sp, fontFamily = Neon.letter)
                Spacer(Modifier.height(4.dp))
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    append(moment.hello + ", "); pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold)); append(name)
                }, color = Color.White, fontSize = 41.sp, lineHeight = 48.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1)
                Text(when { listening && heard.isNotBlank() -> "“$heard”"; listening -> "Te escucho…"; else -> "¿Qué hacemos hoy?" },
                    color = if (listening) Color.White else Neon.Mist, fontSize = 23.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 420.dp))
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).graphicsLayer { alpha = left.value.coerceIn(0f, 1f) }) {
                MicButton(90.dp, listening, onMic)
            }
        }
    }
}

/** Tu foto: arranca oscura, se ilumina y se acerca despacio. */
@Composable
private fun MyPhoto(file: java.io.File, go: Boolean, onFirst: () -> Unit) {
    val img = remember(file) { android.graphics.BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { onFirst() }
    LaunchedEffect(go) { if (go) t.animateTo(1f, tween(4600, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
    if (img != null) androidx.compose.foundation.Image(img, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = (t.value * 1.8f).coerceIn(0f, 1f); val k = 1f + 0.08f * t.value; scaleX = k; scaleY = k })
}

/** Sobre tu video o tu foto: luz azul y roja a los lados, y oscuro donde van las letras para que siempre se lean. */
@Composable
private fun Shades() = Box(Modifier.fillMaxSize().drawBehind {
    drawRect(Brush.verticalGradient(0f to Color(0xD9030407), 0.34f to Color.Transparent, 0.52f to Color.Transparent, 1f to Color(0xE6030407)))
    fun side(c: Color, x: Float) = drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.42f), Color.Transparent), androidx.compose.ui.geometry.Offset(x, size.height * 0.8f), size.height * 0.85f))
    side(Neon.Blue, 0f); side(Neon.Red, size.width)
})

/** Media pantalla que es un solo botón. */
@Composable
private fun Half(title: String, sub: String, icon: ImageVector, color: Color, soft: Color, side: Alignment.Horizontal, shown: () -> Float, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val push by androidx.compose.animation.core.animateFloatAsState(if (down) 1f else 0f, label = "lado")
    val end = side == Alignment.End
    Box(
        modifier.fillMaxSize().clickable(src, null) { if (shown() > 0.5f) onClick() }.drawBehind {
            // Al tocarlo se enciende todo su lado
            if (push > 0f) drawRect(Brush.radialGradient(listOf(color.copy(alpha = 0.5f * push), Color.Transparent), androidx.compose.ui.geometry.Offset(if (end) size.width else 0f, size.height), size.height * 1.1f))
        }
    ) {
        Column(Modifier.align(if (end) Alignment.BottomEnd else Alignment.BottomStart).padding(start = 48.dp, end = 48.dp, bottom = 40.dp).graphicsLayer {
            val s = shown(); alpha = s.coerceIn(0f, 1f); translationY = (1f - s) * 60.dp.toPx(); val k = 1f + 0.05f * push; scaleX = k; scaleY = k
        }, horizontalAlignment = side) {
            NeonButton(icon, title, 88.dp, color, null, iconSize = 44.dp)
            Spacer(Modifier.height(12.dp))
            Text(title, color = Color.White, fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1)
            Text(sub, color = soft, fontSize = 19.sp, fontWeight = FontWeight.Light, fontFamily = Neon.letter, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 330.dp))
        }
    }
}

/** Reproduce el video llenando la pantalla, sin tocar la música que suena. */
/** La última imagen del video, fija. */
@Composable
private fun Poster(on: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val img by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.intro_final)?.asImageBitmap() }.getOrNull() }
    }
    val a = remember { Animatable(0f) }
    LaunchedEffect(on) { if (on == 2) a.snapTo(1f) else if (on == 1) a.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    img?.let { androidx.compose.foundation.Image(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -0.3f), modifier = Modifier.fillMaxSize().graphicsLayer { alpha = a.value }) }
}

private class StageVideo(context: android.content.Context, private val res: Int, private val mine: java.io.File?, private val onFirst: () -> Unit, private val onEnd: (Boolean, String?) -> Unit) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    init { isOpaque = false; surfaceTextureListener = this }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        fill(w, h)
        if (over) return          // ya se vio: queda la foto
        seen = false; tries = 0; src = mine
        attempt()
    }

    private var tries = 0
    private var src: java.io.File? = null
    private var failed = false
    private var over = false
    private var startedAt = 0L

    private fun attempt() {
        val st = surfaceTexture ?: return
        tries++; failed = false; startedAt = android.os.SystemClock.elapsedRealtime()
        if (!play(st, src)) failed = true
        removeCallbacks(watch); postDelayed(watch, 150)
    }

    /** Vigila que de verdad salga: al despertar, la pantalla a veces no tiene listo el reproductor. */
    private val watch: Runnable = object : Runnable {
        override fun run() {
            if (over || surfaceTexture == null) return
            when (com.yeison.joylauncher.data.IntroVideo.next(android.os.SystemClock.elapsedRealtime() - startedAt, seen, failed, tries)) {
                com.yeison.joylauncher.data.IntroVideo.Do.WAIT -> postDelayed(this, 150)
                com.yeison.joylauncher.data.IntroVideo.Do.RETRY -> { runCatching { player?.release() }; player = null; postDelayed({ attempt() }, 300) }
                com.yeison.joylauncher.data.IntroVideo.Do.POSTER ->
                    if (src != null) { src = null; tries = 0; seen = false; attempt() }     // el tuyo no abrió: sale el de Joy
                    else finish(if (seen) "el video se cortó" else "el video no abrió, salió la foto")
            }
        }
    }

    private fun finish(how: String?) {
        if (over) return
        over = true; removeCallbacks(watch)
        onEnd(own, how)
        // Se corta y se esconde el video: lo que quede en él no tapa la foto
        if (how != null) { runCatching { player?.release() }; player = null; alpha = 0f }
    }

    fun close() { over = true; removeCallbacks(watch); runCatching { player?.release() }; player = null }

    /** [file] es tu video; null es el de Joy. Si el tuyo falla, sale el de Joy y no una pantalla negra. */
    private fun play(st: SurfaceTexture, file: java.io.File?): Boolean {
        runCatching { player?.release() }; player = null
        own = file != null; ratio = 16f / 9f
        return runCatching {
            player = MediaPlayer().apply {
                if (file != null) setDataSource(file.path) else setDataSource(context, Uri.parse("android.resource://${context.packageName}/$res"))
                setSurface(Surface(st))
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) { ratio = w.toFloat() / h; fill(width, height) } }
                setOnErrorListener { _, _, _ -> failed = true; true }
                setOnCompletionListener { finish(null) }
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
        }.isSuccess
    }
    private var own = false
    private var ratio = 16f / 9f
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fill(w, h)
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { removeCallbacks(watch); runCatching { player?.release() }; player = null; return true }
    private var seen = false
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) { if (!seen) { seen = true; onFirst() } }

    /** Llena la pantalla: en otras proporciones se recorta, no se estira. */
    private fun fill(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val video = ratio; val view = w.toFloat() / h
        val m = Matrix()
        if (view > video) m.setScale(1f, view / video, w / 2f, h * (if (own) 0.5f else 0.35f)) else m.setScale(video / view, 1f, w / 2f, h / 2f)
        setTransform(m)
    }
}

/** "¿Vamos a la casa?" / "¿Para dónde vamos?" con tus lugares a un toque. */
@Composable
fun DepartureCard(
    options: List<Departure.Option>,
    minutes: Map<Int, Int>,
    onPick: (Departure.Option) -> Unit,
    onOther: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.widthIn(max = 640.dp).clip(shape).background(Color(0xF70B0F18)).border(1.dp, Color(0xFF2B3550), shape).padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (options.firstOrNull()?.home == true) "¿Vamos a la casa?" else "¿Para dónde vamos?",
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { onClose() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Cerrar", tint = Color(0xFF8B96A8), modifier = Modifier.size(20.dp))
            }
        }
        BoxWithConstraints { val room = if (maxWidth < 330.dp) 1 else if (maxWidth < 460.dp) 2 else 3
        Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.take(room).forEachIndexed { i, o ->
                val main = i == 0
                Row(
                    Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(18.dp)).background(if (main) Color(0xFF3E7BFA) else Color(0xFF1A2130))
                        .clickable { onPick(o) }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (o.home) Icons.Rounded.Home else Icons.Rounded.Place, null, tint = if (main) Color.White else Color(0xFF8FB4FF), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(o.spot.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        minutes[i]?.let { Text("$it min", color = if (main) Color(0xFFE3ECFF) else Color(0xFFA9B4C6), fontSize = 14.sp, maxLines = 1) }
                    }
                }
            }
            Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF1A2130)).clickable { onOther() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Search, "Otro lugar", tint = Color(0xFFCFD6E3), modifier = Modifier.size(24.dp))
            }
        }
        }
    }
}

/** Tarjeta de una pregunta con un solo botón: "¿Paramos por un tinto?", "¿Seguimos para Pereira?". */
@Composable
fun AskCard(title: String, detail: String, button: String, onYes: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier.widthIn(max = 560.dp).clip(shape).background(Color(0xF70B0F18)).border(1.dp, Color(0xFF2B3550), shape).padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, color = Color(0xFFA9B4C6), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.height(54.dp).clip(RoundedCornerShape(50)).background(Color(0xFF3E7BFA)).clickable { onYes() }.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            Text(button, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Box(Modifier.size(44.dp).clip(CircleShape).clickable { onClose() }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Cerrar", tint = Color(0xFF8B96A8), modifier = Modifier.size(20.dp))
        }
    }
}
