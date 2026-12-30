package com.yeison.joylauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeison.joylauncher.data.SceneLoad
import com.yeison.joylauncher.data.SkinTones
import com.yeison.joylauncher.data.Topo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** El mapa dice si va de día o de noche, y todo el tablero lo sigue. */
object SkinState { var dayMap by mutableStateOf(false) }

/** Los colores del tablero, ya listos para pintar. */
class Skin(val t: SkinTones) {
    val cream = Color(t.text); val dim = Color(t.dim); val line = Color(t.line); val accent = Color(t.accent); val red = Color(t.red)
    val panel = Color(t.mid); val hill = Color(t.top); val well = Color(t.well); val fill = Color(t.fill); val ink = Color(t.ink)
    companion object { val Gold = Color(0xFFF2C14E); val GoldHi = Color(0xFFFFE08A); val GoldLo = Color(0xFFD9921F); val Needle = Color(0xFFFF6A3D) }
}

@Composable
fun rememberSkin(): Skin { val d = SkinState.dayMap; return remember(d) { Skin(if (d) SkinTones.DAY else SkinTones.NIGHT) } }

/** Pinta una sola vez en una imagen, para después ponerla sin volver a dibujar. */
private fun bake(w: Float, h: Float, density: Float, draw: DrawScope.() -> Unit): ImageBitmap {
    val b = ImageBitmap(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(b), Size(w, h), draw)
    return b
}

/** Las curvas de nivel, a la medida. Cada cuatro, una más gruesa, como en los mapas. */
private fun topo(size: Size, density: Float, color: Color, seed: Int, peaks: List<Topo.Peak>, gap: Float = .13f): ImageBitmap = bake(size.width, size.height, density) {
    val l = Topo.lines(size.width / density, size.height / density, seed, peaks, gap); val k = density
    var i = 0
    while (i < l.size) {
        val thick = l[i + 4].toInt() % 4 == 0
        drawLine(color, Offset(l[i] * k, l[i + 1] * k), Offset(l[i + 2] * k, l[i + 3] * k), (if (thick) 1.1f else .65f) * k, StrokeCap.Round); i += 5
    }
}

private val metal = listOf(0f to Color(0xFF7E88B8), .13f to Color(0xFF4B5590), .28f to Color(0xFF9AA3CF), .4f to Color(0xFFE9ECFB), .52f to Color(0xFF8089B8), .64f to Color(0xFF4B5590), .76f to Color(0xFFAEB6DC), .87f to Color(0xFFF3F5FF), 1f to Color(0xFF7E88B8)).toTypedArray()

/**
 * Una tarjeta del tablero: con volumen, brillo arriba y filo oscuro alrededor.
 * [hills]: los cerros de las curvas de nivel de fondo; vacío, sin curvas. Se dibuja una vez y queda quieta.
 */
fun Modifier.scenePanel(s: Skin, radius: Dp, hills: List<Topo.Peak> = emptyList(), seed: Int = 5, show: Float = .5f): Modifier = clip(RoundedCornerShape(radius)).drawWithCache {
    val t = s.t; val e = 1.dp.toPx(); val r = radius.toPx().coerceAtMost(size.minDimension / 2)
    val body = Brush.verticalGradient(0f to Color(t.top), .45f to Color(t.mid), 1f to Color(t.low)); val rim = Brush.verticalGradient(0f to Color(t.shine), .35f to Color(t.line).copy(alpha = .45f), 1f to Color(t.edge))
    val lines = if (hills.isEmpty()) null else topo(size, density, Color(t.topo), seed, hills)
    onDrawBehind {
        drawRect(body); lines?.let { drawImage(it, alpha = show) }
        drawRoundRect(Color(t.edge), Offset(e / 2, e / 2), Size(size.width - e, size.height - e), CornerRadius(r - e / 2), style = Stroke(e))
        drawRoundRect(rim, Offset(e * 1.5f, e * 1.5f), Size(size.width - 3 * e, size.height - 3 * e), CornerRadius(r - e * 1.5f), style = Stroke(e))
    }
}

