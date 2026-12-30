package com.yeison.joylauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yeison.joylauncher.data.JoyScene
import com.yeison.joylauncher.data.SkinTones
import kotlin.math.roundToInt
import kotlin.math.sin

/** Los colores de toda la pantalla a esta hora: salen de la misma luz del paisaje de la barra de Joy. */
class Skin(val light: JoyScene.Palette) {
    private val t = SkinTones.of(light)
    val panel = Color(t.panel); val hill = Color(t.hill); val low = Color(t.low); val line = Color(t.line)
    val cream = Color(SkinTones.CREAM); val dim = Color(t.dim); val accent = Color(light.accent)
    val red = Color(0xFFFF8A6B)
    companion object { val Sign = Color(0xFF0F6B52); val Orange = Color(0xFFE8643F); val Amber = Color(0xFFF9BE55); val Teal = Color(0xFF2C8C82) }
}

@Composable
fun rememberSkin(): Skin { val l = rememberSceneLight(); return remember(l) { Skin(l) } }

private fun ridge(w: Float, h: Float, y: Float, off: Float, k: Float) = Path().apply {
    moveTo(0f, h); var x = 0f
    while (x <= w + 6 * k) { lineTo(x, y + 3.4f * k * sin((x / k + off) / 27) + 1.9f * k * sin((x / k + off) / 11 + 1)); x += 4 * k }
    lineTo(w + 6 * k, h); close()
}

/** Una tarjeta del paisaje: cielo liso, dos lomas abajo y un borde fino. Quieta: se dibuja una vez. */
fun Modifier.scenePanel(s: Skin, radius: Dp, hills: Float = .74f, seed: Float = 0f): Modifier = clip(RoundedCornerShape(radius)).drawWithCache {
    val k = density; val a = ridge(size.width, size.height, size.height * hills, seed, k); val b = ridge(size.width, size.height, size.height * (hills + .15f), seed + 40, k * .9f)
    val st = 1.dp.toPx(); val r = CornerRadius((radius.toPx() - st / 2).coerceAtMost(size.minDimension / 2))
    onDrawBehind {
        drawRect(s.panel); drawPath(a, s.hill); drawPath(b, s.low)
        drawRoundRect(s.line, Offset(st / 2, st / 2), Size(size.width - st, size.height - st), r, style = Stroke(st))
    }
}

/** El fondo de la barra lateral: el Nevado, las lomas y las palmas, hasta donde empieza el mapa. [cut]: lo que ocupa la cámara del celular. */
fun Modifier.railScene(p: JoyScene.Palette, cut: Float) = drawWithCache {
    val w = cut + 104.dp.toPx(); val k = size.height / 1080f; val W = w / k
    val img = bake(w.roundToInt(), size.height.roundToInt(), k, k) {
        fun c(i: Int) = Color(i)
        drawRect(c(p.sky), Offset.Zero, Size(W, 1080f))
        for ((i, s) in listOf(40 to 60, 92 to 150, 60 to 300, 30 to 420, 100 to 500, 312 to 300, 318 to 500, 70 to 640, 315 to 690).withIndex())
            drawCircle(Color(0xFFFFF3D6), 1.6f + .4f * (i % 2), Offset(s.first / 400f * W, s.second.toFloat()), alpha = p.star * .75f)
        // El pico queda en la mitad de lo que se ve
        translate(W * .5f - 142f) {
            drawPath(PathParser().parsePathString("M-300 1080V930L-40 900 70 800 110 768 142 748 176 770 226 812 380 930 560 960V1080z").toPath(), c(p.far))
            drawPath(PathParser().parsePathString("M104 773L142 748 182 774 168 780 154 771 142 784 126 772 113 782z").toPath(), c(p.snow))
        }
        drawPath(ridge(W, 1080f, 905f, 14f, 2.6f), c(p.mid))
        for ((x, y, h) in listOf(Triple(.12f, 985f, 118f), Triple(.24f, 990f, 72f), Triple(.88f, 975f, 96f))) drawPath(palm(x * W, y, h, .7f + h / 150f), c(p.near))
        drawPath(ridge(W, 1080f, 972f, 4f, 2.6f), c(p.near))
    }
    onDrawBehind { drawImage(img) }
}

/** Un botón de la barra con su dibujo: el mapa o los audífonos. */
@Composable
fun ArtTile(art: Int, label: String, modifier: Modifier) =
    Image(loadArt?.let { f -> remember(art) { f(art) } } ?: ImageBitmap.imageResource(art), label, modifier, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)

/** El botón redondo de pausa: el mismo sol (o luna) del micrófono. */
@Composable
fun SunButton(size: Dp, light: JoyScene.Palette, icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.press(onClick).size(size).drawBehind {
        val r = this.size.minDimension / 2; drawCircle(Color(light.ring), r); val d = r * .92f; drawCircle(Color(light.disc), d)
        clipPath(Path().apply { addOval(Rect(center, d)) }) {
            for ((y, h) in listOf(.3f to .07f, .46f to .11f, .66f to .4f)) drawRect(Color(light.stripe), Offset(center.x - r, center.y + r * y), Size(2 * r, r * h))
        }
    }, contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color(light.mic), modifier = Modifier.size(size * .6f)) }
}

