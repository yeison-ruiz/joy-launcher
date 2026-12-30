package com.yeison.joylauncher.ui

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.yeison.joylauncher.data.TripLog
import com.yeison.joylauncher.data.TripShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private val Red = Color(0xFFE5484D)

/** En Ajustes → GPS: grabar un recorrido y mandarlo. */
@Composable
internal fun TripRecorder(onSend: () -> Unit) {
    val c = LocalContext.current
    val on by TripLog.recording.collectAsState()
    Text(if (on) "Grabando el recorrido. Se apaga sola a los 40 minutos." else "Graba por dónde vas y dónde se dibuja el carro, para arreglar el mapa.", color = JoyColors.TextDim, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (on) SettingsButton("Parar y mandar", Icons.Rounded.Stop, primary = true) { TripLog.stop(c); onSend() }
        else {
            SettingsButton("Grabar recorrido", Icons.Rounded.FiberManualRecord, primary = true) { TripLog.start(c); Toast.makeText(c, "Grabando. Ya puedes arrancar", Toast.LENGTH_SHORT).show() }
            if (remember(on) { TripLog.has(c) }) SettingsButton("Mandar el último", Icons.Rounded.Share, primary = false, onClick = onSend)
        }
    }
}

/** Mientras graba: el punto rojo, y un botón para marcar el momento en que el carro se sale. */
@Composable
internal fun TapePill() {
    val on by TripLog.recording.collectAsState()
    if (!on) return
    var marked by remember { mutableIntStateOf(0) }
    LaunchedEffect(marked) { if (marked > 0) { delay(1500); marked = 0 } }
    val s = rememberSkin()
    Row(
        Modifier.scenePanel(s, 24.dp).clickable { marked++; TripLog.add("X") }.height(48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(11.dp).clip(CircleShape).background(Red))
        Spacer(Modifier.width(9.dp))
        Text(if (marked > 0) "Marcado ✓" else "Toca si se sale", color = s.cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Neon.letter)
    }
}

@Composable
internal fun SendTripDialog(onClose: () -> Unit) {
    val c = LocalContext.current
    var file by remember { mutableStateOf<File?>(null) }
    var ready by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf<String?>(null) }
    var why by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { file = withContext(Dispatchers.IO) { runCatching { TripLog.export(c) }.getOrNull() }; ready = true }
    val share = remember(file) { file?.let { TripShare(it) } }
    LaunchedEffect(share) { if (share != null) { val a = withContext(Dispatchers.IO) { share.start() }; address = a; if (a == null) why = share.trouble.ifEmpty { "sin red" } } }
    DisposableEffect(share) { onDispose { share?.stop() } }
    Box(Modifier.fillMaxSize().background(Color(0xAA000000)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 520.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF17181C)).clickable(enabled = false) {}.verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Mandar el recorrido", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val f = file
            when {
                !ready -> Text("Preparando…", color = JoyColors.TextDim, fontSize = 15.sp)
                f == null -> Text("El recorrido quedó muy corto. Anda por lo menos un par de kilómetros con la grabación prendida.", color = JoyColors.Text, fontSize = 15.sp)
                else -> {
                    Text("Ya le quité los primeros y los últimos 300 metros. Mide ${f.length() / 1024 + 1} KB.", color = JoyColors.TextDim, fontSize = 14.sp)
                    address?.let {
                        Text("En tu celular abre el navegador y escribe:", color = JoyColors.Text, fontSize = 15.sp)
                        Text(it, color = Color(0xFFF2C14E), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text("Se descarga el archivo viaje-joy.txt. El celular tiene que ser el que le comparte internet a esta pantalla. Deja esta ventana abierta mientras baja.", color = JoyColors.TextDim, fontSize = 13.sp)
                    }
                    if (why.isNotEmpty()) Text("Para pasarlo directo al celular, conecta esta pantalla al internet de tu celular y vuelve a abrir esta ventana. ($why)", color = JoyColors.TextDim, fontSize = 13.sp)
                    SettingsButton("Mandar por otra app", Icons.Rounded.Share, primary = address == null) {
                        runCatching {
                            val uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)
                            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            i.clipData = ClipData.newRawUri("viaje-joy.txt", uri)
                            c.startActivity(Intent.createChooser(i, "Mandar el recorrido").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { Toast.makeText(c, "No hay ninguna app para mandarlo", Toast.LENGTH_LONG).show() }
                    }
                }
            }
            SettingsButton("Cerrar", Icons.Rounded.Close, primary = false, onClick = onClose)
        }
    }
}