/** El fondo de la barra lateral con su filo de metal contra el mapa. [cut]: lo que ocupa la cámara del celular. */
fun Modifier.railBack(s: Skin, cut: Float) = drawWithCache {
    val edge = cut + 80.dp.toPx(); val w = edge + 24.dp.toPx(); val r = 22.dp.toPx(); val st = 2.dp.toPx(); val h = size.height
    val body = Brush.horizontalGradient(0f to Color(s.t.railA), .85f to Color(s.t.railB), endX = w)
    val lines = topo(Size(w, h), density, Color(s.t.topo), 3, listOf(Topo.Peak(.15f, .81f, 73f, 1.3f), Topo.Peak(.75f, .24f, 58f, .8f), Topo.Peak(.05f, .28f, 54f, .6f)))
    val rim = Path().apply { moveTo(edge + r, st / 2); quadraticTo(edge - st / 2, st / 2, edge - st / 2, r); lineTo(edge - st / 2, h - r); quadraticTo(edge - st / 2, h - st / 2, edge + r, h - st / 2) }
    val shine = Brush.verticalGradient(0f to Color(0xFF4B5590), .3f to Color(0xFFE9ECFB), .5f to Color(0xFF6C78B8), .72f to Color(0xFFC3CAEC), 1f to Color(0xFF3A4580))
    onDrawBehind { drawRect(body, size = Size(w, h)); drawImage(lines, alpha = .34f); drawPath(rim, shine, style = Stroke(st)) }
}

/** El canal hundido donde van los botones de la barra lateral. */
fun Modifier.console(s: Skin, radius: Dp) = clip(RoundedCornerShape(radius)).drawWithCache {
    val e = 1.dp.toPx(); val r = radius.toPx(); val dark = Color(s.t.edge)
    val shade = Brush.verticalGradient(listOf(dark.copy(alpha = .8f), Color.Transparent), endY = 10.dp.toPx()); val side = Brush.horizontalGradient(listOf(dark.copy(alpha = .55f), Color.Transparent), endX = 9.dp.toPx())
    val rim = Brush.verticalGradient(listOf(Color(s.t.edge), Color(s.t.line), Color(s.t.shine)))
    onDrawBehind { drawRect(s.well); drawRect(shade); drawRect(side); drawRoundRect(rim, Offset(e / 2, e / 2), Size(size.width - e, size.height - e), CornerRadius(r), style = Stroke(e)) }
}

enum class Key { ACTIVE, UP, EMPTY }

/** Una tecla: con relieve, con marco dorado si es la que estás usando, o hundida si está vacía. */
fun Modifier.key(s: Skin, kind: Key, radius: Dp) = clip(RoundedCornerShape(radius)).drawWithCache {
    val e = 1.dp.toPx(); val r = radius.toPx(); val body = Brush.verticalGradient(listOf(Color(s.t.keyA), Color(s.t.keyB)))
    val rim = Brush.verticalGradient(0f to Color(s.t.shine), .5f to Color(s.t.line).copy(alpha = .3f), 1f to Color(s.t.edge)); val gold = Brush.verticalGradient(listOf(Skin.GoldHi, Skin.Gold, Skin.GoldLo))
    fun DrawScope.ring(b: Brush, w: Float) = drawRoundRect(b, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r - w / 2), style = Stroke(w))
    onDrawBehind {
        if (kind == Key.EMPTY) { drawRect(Color(s.t.edge).copy(alpha = .45f)); ring(Brush.verticalGradient(listOf(Color(s.t.edge), Color(s.t.line))), e) }
        else { drawRect(body); if (kind == Key.ACTIVE) ring(gold, 2.4f * e) else ring(rim, 1.2f * e) }
    }
}

/** Las pruebas cargan el dibujo del archivo. */
internal var loadArt: ((Int) -> ImageBitmap)? = null

@Composable
fun Art(art: Int, label: String?, modifier: Modifier) =
    Image(loadArt?.let { f -> remember(art) { f(art) } } ?: ImageBitmap.imageResource(art), label, modifier, contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium)

// ---- La perilla dorada: el micrófono y la pausa ----

/** Lo que se mueve en la perilla. Se lee al pintar: no vuelve a armar la pantalla. */
@Stable
class SceneMotion {
    var t by mutableFloatStateOf(0f)
    var voice by mutableFloatStateOf(0f)
    val load = SceneLoad()
}

