package com.yeison.joylauncher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeison.joylauncher.data.JoyScene
import com.yeison.joylauncher.data.SceneLoad
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Las pruebas miran la pantalla a la hora que quieran. */
internal var forcedLight: JoyScene.Palette? = null

/** La luz de esta hora. Se revisa cada minuto y solo cambia cada cinco. */
@Composable
fun rememberSceneLight(): JoyScene.Palette {
    forcedLight?.let { return it }
    fun now() = Calendar.getInstance().let { JoyScene.at(it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE)) }
    var p by remember { mutableStateOf(now()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); p = now() } }
    return p
}

/** Lo que se mueve en el paisaje. Se lee al pintar: mover el carrito no vuelve a armar la pantalla. */
@Stable
class SceneMotion {
    var t by mutableFloatStateOf(0f)
    var road by mutableFloatStateOf(0f)
    var voice by mutableFloatStateOf(0f)
    var speed = 0f
    val load = SceneLoad()
}

/** Se mueve mientras te escucha ([listening]) y mientras arranca ([going]). El resto del tiempo no pide ni un cuadro. */
@Composable
fun rememberSceneMotion(listening: Boolean, going: Boolean): SceneMotion {
    val m = remember { SceneMotion() }
    LaunchedEffect(listening, going) {
        val voice = if (listening) 1f else 0f; val speed = if (going) 330f else if (listening) 90f else 0f
        if (speed == 0f && m.voice == 0f && m.speed == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (!m.load.tired) {
            val n = withFrameNanos { it }; val dt = (n - last) / 1e9f
            if (dt < SceneLoad.STEP) continue          // 30 por segundo sobran: el mapa va primero
            last = n; m.load.frame(dt)
            val d = dt.coerceAtMost(.1f); val ease = (d * 6).coerceAtMost(1f)
            m.voice += (voice - m.voice) * ease; m.speed += (speed - m.speed) * (ease / 2)
            m.t += d; m.road = (m.road + m.speed * d) % (JoyScene.LOOP * 1000)
            if (speed == 0f && m.voice < .02f && m.speed < 6f) break
        }
        m.voice = voice; m.speed = 0f
    }
    return m
}

private val MicPath = "M80,128V64a48,48,0,0,1,96,0v64a48,48,0,0,1-96,0Zm128,0a8,8,0,0,0-16,0,64,64,0,0,1-128,0,8,8,0,0,0-16,0,80.11,80.11,0,0,0,72,79.600V240a8,8,0,0,0,16,0V207.600A80.110,80.110,0,0,0,208,128Z"
val JoyMic: ImageVector by lazy { ImageVector.Builder("JoyMic", 24.dp, 24.dp, 256f, 256f).addPath(PathParser().parsePathString(MicPath).toNodes(), fill = SolidColor(Color.Black)).build() }

private fun svg(d: String) = PathParser().parsePathString(d).toPath()

/** Pinta una sola vez en una imagen, para después moverla sin volver a dibujar. */
internal fun bake(w: Int, h: Int, sx: Float, sy: Float, draw: DrawScope.() -> Unit): ImageBitmap {
    val b = ImageBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1))
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), Size(w.toFloat(), h.toFloat())) { withTransform({ scale(sx, sy, Offset.Zero) }) { draw() } }
    return b
}

internal fun palm(x: Float, y: Float, h: Float, k: Float) = Path().apply {
    val top = x + 2 * k
    moveTo(x - 2 * k, y); quadraticTo(x, y - h / 2, top - k, y - h); lineTo(top + k, y - h); quadraticTo(x + 2.5f * k, y - h / 2, x + 2 * k, y); close()
    for (a in intArrayOf(-168, -140, -112, -84, -56, -28, -4, 18, 162)) {
        val r = a * PI / 180; val dx = (19 * k * cos(r)).toFloat(); val dy = (13 * k * sin(r)).toFloat()
        moveTo(top, y - h); relativeQuadraticTo(dx * .55f, dy - 5 * k, dx, dy + 7 * k); relativeQuadraticTo(-dx * .5f, -6 * k, -dx, -dy - 7 * k); close()
    }
}