/** La carátula como un disco: borde negro y su huequito. */
fun Modifier.record(s: Skin): Modifier = drawWithCache { onDrawWithContent {
    drawCircle(Color(0xFF15090E)); drawContent()
    val r = size.minDimension / 2
    drawCircle(Color(0xFF15090E), r * .94f, style = Stroke(r * .12f)); drawCircle(s.cream, r * .19f); drawCircle(s.panel, r * .12f)
} }

/** El reloj de velocidad: rayitas y una aguja, de 0 a 120. */
fun Modifier.dial(s: Skin, speed: Int, over: Boolean): Modifier = drawBehind {
    val r = size.minDimension / 2; val at = SkinTones.needle(speed)
    for (a in -135..135 step 15) rotate(a.toFloat()) {
        val big = a % 45 == 0
        val c = if (a <= at && speed > 0) (if (over) s.red else s.accent) else if (big) s.cream else s.line
        drawLine(c, Offset(center.x, center.y - r * .93f), Offset(center.x, center.y - r * if (big) .75f else .81f), (if (big) 2f else 1.4f).dp.toPx(), StrokeCap.Round)
    }
    rotate(at) { drawLine(if (over) s.red else Skin.Orange, Offset(center.x, center.y - r * .95f), Offset(center.x, center.y - r * .66f), 3.4.dp.toPx(), StrokeCap.Round) }
}

/** El clima dibujado: sol o luna, nubes, gotas, rayo o neblina. */
fun Modifier.weatherArt(s: Skin, code: Int, day: Boolean): Modifier = drawBehind {
    val sky = SkinTones.sky(code); val k = size.minDimension / 100f
    withTransform({ scale(k, k, Offset.Zero) }) {
        val p = s.light; val c = Offset(50f, if (sky.cloud) 42f else 50f)
        drawCircle(s.hill, 62f, c); drawCircle(s.line, 46f, c, alpha = .55f)
        if (day) {
            for (a in 0 until 360 step 30) rotate(a.toFloat(), c) { drawLine(Color(0xFFFFF1B8), Offset(c.x, c.y - 42), Offset(c.x, c.y - 35), 4f, StrokeCap.Round) }
            drawCircle(Color(0xFFFFD23F), 28f, c)
        } else {
            drawCircle(Color(0xFFF2EBD6), 30f, c); val m = Color(0xFFD9CDAE)
            drawCircle(m, 5.5f, Offset(c.x - 10, c.y - 9)); drawCircle(m, 4f, Offset(c.x + 11, c.y + 3)); drawCircle(m, 3.4f, Offset(c.x, c.y + 14))
        }
        if (sky.cloud) translate(0f, if (sky.wet || sky.storm) -4f else 4f) {
            val dark = sky.wet || sky.storm || sky.fog
            drawPath(PathParser().parsePathString("M16 82h66q14 0 14-13T81 56Q77 38 58 39q-14 1-19 12-16-3-21 9-16 0-16 11t14 11z").toPath(), Color(if (dark) 0xFFB9CCD4 else if (day) 0xFFFFFFFF else 0xFFC9D8DE))
            drawPath(PathParser().parsePathString("M16 82h66q14 0 14-13 0-3-1-6-5 10-19 10H14q-6 0-11-3-1 2-1 3 1 9 14 9z").toPath(), Color(if (dark) 0xFF8FA6B1 else 0xFFA9BFC9))
        }
        if (sky.wet) for ((x, y) in listOf(28 to 86, 50 to 90, 72 to 86)) drawLine(Color(0xFF7CC4F2), Offset(x + 2f, y.toFloat()), Offset(x - 2f, y + 11f), 5f, StrokeCap.Round)
        if (sky.storm) drawPath(PathParser().parsePathString("M54 64L38 86h11l-5 16 20-24H53z").toPath(), Skin.Amber)
        if (sky.fog) for (y in listOf(88f, 97f)) drawLine(Color(0xFFC9D8DE), Offset(if (y < 90) 16f else 28f, y), Offset(if (y < 90) 76f else 88f, y), 5f, StrokeCap.Round)
    }
}

/** El aviso verde de carretera, con su borde claro por dentro. */
fun Modifier.roadSign(s: Skin, radius: Dp): Modifier = clip(RoundedCornerShape(radius)).drawBehind {
    drawRect(Skin.Sign); val i = 3.dp.toPx(); val w = 1.5.dp.toPx()
    drawRoundRect(s.cream, Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), CornerRadius(radius.toPx() - i), style = Stroke(w))
}

/** El borde a rayitas de "agregar". */
fun Modifier.dashed(color: Color, radius: Dp): Modifier = drawBehind {
    val w = 1.5.dp.toPx()
    drawRoundRect(color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(radius.toPx()), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
}