/** Se mueve solo mientras te escucha. El resto del tiempo no pide ni un cuadro. */
@Composable
fun rememberSceneMotion(listening: Boolean): SceneMotion {
    val m = remember { SceneMotion() }
    LaunchedEffect(listening) {
        val voice = if (listening) 1f else 0f
        if (!listening && m.voice == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (!m.load.tired) {
            val n = withFrameNanos { it }; val dt = (n - last) / 1e9f
            if (dt < SceneLoad.STEP) continue          // 30 por segundo sobran: el mapa va primero
            last = n; m.load.frame(dt); val d = dt.coerceAtMost(.1f)
            m.voice += (voice - m.voice) * (d * 6).coerceAtMost(1f); m.t += d
            if (!listening && m.voice < .02f) break
        }
        m.voice = voice
    }
    return m
}

private const val MicPath = "M80,128V64a48,48,0,0,1,96,0v64a48,48,0,0,1-96,0Zm128,0a8,8,0,0,0-16,0,64,64,0,0,1-128,0,8,8,0,0,0-16,0,80.11,80.11,0,0,0,72,79.600V240a8,8,0,0,0,16,0V207.600A80.110,80.110,0,0,0,208,128Z"
private fun icon(name: String, vararg d: Pair<String, Float>): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 256f, 256f).apply { for ((p, a) in d) addPath(PathParser().parsePathString(p).toNodes(), fill = SolidColor(Color.Black), fillAlpha = a) }.build()
val JoyMic: ImageVector by lazy { icon("JoyMic", MicPath to 1f) }
val JoyHouse: ImageVector by lazy { icon("JoyHouse", "M216,116.69V216H152V152H104v64H40V116.69l82.34-82.35a8,8,0,0,1,11.32,0Z" to .25f, "M240,208H224V136l2.34,2.34A8,8,0,0,0,237.66,127L139.31,28.68a16,16,0,0,0-22.62,0L18.34,127a8,8,0,0,0,11.32,11.31L32,136v72H16a8,8,0,0,0,0,16H240a8,8,0,0,0,0-16ZM48,120l80-80,80,80v88H160V152a8,8,0,0,0-8-8H104a8,8,0,0,0-8,8v56H48Zm96,88H112V160h32Z" to 1f) }
val JoyPump: ImageVector by lazy { icon("JoyPump", "M168,56V216H56V56A16,16,0,0,1,72,40h80A16,16,0,0,1,168,56Z" to .25f, "M241,69.66,221.66,50.34a8,8,0,0,0-11.32,11.32L229.66,81A8,8,0,0,1,232,86.63V168a8,8,0,0,1-16,0V128a24,24,0,0,0-24-24H176V56a24,24,0,0,0-24-24H72A24,24,0,0,0,48,56V208H32a8,8,0,0,0,0,16H192a8,8,0,0,0,0-16H176V120h16a8,8,0,0,1,8,8v40a24,24,0,0,0,48,0V86.63A23.85,23.85,0,0,0,241,69.66ZM64,208V56a8,8,0,0,1,8-8h80a8,8,0,0,1,8,8V208Zm80-96a8,8,0,0,1-8,8H88a8,8,0,0,1,0-16h48A8,8,0,0,1,144,112Z" to 1f) }
val JoyFork: ImageVector by lazy { icon("JoyFork", "M208,40V168H152S152,64,208,40Z" to .25f, "M72,88V40a8,8,0,0,1,16,0V88a8,8,0,0,1-16,0ZM216,40V224a8,8,0,0,1-16,0V176H152a8,8,0,0,1-8-8,268.75,268.75,0,0,1,7.22-56.88c9.78-40.49,28.32-67.63,53.63-78.47A8,8,0,0,1,216,40ZM200,53.9c-32.17,24.57-38.47,84.42-39.7,106.1H200ZM119.89,38.69a8,8,0,1,0-15.78,2.63L112,88.63a32,32,0,0,1-64,0l7.88-47.31a8,8,0,1,0-15.78-2.63l-8,48A8.17,8.17,0,0,0,32,88a48.07,48.07,0,0,0,40,47.32V224a8,8,0,0,0,16,0V135.32A48.07,48.07,0,0,0,128,88a8.17,8.17,0,0,0-.11-1.31Z" to 1f) }

/**
 * La perilla: dorada, con aro de metal. Con [ticks], las rayitas de alrededor, que se prenden con tu voz.
 * [onClick] null: lo toca el que la contiene.
 */