/** El sedán blanco de la barra. */
private fun DrawScope.sedan() {
    val dark = Color(0xFF22303A)
    drawOval(Color(0x59000000), Offset(-1f, 32f), Size(112f, 7f))
    drawPath(svg("M2 25q-1-9 5-12l12-2Q28 1 42 0h20q11 0 19 7l6 5 15 3q8 2 8 9v3q0 2-3 2H5q-3 0-3-4z"), Color.White)
    drawPath(svg("M2 22h108v5q0 2-3 2H5q-3 0-3-4z"), Color(0xFFD3D8DE))
    drawPath(svg("M24 11Q31 4 42 4h7v8H24zM53 4h9q8 0 14 5l4 3H53z"), dark)
    drawLine(Color(0xFFB4BAC1), Offset(51f, 12f), Offset(51f, 28f), 1f)
    drawRect(Color(0xFFE2382E), Offset(2f, 14f), Size(7f, 5f)); drawPath(svg("M103 16q6 1 7 5h-9z"), Color(0xFFFFF3C9))
}

/** El paisaje de la barra: alto de 220 unidades, con el sol a la derecha detrás del micrófono. */
fun Modifier.joyLandscape(p: JoyScene.Palette, m: SceneMotion) = drawWithCache {
    val k = size.height / 220f; val w = size.width / k; val dx = w - 1042f; val c = { i: Int -> Color(i) }
    val tile = (JoyScene.LOOP * k).roundToInt().coerceAtLeast(1); val hpx = size.height.roundToInt()
    val sun = Offset(w - 110f, 110f)
    val far = bake(size.width.roundToInt(), hpx, k, k) {
        // Estrellas (solo donde van las letras), nubes, el Nevado y los pájaros
        for ((i, s) in listOf(120 to 44, 205 to 40, 268 to 22, 330 to 48, 402 to 20, 470 to 42, 548 to 20, 612 to 50, 664 to 24).withIndex())
            drawCircle(Color(0xFFFFF3D6), 1.5f + .5f * (i % 3), Offset(s.first / 1042f * w, s.second.toFloat()), alpha = p.star * (.5f + .16f * (i % 4)))
        translate(dx) {
            val cloud = svg("M0 14h92q8 0 8-6t-9-6q-3-10-17-9-7-9-21-6-10 3-12 10-13-3-17 5Q0 3-4 9q0 5 4 5z")
            translate(672f, 50f) { drawPath(cloud, c(p.ring), alpha = .16f) }; translate(505f, 32f) { scale(.7f, .7f, Offset.Zero) { drawPath(cloud, c(p.ring), alpha = .16f) } }
            translate(132f) {
                drawPath(svg("M470 176L560 112 596 88 622 74 650 90 690 116 800 176z"), c(p.far))
                drawPath(svg("M590 92L622 74 656 94 646 99 636 93 626 104 614 94 602 103z"), c(p.snow))
            }
            if (p.star < .97f) for ((x, y, s) in listOf(Triple(705f, 40f, 1f), Triple(742f, 58f, .8f), Triple(680f, 66f, .7f))) translate(x, y) { scale(s, s, Offset.Zero) {
                drawPath(svg("M-15 4Q-6 -8 0 0Q6 -8 15 4"), c(p.road), alpha = .7f, style = Stroke(3.5f, cap = StrokeCap.Round)) } }
        }
    }
    // Los montes con sus surcos de café, y las palmas: se repiten cada LOOP y empatan
    val mid = bake(tile, hpx, tile / JoyScene.LOOP, k) {
        drawPath(Path().apply { moveTo(-20f, 230f); var x = -20f; while (x <= 1220f) { lineTo(x, JoyScene.hill(x)); x += 10f }; lineTo(1220f, 230f); close() }, c(p.mid))
        for (r in 0..3) { var x = 0f; while (x < JoyScene.LOOP) { val y = JoyScene.hill(x) + 11 + r * 8.5f; drawLine(c(p.near), Offset(x, y), Offset(x + 7, y), 4f, alpha = .55f); x += 12f } }
    }
    val near = bake(tile, hpx, tile / JoyScene.LOOP, k) {
        for ((i, h) in listOf(58, 42, 64, 48, 62, 40, 60).withIndex()) { val x = 70f + i * 171f; for (o in listOf(-JoyScene.LOOP, 0f, JoyScene.LOOP)) drawPath(palm(x + o, 197f, h.toFloat(), .72f + h / 260f), c(p.near)) }
        drawPath(Path().apply { moveTo(-20f, 230f); var x = -20f; while (x <= 1220f) { lineTo(x, JoyScene.edge(x)); x += 10f }; lineTo(1220f, 230f); close() }, c(p.near))
    }
    val car = bake((114 * k * 1.12f).roundToInt(), (42 * k * 1.12f).roundToInt(), k * 1.12f, k * 1.12f) { translate(1f, 1f) { sedan() } }
    val beam = svg("M0 6L142 -8V24L0 11z")
    val bands = listOf(p.b1 to 430f, p.b2 to 322f, p.b3 to 238f, p.b4 to 170f, p.b5 to 124f)
    onDrawBehind {
        val t = m.t; val road = m.road; val v = m.voice
        drawRect(c(p.sky))
        withTransform({ scale(k, k, Offset.Zero) }) {
            // El cielo late con tu voz, desde el sol hacia afuera
            for ((i, b) in bands.withIndex()) drawCircle(c(b.first), b.second + v * 15 * abs(sin(t * 5.1f - (5 - i) * .75f)), sun)
        }
        drawImage(far)
        fun strip(img: ImageBitmap, by: Float) { var x = -((road * by * k) % tile).roundToInt(); while (x < size.width) { drawImage(img, dstOffset = IntOffset(x, 0), dstSize = IntSize(img.width, img.height)); x += tile } }
        strip(mid, .12f); strip(near, .3f)
        withTransform({ scale(k, k, Offset.Zero) }) {
            drawRect(c(p.road), Offset(0f, 192f), Size(w, 30f)); drawRect(c(p.accent), Offset(0f, 192f), Size(w, 2.5f), alpha = .35f)
            var x = -(road % 52f); while (x < w) { drawLine(c(p.accent), Offset(x, 209f), Offset(x + 30, 209f), 3.5f); x += 52f }
        }
        val at = Offset((w - 352f + 22f * (m.speed / 330f)) * k, (170f + .7f * sin(road * .09f)) * k)
        translate(at.x, at.y) {
            withTransform({ scale(k * 1.12f, k * 1.12f, Offset.Zero) }) { translate(108f, 17f) { drawPath(beam, Color(0xFFFFE7AE), alpha = .18f + .3f * p.star) } }
            drawImage(car)
            withTransform({ scale(k * 1.12f, k * 1.12f, Offset.Zero) }) { for (cx in listOf(25f, 87f)) {
                val o = Offset(cx, 28f); drawCircle(Color(0xFF0C0D10), 8.5f, o); drawCircle(Color(0xFFC9CED4), 5.2f, o)
                rotate((road * 7f) % 360f, o) { drawLine(Color(0xFF555C64), Offset(cx - 5, 28f), Offset(cx + 5, 28f), 1.5f); drawLine(Color(0xFF555C64), Offset(cx, 23f), Offset(cx, 33f), 1.5f) }
            } }
        }
    }
}

