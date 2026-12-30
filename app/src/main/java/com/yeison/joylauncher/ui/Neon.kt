package com.yeison.joylauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yeison.joylauncher.R

/** El estilo Neón: azul para navegar, rojo para la música. */
object Neon {
    val Blue = Color(0xFF0A7CFF)
    val Red = Color(0xFFFF1F5A)
    val Sky = Color(0xFFA9C8F5)      // texto suave del lado azul
    val Rose = Color(0xFFFFB3C6)     // texto suave del lado rojo
    val Mist = Color(0xFFAAB4C8)
    val Ink = Color(0xFF050409)

    /** La letra (Outfit), un archivo por grosor: con uno solo variable, algunos celulares la pintaban siempre flaquita. */
    var letter: FontFamily = FontFamily(Font(R.font.outfit_300, FontWeight.Light), Font(R.font.outfit_400, FontWeight.Normal), Font(R.font.outfit_500, FontWeight.Medium),
        Font(R.font.outfit_600, FontWeight.SemiBold), Font(R.font.outfit_700, FontWeight.Bold))
}

/** Resplandor redondo detrás de algo: una sola pintada, no gasta. */
fun Modifier.glow(color: Color, spread: Float = 1.9f, strength: Float = 0.6f) = drawBehind {
    val r = size.minDimension / 2 * spread
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = strength), 0.45f to color.copy(alpha = strength * 0.55f), 1f to Color.Transparent, center = center, radius = r), r)
}

@Composable
fun NeonButton(icon: ImageVector, label: String, size: Dp, color: Color, onClick: (() -> Unit)?, tint: Color = Color.White, glow: Boolean = true, iconSize: Dp = size * 0.5f) {
    Box((if (onClick != null) Modifier.press(onClick) else Modifier).size(size).then(if (glow) Modifier.glow(color) else Modifier).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/**
 * El micrófono de Joy, el mismo en toda la app: el sol del paisaje (de noche, la luna).
 * Mientras te escucha le salen rayos; en reposo no se anima nada. [onClick] null: lo toca el que lo contiene.
 * [motion]: si va en la barra, se mueve al mismo tiempo que el paisaje.
 */
@Composable
fun MicButton(size: Dp, listening: Boolean, onClick: (() -> Unit)?, label: String = "Hablar", light: com.yeison.joylauncher.data.JoyScene.Palette = rememberSceneLight(), motion: SceneMotion? = null) {
    val m = motion ?: rememberSceneMotion(listening, false)
    Box((if (onClick != null) Modifier.press(onClick) else Modifier).size(size).drawBehind {
        val r = this.size.minDimension / 2; val v = m.voice
        if (v > .02f) for (a in 0 until 360 step 15) rotate(a.toFloat()) {
            val out = r * (1.1f + .1f * Math.abs(Math.sin(m.t * 6.0 + a * .13)).toFloat())
            drawLine(Color(light.ring), androidx.compose.ui.geometry.Offset(center.x, center.y - r * 1.05f), androidx.compose.ui.geometry.Offset(center.x, center.y - out), r * .054f, androidx.compose.ui.graphics.StrokeCap.Round, alpha = v)
        }
        drawCircle(Color(light.ring), r)
        val d = r * .925f; drawCircle(Color(light.disc), d)
        // Las franjas del atardecer
        val clip = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, d)) }
        clipPath(clip) {
            for ((y, h) in listOf(.28f to .055f, .43f to .1f, .625f to .4f)) drawRect(Color(light.stripe), androidx.compose.ui.geometry.Offset(center.x - r, center.y + r * y), androidx.compose.ui.geometry.Size(2 * r, r * h))
        }
    }, contentAlignment = Alignment.Center) { Icon(JoyMic, label, tint = Color(light.mic), modifier = Modifier.size(size * 0.56f)) }
}

/** El ecualizador alrededor de la carátula. Las rayas rojas marcan por dónde va la canción. */
object Pulse {
    const val BARS = 80

    /** Alto de la raya [i] (0 a 1). [beat] avanza mientras suena; en pausa queda quieto y bajito. */
    fun height(i: Int, beat: Int, playing: Boolean): Float {
        val a = Math.abs(Math.sin(i * 0.55 + beat * 0.9) * Math.sin(i * 0.21 + 1 + beat * 0.37)).toFloat()
        return if (playing) 0.18f + 0.82f * a else 0.18f + 0.22f * a
    }

    /** Cuántas rayas van prendidas. */
    fun lit(progress: Float) = Math.round(progress.coerceIn(0f, 1f) * BARS)
}

@Composable
fun PulseRing(progress: () -> Float, beat: () -> Int, playing: Boolean, color: Color, modifier: Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val inner = size.minDimension / 2 * 0.787f; val room = size.minDimension / 2 - inner
        val lit = Pulse.lit(progress()); val b = beat(); val w = 4.dp.toPx()
        for (i in 0 until Pulse.BARS) {
            val a = -Math.PI / 2 + i * 2 * Math.PI / Pulse.BARS; val x = Math.cos(a).toFloat(); val y = Math.sin(a).toFloat()
            val h = inner + room * 0.86f * Pulse.height(i, b, playing)
            drawLine(if (i < lit) color else Color(0x38FFFFFF), androidx.compose.ui.geometry.Offset(center.x + inner * x, center.y + inner * y),
                androidx.compose.ui.geometry.Offset(center.x + h * x, center.y + h * y), w, androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