@Composable
fun Knob(size: Dp, icon: ImageVector, label: String, onClick: (() -> Unit)?, ticks: Boolean = false, motion: SceneMotion? = null) {
    val s = rememberSkin()
    Box((if (onClick != null) Modifier.press(onClick) else Modifier).size(size).drawWithCache {
        val r = this.size.minDimension / 2; val c = Offset(this.size.width / 2, this.size.height / 2); val out = if (ticks) r * .84f else r; val ring = maxOf(out * .075f, 1.6.dp.toPx()); val gap = 1.dp.toPx(); val d = out - ring - gap
        val steel = Brush.sweepGradient(*metal, center = c); val gold = Brush.radialGradient(0f to Skin.GoldHi, .5f to Skin.Gold, 1f to Skin.GoldLo, center = Offset(c.x - d * .22f, c.y - d * .4f), radius = d * 1.5f)
        onDrawBehind {
            if (ticks) { val v = motion?.voice ?: 0f; val t = motion?.t ?: 0f
                for (a in 0 until 360 step 10) rotate(a.toFloat(), c) {
                    val on = v > .3f && abs(sin(t * 5f + a * .11f)) > .45f; val big = a % 30 == 0
                    drawLine(if (on || big) Skin.Gold else s.line, Offset(c.x, c.y - r), Offset(c.x, c.y - r * if (on) .885f else if (big) .91f else .935f), 1.2.dp.toPx(), StrokeCap.Round)
                } }
            drawCircle(steel, out, c); drawCircle(Color(0xFF10142C), out - ring, c); drawCircle(gold, d, c)
        }
    }, contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color(0xFF241703), modifier = Modifier.size(size * if (ticks) .45f else .52f)) }
}

/** El micrófono de Joy, el mismo en toda la app. */
@Composable
fun MicButton(size: Dp, listening: Boolean, onClick: (() -> Unit)?, label: String = "Hablar", motion: SceneMotion? = null) =
    Knob(size, JoyMic, label, onClick, ticks = true, motion = motion ?: rememberSceneMotion(listening))

/** Casa, Gasolina y Comer. [lit]: 1 elegido, 0 normal, -1 eligieron otro. */
@Composable
fun SceneChip(label: String, detail: String, icon: ImageVector, lit: Int, modifier: Modifier, onClick: () -> Unit) {
    val s = rememberSkin(); val shape = RoundedCornerShape(15.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.alpha(if (lit < 0) .55f else 1f).scenePanel(s, 15.dp).then(if (lit > 0) Modifier.border(2.dp, Skin.Gold, shape) else Modifier)
        .clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.CenterStart) {
        val small = maxWidth < 118.dp
        Row(Modifier.padding(start = if (small) 6.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (small) 31.dp else 34.dp).key(s, Key.EMPTY, 11.dp), contentAlignment = Alignment.Center) { Icon(icon, null, tint = s.accent, modifier = Modifier.size(if (small) 21.dp else 23.dp)) }
            Spacer(Modifier.width(if (small) 6.dp else 9.dp))
            Column {
                Text(label, color = s.cream, fontSize = if (small) 12.5.sp else 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter, maxLines = 1, softWrap = false)
                Text(detail, color = s.dim, fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1, softWrap = false)
            }
        }
    }
}

// ---- Relojes ----