/** El aro de la izquierda: gira mientras te escucha. */
fun Modifier.joyRing(p: JoyScene.Palette, m: SceneMotion) = drawBehind {
    val s = Stroke(4.dp.toPx(), cap = StrokeCap.Round); val i = 3.dp.toPx(); val a = Size(size.width - 2 * i, size.height - 2 * i)
    drawArc(Color(p.b2), 0f, 360f, false, Offset(i, i), a, style = s)
    drawArc(Color(p.accent), -90f + if (m.voice > 0f) (m.t * 130f) % 360f else 0f, 92f, false, Offset(i, i), a, style = s)
    drawCircle(Color(p.accent), 9.dp.toPx() + m.voice * 2.dp.toPx() * sin(m.t * 9))
}

/** Las pruebas cargan el dibujo del archivo. */
internal var loadArt: ((Int) -> ImageBitmap)? = null

/** Casa, Gasolina y Comer: cada uno con su dibujo. [lit]: 1 elegido, 0 normal, -1 eligieron otro. */
@Composable
fun SceneChip(label: String, art: Int, lit: Int, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp); val img = loadArt?.let { f -> remember(art) { f(art) } } ?: ImageBitmap.imageResource(art)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.clip(shape).drawBehind {
        // El dibujo va pegado a la derecha y las letras a la izquierda
        val k = maxOf(size.width / img.width, size.height / img.height); val w = (img.width * k).roundToInt(); val h = (img.height * k).roundToInt()
        // En un botón angosto el dibujo se corre un poco, para que no quede debajo de las letras
        val shift = ((118.dp.toPx() - size.width) * .8f).coerceIn(0f, maxOf(0f, w - size.width)).roundToInt()
        drawImage(img, dstOffset = IntOffset(size.width.roundToInt() - w + shift, (size.height.roundToInt() - h) / 2), dstSize = IntSize(w, h), alpha = if (lit < 0) .5f else 1f, filterQuality = FilterQuality.Medium)
    }.then(if (lit > 0) Modifier.border(2.5.dp, Color(0xFFFFE3A3), shape) else Modifier).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.CenterStart) {
        val small = maxWidth < 118.dp
        Text(label, color = Color(0xFFFFF6E6), fontSize = if (small) 12.5.sp else 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = if (small) 8.dp else 10.dp))
    }
}
