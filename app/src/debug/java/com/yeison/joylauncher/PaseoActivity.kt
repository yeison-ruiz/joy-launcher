package com.yeison.joylauncher

import android.location.Location
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.android.gms.maps.model.LatLng
import com.yeison.joylauncher.data.FreeMap
import com.yeison.joylauncher.data.Place
import com.yeison.joylauncher.data.Prefs
import com.yeison.joylauncher.data.Progress
import com.yeison.joylauncher.data.RoadMatcher
import com.yeison.joylauncher.data.RouteGeometry
import com.yeison.joylauncher.data.RouteInfo
import com.yeison.joylauncher.data.RouteTracker
import com.yeison.joylauncher.ui.FreeMapPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.random.Random

/** adb shell am start -n com.yeison.joylauncher/.PaseoActivity --es viaje armenia --ez ruta true --es tema night --ez plano false --ei kmh 40 */
class PaseoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trip = intent.getStringExtra("viaje") ?: "armenia"
        val withRoute = intent.getBooleanExtra("ruta", true); val kmh = intent.getIntExtra("kmh", 40); val skip = intent.getIntExtra("salto", 0).toDouble()
        Prefs(this).mapTheme = intent.getStringExtra("tema") ?: "night"
        Log.i("PASEO", "mapa libre disponible: ${FreeMap.available(this)}")
        com.yeison.joylauncher.ui.TILT = intent.getIntExtra("grados", 62).toDouble()
        Prefs(this).routeColor = intent.getStringExtra("color") ?: "ice"; Prefs(this).freeZoom = intent.getIntExtra("cerca", 180) / 10f
        setContent {
            var pts by remember { mutableStateOf<List<LatLng>?>(null) }
            var loc by remember { mutableStateOf<Location?>(null) }
            var prog by remember { mutableStateOf<Progress?>(null) }
            var at by remember { mutableStateOf(0L) }
            LaunchedEffect(Unit) {
                if (!intent.getBooleanExtra("guardar", false)) return@LaunchedEffect
                delay(12_000); com.yeison.joylauncher.data.OfflineMaps.downloadArea(this@PaseoActivity, LatLng(4.535, -75.675))
                com.yeison.joylauncher.data.OfflineMaps.state.collect { Log.i("PASEO", "guardar: ${it.text}") }
            }
            LaunchedEffect(Unit) {
                val p = withContext(Dispatchers.IO) {
                    val j = JSONObject(assets.open("paseo/$trip.json").bufferedReader().readText())
                        .getJSONArray("routes").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
                    (0 until j.length()).map { LatLng(j.getJSONArray(it).getDouble(1), j.getJSONArray(it).getDouble(0)) }.let { osm ->
                        // Como la manda Google: corrida unos metros y con ondas
                        val off = intent.getIntExtra("corrida", 0); if (off == 0) return@let osm
                        val g = RouteGeometry(osm, emptyList()); var m = 0.0; val out = ArrayList<LatLng>()
                        while (m < g.total) { val q = g.at(m, 0.0); val r = Math.toRadians(q.bearing + 90.0); val o = off + 2 * Math.sin(m / 9)
                            out += LatLng(q.snapped.latitude + o * Math.cos(r) / 110_540, q.snapped.longitude + o * Math.sin(r) / 111_000); m += 8 }
                        out
                    }.let { com.yeison.joylauncher.data.RouteShape.polish(it).points }
                }
                pts = p
                val geo = RouteGeometry(p, emptyList()); val tracker = RouteTracker(geo); var along = skip; val rnd = Random(4)
                while (true) {
                    val g = geo.at(along, 0.0)
                    val h = Math.toRadians(rnd.nextDouble(360.0)); val e = rnd.nextDouble(5.0)      // el GPS nunca es exacto
                    val n = SystemClock.elapsedRealtimeNanos()
                    val l = Location("gps").apply { latitude = g.snapped.latitude + e * Math.cos(h) / 110_540; longitude = g.snapped.longitude + e * Math.sin(h) / 111_000
                        speed = kmh / 3.6f; bearing = g.bearing; accuracy = 6f; elapsedRealtimeNanos = n; time = System.currentTimeMillis() }
                    if (withRoute) { prog = tracker.update(LatLng(l.latitude, l.longitude), l.bearing, 6f, n / 1_000_000, l.speed)?.progress; at = n }
                    loc = l
                    if (along.toInt() % 50 < 12) Log.i("PASEO", "calles en memoria ${RoadMatcher.roadCount} · ${RoadMatcher.status.replace('\n', ' ')}")
                    delay(1000); along = (along + kmh / 3.6).coerceAtMost(geo.total)
                }
            }
            val route = remember(pts) { pts?.takeIf { withRoute }?.let { RouteInfo(it, 600, 3000, traffic = RouteGeometry(it, emptyList()).let { g ->
                fun near(m: Double) = it.indices.firstOrNull { i -> g.alongAt(i) >= m } ?: it.lastIndex
                listOf(com.yeison.joylauncher.data.TrafficSpan(near(skip + 330), near(skip + 850), "TRAFFIC_JAM")) }) } }
            // "Vamos al Estadio Centenario": 0 = nada, 1 = lista de sitios visto de lejos, 2 = ya con destino (y la lista todavía abierta), 3 = lista cerrada
            var step by remember { mutableStateOf(0) }
            val voice = intent.getBooleanExtra("voz", false)
            val sites = remember { listOf(LatLng(4.5155, -75.7015), LatLng(4.541, -75.669)) }
            LaunchedEffect(Unit) { if (voice) { delay(9000); step = 1; delay(9000); step = 2; delay(9000); step = 3 } }
            var marks by remember { mutableStateOf<List<com.yeison.joylauncher.data.RoadMark>>(emptyList()) }
            LaunchedEffect(Unit) { marks = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.yeison.joylauncher.data.RoadMarks.all(this@PaseoActivity) } }
            // Con el internet apagado: cuánto se demora en sacar la ruta y en encontrar un sitio
            if (intent.getBooleanExtra("rutas", false)) LaunchedEffect(Unit) {
                val o = com.yeison.joylauncher.data.OfflineTrip; val c = this@PaseoActivity; val arm = com.google.android.gms.maps.model.LatLng(4.535, -75.6757)
                Log.i("PASEO", "RUTA internet=${o.online(c)}")
                for ((n, to) in listOf("Pereira" to com.google.android.gms.maps.model.LatLng(4.8143, -75.6946), "Salento" to com.google.android.gms.maps.model.LatLng(4.6375, -75.5705), "Genova" to com.google.android.gms.maps.model.LatLng(4.2065, -75.7905))) {
                    val t0 = SystemClock.elapsedRealtime(); val r = o.routes(c, arm, to).firstOrNull(); Log.i("PASEO", "RUTA $n: ${r?.meters} m, ${r?.seconds?.div(60)} min, ${r?.steps?.size} pasos, guardada=${r?.offline}, tardó ${SystemClock.elapsedRealtime() - t0} ms") }
                for (q in listOf("terminal de armenia", "calle 21 con carrera 14")) { val t0 = SystemClock.elapsedRealtime(); val s = o.suggest(c, q, arm); Log.i("PASEO", "RUTA busca '$q': ${s.take(3).map { it.title }} en ${SystemClock.elapsedRealtime() - t0} ms") }
                val t0 = SystemClock.elapsedRealtime(); Log.i("PASEO", "RUTA bombas: ${o.nearby(c, "gasolinera", arm).take(3).map { it.name }} en ${SystemClock.elapsedRealtime() - t0} ms")
            }
            FreeMapPanel(marks = marks, location = loc, is3D = !intent.getBooleanExtra("plano", false), follow = step != 1, onUserMoved = {}, route = if (voice && step < 2) null else route,
                picks = if (intent.getBooleanExtra("sitios", false) || step == 1 || step == 2) sites else emptyList(),
                destination = route?.takeIf { !voice || step >= 2 }?.let { Place("Destino", "", it.points.last()) }, progress = if (voice && step < 2) null else prog, progressAt = at, speedKmh = kmh, onMap = { mv, m ->
                    var n = 0; var cpu = 0.0; var gl = 0.0; var last: org.maplibre.android.maps.RenderingStats? = null; var t0 = SystemClock.elapsedRealtime()
                    val hide = intent.getStringExtra("sin")?.split(",").orEmpty()
                    mv.addOnDidFinishRenderingFrameListener(org.maplibre.android.maps.MapView.OnDidFinishRenderingFrameWithStatsListener { _, st ->
                        n++; cpu += st.encodingTime; gl += st.renderingTime; last = st
                        val t = SystemClock.elapsedRealtime()
                        if (t - t0 >= 4000) {
                            m.style?.let { s -> hide.forEach { id -> s.getLayer(id)?.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility("none")) } }
                            Log.i("PASEO", "MIDE inclinacion=${m.cameraPosition.tilt.toInt()} sin=$hide cuadros/s=%.1f cpu=%.1fms gl=%.1fms dibujos=${last?.numDrawCalls} bytes=${last?.bufferUpdateBytes} tex=${last?.textureUpdateBytes}".format(n * 1000.0 / (t - t0), cpu / n * 1000, gl / n * 1000)); n = 0; cpu = 0.0; gl = 0.0; t0 = t
                        }
                    }) },
                rain = if (intent.getBooleanExtra("lluvia", false)) com.yeison.joylauncher.data.RainAhead.Rain(12, false, skip + 1500) else null)
            // Quindío y Risaralda para andar sin internet: cuánto pesan y cuánto se demoran
            if (intent.getBooleanExtra("guarda", false)) LaunchedEffect(Unit) {
                val om = com.yeison.joylauncher.data.OfflineMaps; while (com.yeison.joylauncher.data.FreeMap.savedTiles(this@PaseoActivity) == null) delay(300)
                val t0 = SystemClock.elapsedRealtime(); om.keepPlaces(this@PaseoActivity, quiet = false); var n = 0
                om.state.collect { if (!it.busy || n++ % 400 == 0) Log.i("PASEO", "MAPA ${(SystemClock.elapsedRealtime() - t0) / 1000} s: ${it.text} guardados=${om.placesSaved(this@PaseoActivity)}") }
            }
            // La voz natural: se baja, se prepara y habla; se mide cuánto tarda y se manda un pedazo para oírlo
            if (intent.getBooleanExtra("habla", false)) LaunchedEffect(Unit) {
                val pack = com.yeison.joylauncher.data.VoicePack; val v = com.yeison.joylauncher.data.Voice(this@PaseoActivity, Prefs(this@PaseoActivity))
                suspend fun say(s: String) { val a = SystemClock.elapsedRealtime(); v.say(s, always = true); while (v.isSpeaking) delay(50); Log.i("PASEO", "voz: dijo en ${SystemClock.elapsedRealtime() - a} ms: $s") }
                // Como en la pantalla del carro: muy lenta, todo con las grabadas
                val slow = com.yeison.joylauncher.data.VoiceCache(this@PaseoActivity); slow.rhythm = 9.4f; v.natural(); delay(1500); Log.i("PASEO", "voz: lenta, ${v.current()}")
                for (s in listOf("En 300 metros, Gira a la derecha hacia Cra. 14", "Ruta lista. 18 minutos. En 1,2 kilómetros, En la rotonda, toma la segunda salida hacia Av. Bolívar", "Encontré 5. El más cerca es La Fogata, a 350 m. ¿A cuál vamos?", "Te faltan 18 minutos y 9,4 kilómetros. Llegas a las 10:42 p. m.")) { say(s); Log.i("PASEO", "voz: con ${v.lastWho}") }
                val w = com.yeison.joylauncher.data.RecordedVoice(this@PaseoActivity); val t1 = SystemClock.elapsedRealtime()
                val g = w.sound(w.script.plan("En 300 metros, Gira a la derecha hacia Cra. 14. Te faltan 18 minutos y 9,4 kilómetros. Llegas a las 10:42 p. m.")!!.clips)
                Log.i("PASEO", "voz: armada en ${SystemClock.elapsedRealtime() - t1} ms, ${g?.size} bytes"); java.io.File(filesDir, "grabada.pcm").writeBytes(g ?: ByteArray(0))
                slow.rhythm = null
                pack.ensure(this@PaseoActivity); var shown = ""
                while (!pack.state.value.ready) { delay(500); pack.state.value.text.let { if (it != shown && (pack.state.value.percent % 25 == 0)) { shown = it; Log.i("PASEO", "voz: $it") } } }
                val t0 = SystemClock.elapsedRealtime(); v.natural(); delay(2500); Log.i("PASEO", "voz: lista, ${v.current()}")
                val cache = com.yeison.joylauncher.data.VoiceCache(this@PaseoActivity); val turn = "Gira a la derecha por la Carrera 14"; v.prepare(listOf(turn), true)
                while (com.yeison.joylauncher.data.VoiceText.pieces(turn).any { !cache.has(it) } && SystemClock.elapsedRealtime() - t0 < 90_000) delay(200)
                Log.i("PASEO", "voz: giro preparado en ${SystemClock.elapsedRealtime() - t0} ms, ${v.current()}")
                say(turn); say("Te faltan 18 minutos y 9,4 kilómetros"); v.hold(); delay(3000); say("Encontré 5. El más cerca es Restaurante La Fogata, a 350 m. ¿A cuál vamos?"); Log.i("PASEO", "voz: ultima ${v.lastWho}"); delay(8_000)
                val ready = com.yeison.joylauncher.data.VoiceText.COMMON.flatMap(com.yeison.joylauncher.data.VoiceText::pieces).let { l -> "${l.count(cache::has)} de ${l.size}" }
                Log.i("PASEO", "voz: guardadas $ready, ${v.current()}")
                java.io.File(filesDir, "oir.pcm").writeBytes(cache.get(com.yeison.joylauncher.data.VoiceText.pieces(turn).first()) ?: ByteArray(0))
                Log.i("PASEO", "voz: FIN")
            }
            // La caja negra: graba un minuto de paseo y abre la ventana para mandarlo
            if (intent.getBooleanExtra("caja", false)) {
                val log = com.yeison.joylauncher.data.TripLog; var send by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { log.start(this@PaseoActivity); delay(75_000); log.stop(this@PaseoActivity); send = true }
                LaunchedEffect(loc) { loc?.let { log.fix("f", it) } }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().padding(14.dp), androidx.compose.ui.Alignment.TopEnd) { com.yeison.joylauncher.ui.TapePill() }
                if (send) com.yeison.joylauncher.ui.SendTripDialog {}
            }
            // La barra de Joy encima del mapa: 36 s quieta y luego escuchando, para medir cuánto pesa
            if (intent.getBooleanExtra("barra", false)) {
                var hear by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(36_000); hear = true; Log.i("PASEO", "MIDE barra escuchando"); delay(16_000); hear = false; Log.i("PASEO", "MIDE barra quieta otra vez") }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize(), androidx.compose.ui.Alignment.BottomEnd) {
                    com.yeison.joylauncher.ui.AssistantBar(hear, "", null, false, false, null, {}, {}, {}, {}, androidx.compose.ui.Modifier.padding(14.dp))
                }
            }
        }
    }
}