/** El velocímetro: aro de metal, números, zona roja y aguja, de 0 a 120. */
@Composable
fun SpeedDial(size: Dp, speed: Int, over: Boolean) {
    val s = rememberSkin(); val tm = rememberTextMeasurer(); val small = TextStyle(color = s.dim, fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter)
    Box(Modifier.size(size).drawWithCache {
        val r = this.size.minDimension / 2; val c = Offset(r, r); val steel = Brush.sweepGradient(*metal, center = c); val e = 1.dp.toPx()
        val face = Brush.radialGradient(0f to Color(s.t.top), 1f to Color(if (s.t == SkinTones.DAY) s.t.low else s.t.well), center = Offset(r, r * .7f), radius = r)
        val nums = listOf(-135f to "0", -45f to "40", 45f to "80", 135f to "120").map { it.first to tm.measure(it.second, small) }
        onDrawBehind {
            drawCircle(Color(s.t.edge), r, c); drawCircle(steel, r - e, c); drawCircle(Color(s.t.edge), r * .9f, c); drawCircle(face, r * .9f - e, c)
            val a = r * .82f; drawArc(Color(0xFFE5533D), -10f, 55f, false, Offset(r - a, r - a), Size(2 * a, 2 * a), style = Stroke(r * .05f))
            for (g in -135..135 step 9) rotate(g.toFloat(), c) { val big = g % 45 == 0; drawLine(if (big) s.cream else s.dim.copy(alpha = .7f), Offset(r, r * .15f), Offset(r, r * if (big) .3f else .23f), (if (big) 1.5f else .9f) * e) }
            for ((g, l) in nums) { val k = g * PI / 180; drawText(l, topLeft = Offset(r + (r * .555f * sin(k)).toFloat() - l.size.width / 2, r - (r * .555f * cos(k)).toFloat() - l.size.height / 2)) }
            rotate(SkinTones.needle(speed), c) { drawPath(Path().apply { moveTo(r - 1.4f * e, r * .6f); lineTo(r, r * .13f); lineTo(r + 1.4f * e, r * .6f); close() }, if (over) s.red else Skin.Needle) }
            drawCircle(Color(s.t.mid), r * .4f, c); drawCircle(s.line, r * .4f, c, style = Stroke(1.2f * e))
        }
    }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$speed", color = if (over) s.red else s.cream, fontSize = if (speed >= 100) 17.sp else 21.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, fontFamily = Neon.letter)
            Text("km/h", color = s.dim, fontSize = 7.sp, lineHeight = 7.5.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter)
        }
    }
}

/** La brújula de la calle. [heading]: para dónde vas; null, todavía no se sabe. */
fun Modifier.compass(s: Skin, heading: Float?): Modifier = drawBehind {
    val r = size.minDimension / 2; val e = 1.dp.toPx(); val c = center
    drawCircle(Color(s.t.well), r); drawCircle(Color(0xFF8F99CC), r - e * .75f, style = Stroke(1.5f * e))
    for (a in 0 until 360 step 30) rotate(a.toFloat()) { drawLine(if (a % 90 == 0) s.cream else s.dim.copy(alpha = .6f), Offset(c.x, c.y - r * .8f), Offset(c.x, c.y - r * if (a % 90 == 0) .6f else .69f), e) }
    rotate(-(heading ?: 0f)) {
        fun tri(up: Float, half: Float, color: Color) = drawPath(Path().apply { moveTo(c.x, c.y + up * r * .64f); lineTo(c.x + half * r * .23f, c.y); lineTo(c.x, c.y); close() }, color)
        tri(-1f, 1f, Skin.Gold); tri(-1f, -1f, Skin.GoldHi); tri(1f, 1f, Color(0xFF8E98CC)); tri(1f, -1f, Color(0xFFC3CAEC))
    }
    drawCircle(Color(0xFF10142C), r * .1f)
}

/** El recorrido del sol (o de la luna) por encima del clima. [minute]: el minuto del día. */
fun Modifier.sunArc(s: Skin, minute: Int): Modifier = drawBehind {
    val (f, day) = SkinTones.arc(minute); val e = 1.dp.toPx(); val rx = size.width / 2 - 5 * e; val base = size.height * .84f; val ry = size.height * .68f
    fun at(t: Float): Offset { val a = PI * (1 - t); return Offset(size.width / 2 + (rx * cos(a)).toFloat(), base - (ry * sin(a)).toFloat()) }
    fun piece(a: Float, b: Float) = Path().apply { for (i in 0..36) at(a + (b - a) * i / 36f).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
    val c = if (day) Skin.Gold else Color(0xFFAEB6DC)
    drawPath(piece(0f, 1f), s.line, style = Stroke(1.4f * e, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.2f * e, 3.4f * e))))
    if (f > .01f) drawPath(piece(0f, f), c, style = Stroke(1.8f * e, cap = StrokeCap.Round))
    drawCircle(c, 6.5f * e, at(f), alpha = .25f); drawCircle(if (day) Skin.GoldHi else Color(0xFFF3F5FF), 3.8f * e, at(f)); drawCircle(if (day) Skin.GoldLo else Color(0xFF6C78B8), 3.8f * e, at(f), style = Stroke(.6f * e))
}

