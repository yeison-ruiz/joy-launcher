package com.yeison.joylauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeison.joylauncher.data.NaturalVoice

/** La voz natural en Ajustes: siempre a la vista, con lo que está pasando y un solo botón. */
@Composable
internal fun NaturalVoiceRow(state: NaturalVoice, text: String, percent: Int, onTap: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Voz natural (la 7)", color = JoyColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(text, color = JoyColors.TextDim, fontSize = 14.sp)
            }
            state.button?.let { SettingsButton(it, Icons.Rounded.VolumeUp, primary = state != NaturalVoice.ON, onClick = onTap) }
        }
        if (state == NaturalVoice.COMING || state == NaturalVoice.WAITING) {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth((percent / 100f).coerceIn(0.01f, 1f)).height(6.dp).background(Color.White.copy(alpha = 0.85f)))
            }
            Text("Deja la app abierta mientras baja. Si la cierras, después sigue donde iba.", color = JoyColors.TextDim, fontSize = 12.sp)
        }
    }
}
