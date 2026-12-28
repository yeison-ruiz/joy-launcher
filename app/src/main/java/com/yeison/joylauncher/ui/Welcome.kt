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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.yeison.joylauncher.R
import com.yeison.joylauncher.data.Departure
import com.yeison.joylauncher.data.Greeting
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val Stage = Color(0xFF030407)
const val WELCOME_MS = 4400L

fun welcomeVideo(m: Greeting.Moment): Int = when (m) {
    Greeting.Moment.AFTERNOON -> R.raw.saludo_tarde
    Greeting.Moment.NIGHT -> R.raw.saludo_noche
    else -> R.raw.saludo_dia
}

/** Saludo al prender el carro: el sedán iluminándose y tu nombre. Un toque lo salta. */
@Composable
fun WelcomeOverlay(moment: Greeting.Moment, name: String, line: String, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val text = remember { Animatable(0f) }
    val out = remember { Animatable(1f) }
    // Al prender, la pantalla se traba unos segundos cargando el mapa. El saludo empieza a contar cuando ya se ve:
    // antes se acababa durante la trabada y no se alcanzaba a ver
    val rolling = remember { androidx.compose.runtime.mutableStateOf(false) }
    val ready = remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withTimeoutOrNull(5000) { androidx.compose.runtime.snapshotFlow { rolling.value }.first { it } }
        val t0 = System.nanoTime(); var prev = androidx.compose.runtime.withFrameNanos { it }; var smooth = 0
        while (smooth < 4 && System.nanoTime() - t0 < 5_000_000_000L) {
            val f = androidx.compose.runtime.withFrameNanos { it }; if (f - prev < 150_000_000L) smooth++ else smooth = 0; prev = f
        }
        ready.value = true
    }
    LaunchedEffect(ready.value) {
        if (!ready.value) return@LaunchedEffect
        delay(300)
        text.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(ready.value) {
        if (!ready.value) return@LaunchedEffect
        delay(WELCOME_MS - 500)
        out.animateTo(0f, tween(500))
        done()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = out.value }.background(Stage)
            .clickable(remember { MutableInteractionSource() }, null) { done() }
    ) {
        // Video sin sonido (lo dibuja el chip de video, no el procesador). Si falla, queda el saludo escrito.
        AndroidView(factory = { StageVideo(it, welcomeVideo(moment)) { rolling.value = true } }, modifier = Modifier.fillMaxSize())
        Column(Modifier.padding(start = 44.dp, top = 40.dp).graphicsLayer { alpha = text.value; translationY = (1f - text.value) * 24.dp.toPx() }) {
            Text(moment.hello + ",", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Light, lineHeight = 50.sp)
            Text(name, color = Color.White, fontSize = 58.sp, fontWeight = FontWeight.Bold, lineHeight = 64.sp)
            if (line.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(line, color = Color(0xFFB4BFD0), fontSize = 24.sp)
            }
        }
    }
}

/** Reproduce el video llenando la pantalla, sin tocar la música que suena. */
private class StageVideo(context: android.content.Context, private val res: Int, private val onFirst: () -> Unit) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    init { isOpaque = false; surfaceTextureListener = this }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        fill(w, h)
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(context, Uri.parse("android.resource://${context.packageName}/$res"))
                setSurface(Surface(st))
                setVolume(0f, 0f)
                setOnErrorListener { _, _, _ -> true }
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
        }
    }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fill(w, h)
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { runCatching { player?.release() }; player = null; return true }
    private var seen = false
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) { if (!seen) { seen = true; onFirst() } }

    /** El video es 1024×600: en otras proporciones se recorta, no se estira. */
    private fun fill(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val video = 1024f / 600f; val view = w.toFloat() / h
        val m = Matrix()
        if (view > video) m.setScale(1f, view / video, w / 2f, h * 0.6f) else m.setScale(video / view, 1f, w * 0.7f, h / 2f)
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