/** El clima con volumen: sol o luna, nube, gotas, rayo o neblina. */
fun Modifier.weatherArt(code: Int, day: Boolean): Modifier = drawWithCache {
    val sky = SkinTones.sky(code); val k = size.minDimension / 100f
    val sun = Brush.radialGradient(0f to Color(0xFFFFF0B8), .55f to Color(0xFFFFC93C), 1f to Color(0xFFEE9A1E), center = Offset(42f, 34f), radius = 42f); val moon = Brush.radialGradient(0f to Color(0xFFFFFFFF), 1f to Color(0xFFA9B2DC), center = Offset(42f, 34f), radius = 46f)
    val cloud = Brush.verticalGradient(listOf(Color(0xFFFBFCFF), Color(if (sky.wet || sky.fog) 0xFF8E98CC else 0xFFAFB8E0)), 22f, 78f); val drop = Brush.verticalGradient(listOf(Color(0xFF9FC8FF), Color(0xFF3F78E0)), 76f, 98f)
    val body = PathParser().parsePathString("M22 74q-19 0-19-16t18-17Q25 20 48 20q21 0 27 19 23-2 25 17 0 18-20 18z").toPath(); val hi = PathParser().parsePathString("M23 45Q28 28 46 27").toPath(); val bolt = PathParser().parsePathString("M54 62L38 84h11l-5 16 20-24H53z").toPath()
    onDrawBehind { withTransform({ scale(k, k, Offset.Zero) }) {
        if (!sky.cloud || code in 1..2) translate(if (sky.cloud) 18f else 0f, if (sky.cloud) -14f else 4f) {
            drawCircle(if (day) sun else moon, if (sky.cloud) 23f else 32f, Offset(50f, 46f))
            if (!day) { drawCircle(Color(0x558089B8), 5f, Offset(42f, 40f)); drawCircle(Color(0x558089B8), 3.5f, Offset(58f, 52f)) }
        }
        if (sky.cloud) translate(0f, if (sky.wet || sky.storm || sky.fog) -6f else 4f) { drawPath(body, cloud); drawPath(hi, Color.White, alpha = .85f, style = Stroke(4f, cap = StrokeCap.Round)) }
        if (sky.wet) for ((x, y) in listOf(26 to 74, 50 to 78, 74 to 74)) if (!(sky.storm && x == 50)) translate(x.toFloat(), y.toFloat()) { drawPath(Path().apply { moveTo(0f, 0f); quadraticTo(-7f, 10f, -7f, 14f); arcTo(androidx.compose.ui.geometry.Rect(-7f, 7f, 7f, 21f), 180f, -180f, false); quadraticTo(7f, 10f, 0f, 0f) }, drop) }
        if (sky.storm) drawPath(bolt, Skin.Gold)
        if (sky.fog) for ((i, y) in listOf(80f, 90f).withIndex()) drawLine(Color(0xFF9AA3CF), Offset(14f + 12 * i, y), Offset(76f + 12 * i, y), 4.5f, StrokeCap.Round)
    } }
}

/** Un disco de vinilo; con carátula, ella va en el centro. */
fun Modifier.vinyl(cover: Boolean): Modifier = drawWithCache {
    val r = size.minDimension / 2; val e = 1.dp.toPx(); val c = Offset(size.width / 2, size.height / 2)
    onDrawWithContent {
        drawCircle(Color(0xFF0B0D1C), r); var q = r * .95f; while (q > r * .4f) { drawCircle(Color(0xFF232846), q, style = Stroke(.7f * e)); q -= 1.9f * e }
        if (cover) { drawContent(); drawCircle(Color(0xFF0B0D1C), r * .9f, style = Stroke(r * .2f)); drawCircle(Color(0xFF0B0D1C), r * .13f); drawCircle(Skin.Gold, r * .06f) }
        else { drawCircle(Brush.radialGradient(listOf(Skin.GoldHi, Skin.GoldLo), c, r * .5f), r * .37f); drawCircle(Color(0xFF10142C), r * .08f) }
        drawCircle(Color(0xFF5966A8), r - e * .6f, style = Stroke(1.2f * e))
    }
}

/** Las ondas de la música, quietas. */
fun Modifier.waves(s: Skin): Modifier = drawBehind {
    val h = listOf(10, 18, 30, 22, 40, 54, 70, 48, 62, 38, 52, 30, 20, 34, 16, 10); val step = size.width / h.size; val w = step * .46f
    for ((i, v) in h.withIndex()) { val y = size.height * v / 74f; drawRoundRect(if (i in 6..10) Skin.Gold else Color(0xFF6C78B8), Offset(i * step, (size.height - y) / 2), Size(w, y), CornerRadius(w / 2)) }
}
