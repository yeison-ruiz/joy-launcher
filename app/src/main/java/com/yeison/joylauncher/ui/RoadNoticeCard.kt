package com.yeison.joylauncher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeison.joylauncher.data.RoadNotice

private val Brick = Color(0xFFB3261E)
private val Ink = Color(0xFF17181C)

/** Una placa como las de la vía: la señal con el límite y dos renglones. Roja cuando vas pasado, oscura cuando vas bien. */
@Composable
fun RoadNoticeCard(notice: RoadNotice?, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf(notice) }
    if (notice != null) last = notice                 // mientras se va, todavía se lee
    AnimatedVisibility(notice != null, modifier, enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 3 }, exit = fadeOut(tween(200))) {
        val n = last ?: return@AnimatedVisibility
        Row(
            Modifier.height(72.dp).clip(RoundedCornerShape(18.dp)).background(if (n.red) Brick else Color(0xF51B1D24))
                .border(1.dp, if (n.red) Color(0x4DFFFFFF) else Color(0x33FFFFFF), RoundedCornerShape(18.dp)).padding(start = 10.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (n.limit != null) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White).padding(2.dp).border(6.dp, Color(0xFFD32F2F), CircleShape), Alignment.Center) {
                Text("${n.limit}", color = Ink, fontSize = if (n.limit >= 100) 17.sp else 21.sp, fontWeight = FontWeight.Black, maxLines = 1)
            } else if (n.hump) {
                val d = androidx.compose.ui.platform.LocalDensity.current.density
                val sign = remember(n.title) { MarkArt.all(d * 1.6f)[if (n.title == "Batea") "via-b" else "via-r"]!!.asImageBitmap() }
                androidx.compose.foundation.Image(sign, null, Modifier.size(52.dp))
            } else CameraMark(Modifier.size(54.dp).padding(9.dp))
            Spacer(Modifier.width(13.dp))
            Column {
                Text(n.title, color = Color(0xFFFFF8EC), fontSize = 23.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Neon.letter, maxLines = 1)
                Text(n.detail, color = if (n.red) Color(0xFFFFE1DC) else Color(0xFFF2B84B), fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, fontFamily = Neon.letter, maxLines = 1)
            }
            if (n.camera && n.limit != null) { Spacer(Modifier.width(16.dp)); CameraMark(Modifier.size(34.dp)) }
        }
    }
}

/** La cámara de la señal de tránsito, dibujada a mano. */
@Composable
private fun CameraMark(modifier: Modifier) = Canvas(modifier) {
    val w = size.width; val c = Color(0xFFFFF8EC)
    drawRoundRect(c, Offset(w * .30f, w * .16f), Size(w * .30f, w * .2f), CornerRadius(w * .06f))
    drawRoundRect(c, Offset(0f, w * .26f), Size(w, w * .58f), CornerRadius(w * .12f))
    drawCircle(Color(0xFF1B1D24), w * .2f, Offset(w * .46f, w * .55f)); drawCircle(c, w * .1f, Offset(w * .46f, w * .55f))
    drawCircle(Color(0xFFD32F2F), w * .05f, Offset(w * .84f, w * .4f))
}
