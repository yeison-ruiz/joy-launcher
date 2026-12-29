package com.yeison.joylauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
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

    /** La letra (Outfit). Las pruebas la cargan del archivo. */
    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    var letter: FontFamily = FontFamily(listOf(300, 400, 500, 600, 700).map {
        Font(R.font.outfit, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    })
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

/** Los colores de la voz: del azul de navegar al rojo de la música. */
private val Voice = listOf(Neon.Blue, Color(0xFF7A3DF0), Neon.Red)

/**
 * El micrófono de Joy, el mismo en toda la app: grande, con los dos colores y un aro que lo separa del fondo.
 * Mientras te escucha salen ondas de él; en reposo no se anima nada. [onClick] null: lo toca el que lo contiene.
 */
@Composable
fun MicButton(size: Dp, listening: Boolean, onClick: (() -> Unit)?, label: String = "Hablar", icon: ImageVector = Icons.Rounded.Mic) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(listening) {
        t = 0f; if (!listening) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { t = (it - start) / 1_600_000_000f }
    }
    Box((if (onClick != null) Modifier.press(onClick) else Modifier).size(size).drawBehind {
        val r = this.size.minDimension / 2
        if (listening) for (k in 0..1) {
            val p = (t + k * 0.5f) % 1f
            drawCircle(Brush.linearGradient(Voice), r * (1f + 0.42f * p), alpha = 0.45f * (1f - p))
        } else drawCircle(Brush.radialGradient(0f to Voice[1].copy(alpha = 0.55f), 0.6f to Voice[1].copy(alpha = 0.3f), 1f to Color.Transparent, center = center, radius = r * 1.4f), r * 1.4f)
        drawCircle(Brush.linearGradient(Voice), r)
        // Brillo arriba y aro fino: se ve como un botón y no como un dibujo plano
        drawCircle(Brush.verticalGradient(0f to Color(0x47FFFFFF), 0.55f to Color.Transparent), r)
        drawCircle(Color(0x73FFFFFF), r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
    }, contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(size * 0.54f)) }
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
