package com.yeison.joylauncher.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import com.yeison.joylauncher.data.Greeting
import com.yeison.joylauncher.data.Spotify
import com.yeison.joylauncher.media.MediaHub
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import org.junit.Assert.assertEquals

/** Dibuja de verdad las pantallas nuevas, al tamaño de la del carro: que no fallen ni salgan vacías. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w1024dp-h600dp-land-mdpi")
class ScreensTest {
    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    @org.junit.Before fun letra() {
loadArt = { id -> android.graphics.BitmapFactory.decodeFile("src/main/res/drawable-xhdpi/" + when (id) { com.yeison.joylauncher.R.drawable.joy_mapa -> "joy_mapa"; com.yeison.joylauncher.R.drawable.joy_apps -> "joy_apps"; else -> "joy_audifonos" } + ".webp").asImageBitmap() }
        Neon.letter = androidx.compose.ui.text.font.FontFamily(listOf(300, 400, 500, 600, 700).map {
            androidx.compose.ui.text.font.Font(java.io.File("src/main/res/font/outfit_$it.ttf"), androidx.compose.ui.text.font.FontWeight(it)) })
    }
    /**
     * El reloj de animaciones de Compose vive más que cada prueba. Si la anterior terminó con un cuadro pendiente, el simulador
     * lo bota, Compose lo sigue esperando y la siguiente pantalla se queda congelada. Aquí se deja como recién prendido.
     */
    @org.junit.Before fun relojLimpio() {
        val d = androidx.compose.ui.platform.AndroidUiDispatcher.Main[kotlin.coroutines.ContinuationInterceptor]!!
        for (f in d.javaClass.declaredFields) {
            if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
            f.isAccessible = true
            if (f.type == Boolean::class.javaPrimitiveType) f.setBoolean(d, false) else (f.get(d) as? MutableCollection<*>)?.clear()
        }
    }
    private fun shot(name: String, realMs: Long = 0, content: @Composable () -> Unit) {
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup(); val a = c.get()
        a.setContent { content() }
        repeat(60) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120)) }
        // Las esperas de Compose van con el reloj de verdad
        val end = System.currentTimeMillis() + realMs
        while (System.currentTimeMillis() < end) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40)) }
        val v = a.findViewById<View>(android.R.id.content)
        v.measure(View.MeasureSpec.makeMeasureSpec(1024, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1024, 600)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        val b = Bitmap.createBitmap(1024, 600, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        val colors = HashSet<Int>(); for (x in 0 until 1024 step 9) for (y in 0 until 600 step 9) colors += b.getPixel(x, y)
        if (System.getenv("JOY_SHOTS") != null) {
            val o = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 82, o)
            android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEach { println("SHOT:$name:$it") }
        }
        assertTrue("$name salió vacía (${colors.size} colores)", colors.size > 40)
    }

    @Test fun letreros() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication(); val art = SignArt(ctx, 3f) { java.io.File("src/main/assets/mapa/$it").inputStream() }
        val all = listOf("trancon" to "Trancón", "lento" to "Tráfico lento", "lluvia" to "Lluvia", "aguacero" to "Aguacero").map { (i, t) ->
            art.draw(com.yeison.joylauncher.data.RoadSign(com.google.android.gms.maps.model.LatLng(0.0, 0.0), i, t, if (i[0] == 'l' && i != "lento" || i == "aguacero") "en unos 15 min" else "400 m")) }
        shot("letreros") {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF333E72))) {
                all.forEach { androidx.compose.foundation.Image(it.asImageBitmap(), null) }
            }
        }
    }

    @Test fun intro() = shot("intro", 9000) {
        // Sin el video: aquí no hay chip que lo dibuje
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) { WelcomeOverlay(Greeting.Moment.NIGHT, "Yeison", "Domingo  ·  10:23  ·  21°", "Casa, Mis papás, Mi suegra", "Playlists y Me gusta", { 0 }, false, "", {}, {}, {}, {}) }
    }

    /** Con tu propia foto (aquí, un parqueadero inventado muy claro): las letras se tienen que leer igual. */
    @Test fun introConMiFoto() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = android.graphics.Paint()
        for (y in 0 until 720) { p.color = android.graphics.Color.rgb(150 + y / 8, 160 + y / 9, 175 + y / 10); c.drawLine(0f, y.toFloat(), 1280f, y.toFloat(), p) }
        p.color = android.graphics.Color.WHITE; c.drawRoundRect(400f, 300f, 880f, 560f, 60f, 60f, p)
        val f = java.io.File(app.cacheDir, "foto.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        assertEquals("Listo, ya es tu intro", com.yeison.joylauncher.data.MyIntro.save(app, android.net.Uri.fromFile(f)))
        shot("mifoto", 9000) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) { WelcomeOverlay(Greeting.Moment.NIGHT, "Yeison", "Domingo  ·  10:23  ·  21°", "Casa, Mis papás, Mi suegra", "Playlists y Me gusta", { 0 }, false, "", {}, {}, {}, {}) }
        }
        com.yeison.joylauncher.data.MyIntro.clear(app)
    }

    /** La app completa abierta de cero: lo primero que se ve es la intro, y el mapa sale al tocar Navegar. */
    // Otra versión de Android: así tiene su propio reloj de animaciones y no se cruza con las demás pruebas
    @Config(sdk = [33], qualifiers = "w840dp-h378dp-land-xhdpi")
    @Test fun alAbrir_primeroLaIntro_yLuegoElMapa() {
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup(); val a = c.get()
        shadowOf(a.application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.RECORD_AUDIO)
        a.setContent { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
            HomeScreen(androidx.compose.runtime.remember { MediaHub(a) }, androidx.compose.runtime.remember { com.yeison.joylauncher.data.LocationHub(a) }, fresh = true) } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        val v = a.findViewById<View>(android.R.id.content)
        fun pic(name: String): Bitmap { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); print(name, b); return b }
        val first = pic("abre")
        // Ni la barra de la izquierda ni el mapa ni las tarjetas: solo el fondo oscuro de la intro
        for (x in 0 until first.width step 7) for (y in 0 until first.height step 7) { val p = first.getPixel(x, y); assertTrue("Se vio otra cosa en $x,$y", android.graphics.Color.red(p) < 40 && android.graphics.Color.green(p) < 40 && android.graphics.Color.blue(p) < 40) }
        val end = System.currentTimeMillis() + 9000
        while (System.currentTimeMillis() < end) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40)) }
        pic("abreintro")
        val t = android.os.SystemClock.uptimeMillis()
        listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP).forEachIndexed { i, act ->
            a.window.decorView.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + i * 60L, act, v.width * 0.2f, v.height * 0.6f, 0)); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)) }
        repeat(30) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)) }
        val map = pic("abremapa"); var changed = 0
        for (x in 0 until first.width step 7) for (y in 0 until first.height step 7) if (map.getPixel(x, y) != first.getPixel(x, y)) changed++
        assertTrue("Navegar no abrió el mapa", changed > 500)
    }
    private fun print(name: String, b: Bitmap) {
        if (System.getenv("JOY_SHOTS") == null) return
        val o = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 82, o)
        android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEach { println("SHOT:$name:$it") }
    }

    @Suppress("UNCHECKED_CAST")
    private fun set(m: MediaHub, field: String, v: Any) { val f = MediaHub::class.java.getDeclaredField(field); f.isAccessible = true; (f.get(m) as kotlinx.coroutines.flow.MutableStateFlow<Any>).value = v }
    @Composable private fun Split(tab: Int = 0, song: com.yeison.joylauncher.media.NowPlaying? = null) = Row(Modifier.fillMaxSize().drawBehind {
        // Un mapa de mentiras, para ver cómo se funde con la música
        drawRect(Color(0xFF2B3A6B)); var x = -600f
        while (x < size.width + 600f) { drawLine(Color(0xFF7F8AC4), Offset(x, 0f), Offset(x + 420f, size.height), 9f); drawLine(Color(0xFF5B66A3), Offset(x + 90f, size.height), Offset(x + 500f, 0f), 5f); x += 150f }
        drawLine(Color(0xFF3D8BFF), Offset(size.width * 0.82f, size.height), Offset(size.width * 0.74f, 0f), 16f)
    }) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        MusicSplit(androidx.compose.runtime.remember { MediaHub(ctx).also { m -> if (song != null) { set(m, "_state", song); set(m, "_hasAccess", true) } } }, false, tab, false, null, {}, {}, Modifier.weight(1.5f).fillMaxHeight().zIndex(1f))
        Box(Modifier.weight(1f).fillMaxHeight()) { SplitMap(Icons.Rounded.TurnRight, "300 m", "Gira a la derecha hacia la Calle 50", 42, 60, "18 min", "9,4 km · 10:42", "Curva cerrada a la derecha", com.yeison.joylauncher.data.RoadNotice.of(com.yeison.joylauncher.data.CameraWatch.Ahead(300, 40), false, 52, 40), {}) }
    }
    @Test fun musicaSinConectar() { Spotify.disconnect(androidx.test.core.app.ApplicationProvider.getApplicationContext()); shot("conectar") { Split() } }
    @Test fun laVozNaturalEnAjustes() = shot("voznatural", 300) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.width(620.dp).background(androidx.compose.ui.graphics.Color(0xFF12162A)).padding(24.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
            for ((s, x) in listOf(com.yeison.joylauncher.data.NaturalVoice.GET to "", com.yeison.joylauncher.data.NaturalVoice.COMING to "Bajando: 40 %", com.yeison.joylauncher.data.NaturalVoice.OFF to "", com.yeison.joylauncher.data.NaturalVoice.ON to ""))
                NaturalVoiceRow(s, s.say(x, 1.3f, ""), 40) {}
        }
    }

    /** Recién prendido el carro: sin internet espera, y cuando llega salen las playlists sin tocar nada. */
    @Test fun musicaSinInternetTodavia() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>(); val pace = Spotify.fake
        Spotify.disconnect(c); c.getSharedPreferences("spotify", 0).edit().putString("refresh", "x").commit(); Spotify.init(c)
        val asked = java.util.concurrent.atomic.AtomicInteger(); var net = Long.MAX_VALUE
        try {
            Spotify.fake = { _, path ->
                if (path.startsWith("/me/playlists")) asked.incrementAndGet()
                if (System.currentTimeMillis() < net) throw java.net.UnknownHostException("Unable to resolve host \"accounts.spotify.com\"")
                if (path.startsWith("/me/playlists")) Spotify.Resp(200, """{"items":[{"name":"Para manejar","uri":"u1"},{"name":"Salsa","uri":"u2"}]}""") else Spotify.Resp(204, "")
            }
            shot("esperando", 900) { Split() }
            assertTrue("No se dio cuenta de que no había internet", asked.get() > 0 && Spotify.library.playlists == null); assertTrue(Spotify.connected.value)
            net = System.currentTimeMillis() + 1500      // llega el internet mientras la pantalla está abierta
            shot("llego", 5000) { Split() }
            assertTrue("No volvió a intentar sola", Spotify.library.playlists?.size == 2)
            assertTrue(Spotify.savedPlaylists(c).size == 2)
        } finally { Spotify.fake = pace; Spotify.disconnect(c) }
    }

    @Test fun musicaConPlaylists() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        c.getSharedPreferences("spotify", 0).edit().putString("refresh", "x").putString("access", "x").putLong("expires", Long.MAX_VALUE).commit(); Spotify.init(c)
        Spotify.library.playlists = listOf("Para manejar", "Salsa de la buena", "Rancheras de mi papá para el camino", "Fin de semana", "Tranquila", "Gimnasio", "Vallenato").mapIndexed { i, n -> Spotify.SpPlaylist(n, "u$i", null, 40 + i) }
        shot("playlists") { Split() }
        shot("sonando", 1200) { Split(0, com.yeison.joylauncher.media.NowPlaying("Noche en la montaña", "Los del Camino", isPlaying = true, durationMs = 220_000)) }
        Spotify.library.keep(Spotify.LIKED.uri, Spotify.Songs(List(9) { Spotify.SpTrack(listOf("Vivir mi vida", "Noche en la montaña", "Una canción con el nombre bien largo")[it % 3], "Los del Camino", "t$it", null) }, null, 9))
        shot("megusta", 1200) { Split(1, com.yeison.joylauncher.media.NowPlaying("Noche en la montaña", "Los del Camino", isPlaying = true, durationMs = 220_000)) }
        shot("buscar") { Split(2) }
        shot("microfonos", 700) { Row(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF0B0F18)) }, androidx.compose.foundation.layout.Arrangement.SpaceEvenly, androidx.compose.ui.Alignment.CenterVertically) { MicButton(160.dp, false, {}); MicButton(160.dp, true, {}) } }
        Spotify.disconnect(c)
    }

    /** La barra de Joy en el carro (400) y en el celular (338, corta para no tapar el carro). */
    @Test fun barraDeJoy() {
        @Composable fun Bar(w: Int, listening: Boolean = false, heard: String = "", msg: String? = null) = AssistantBar(listening, heard, msg, false, false, null, {}, {}, {}, {}, Modifier.width(w.dp))
        shot("barra", 700) { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF333E72)) }.padding(20.dp), androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), androidx.compose.foundation.layout.Arrangement.SpaceBetween) { Bar(400); Bar(338) }
            Row(Modifier.fillMaxWidth(), androidx.compose.foundation.layout.Arrangement.SpaceBetween) { Bar(400, true, "vamos para la casa"); Bar(338, true) }
            Row(Modifier.fillMaxWidth(), androidx.compose.foundation.layout.Arrangement.SpaceBetween) { Bar(400, msg = "Encontré 5 restaurantes cerca, dime cuál o toca uno en la lista"); Bar(338) }
        } }
    }

    /** El tablero completo con el mapa de noche y de día. */
    @Test fun todoElTablero() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val art = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFB03A2E.toInt()) }
        fun media(on: Boolean) = MediaHub(app).apply { preview(if (on) com.yeison.joylauncher.media.NowPlaying(title = "Limonar", artist = "Greeicy", isPlaying = true, durationMs = 200_000, art = art) else com.yeison.joylauncher.media.NowPlaying(), 124_000) }
        for (day in listOf(false, true)) {
            SkinState.dayMap = day; val s = Skin(if (day) com.yeison.joylauncher.data.SkinTones.DAY else com.yeison.joylauncher.data.SkinTones.NIGHT)
            shot(if (day) "tablerodia" else "tableronoche") { Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(if (day) 0xFFE8ECF5 else 0xFF333E72)) }.railBack(s, 0f)) {
                val now = java.util.Date(1767105200000L)
                AppRail(now, emptyList(), {}, false, {}, {}, {})
                androidx.compose.foundation.layout.Column(Modifier.padding(start = 94.dp, top = 14.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    MediaCard(media(false), false, 340.dp); MediaCard(media(true), false, 340.dp)
                    Box(Modifier.width(340.dp)) { ManeuverBanner(com.yeison.joylauncher.data.Step("Gira a la derecha por la Carrera 14", "TURN_RIGHT", com.google.android.gms.maps.model.LatLng(0.0, 0.0)), 250.0) }
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(30.dp)) {
                        for ((c, d) in listOf(0 to true, 0 to false, 2 to true, 3 to false, 63 to true, 95 to false, 45 to true)) Box(Modifier.size(43.dp).weatherArt(c, d))
                    }
                    MediaCard(media(true), true, 340.dp); MediaCard(media(true), true, 200.dp)     // en ruta: ancha y angosta
                }
                Box(Modifier.fillMaxSize().padding(start = 94.dp, end = 14.dp, bottom = 14.dp, top = 14.dp)) {
                    StreetPill("Calle 49", 40f, 240.dp, Modifier.align(androidx.compose.ui.Alignment.TopEnd))
                    SpeedWeather(com.yeison.joylauncher.data.Board.Parts(true, true), {}, if (day) 48 else 5, if (day) 30 else null, com.yeison.joylauncher.data.Weather(tempC = 22, code = if (day) 2 else 63, isDay = day), now, null, Modifier.align(androidx.compose.ui.Alignment.BottomStart))
                    AssistantBar(false, "", null, false, false, null, {}, {}, {}, {}, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).width(400.dp))
                }
            } }
        }
        SkinState.dayMap = false
    }
    /** Con ruta puesta: la tarjeta del viaje, la lista de lugares y los avisos. */
    @Test fun mandarElRecorrido() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>(); val log = com.yeison.joylauncher.data.TripLog
        log.start(c); for (i in 0..200) log.add("f", 4.53 + i * 1e-4, -75.67, 5f)
        shot("caja", 9000) { Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF333E72)) }) {
            androidx.compose.foundation.layout.Column(Modifier.padding(14.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) { TapePill(); TripRecorder {} }
            Box(Modifier.fillMaxSize().padding(start = 400.dp)) { SendTripDialog {} } } }
        log.stop(c)
    }

    /** Lo que sale cuando vas pasado y cuando viene una cámara, encima del tablero. */
    @Test fun avisosDeVelocidadYCamaras() {
        fun n(a: com.yeison.joylauncher.data.CameraWatch.Ahead?, over: Boolean, v: Int, l: Int?) = com.yeison.joylauncher.data.RoadNotice.of(a, over, v, l)
        fun a(m: Int?, l: Int?) = com.yeison.joylauncher.data.CameraWatch.Ahead(m, l)
        for (day in listOf(false, true)) { SkinState.dayMap = day
            shot(if (day) "avisosdia" else "avisosnoche") { androidx.compose.material3.ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = Neon.letter)) { Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(if (day) 0xFFE8ECF5 else 0xFF333E72)) }) {
                androidx.compose.foundation.layout.Column(Modifier.padding(start = 380.dp, top = 14.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) { RoadNoticeCard(n(a(300, 40), false, 38, 40)); RoadNoticeCard(n(a(150, 40), false, 62, 40)); RoadNoticeCard(n(a(null, 60), false, 55, 60)); RoadNoticeCard(n(a(200, null), false, 45, null)); RoadNoticeCard(com.yeison.joylauncher.data.RoadNotice.of(null, false, 42, 60, com.yeison.joylauncher.data.HumpWatch.Ahead(80, false)))
                    androidx.compose.foundation.layout.Row(Modifier, androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) { MarkArt.all(4f).values.forEach { androidx.compose.foundation.Image(it.asImageBitmap(), null) }; MarkArt.all(1f).values.forEach { androidx.compose.foundation.Image(it.asImageBitmap(), null) } } }
                RoadNoticeCard(n(null, true, 74, 60), Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(start = 14.dp, bottom = 142.dp))
                SpeedWeather(com.yeison.joylauncher.data.Board.Parts(true, true), {}, 74, 60, com.yeison.joylauncher.data.Weather(tempC = 22, code = 2, isDay = day), java.util.Date(1798790434000L), null, Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(14.dp))
            } } } }
        SkinState.dayMap = false
    }

    @Test fun conRuta() {
        val o = com.google.android.gms.maps.model.LatLng(4.53, -75.67); val place = com.yeison.joylauncher.data.Place("Estadio Centenario", "Cl. 21 # 13-55, Armenia", o)
        for (day in listOf(false, true)) {
            SkinState.dayMap = day
            shot(if (day) "viajedia" else "viajenoche") { androidx.compose.material3.ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = Neon.letter)) { Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(if (day) 0xFFE8ECF5 else 0xFF333E72)) }) {
                Row(Modifier.fillMaxSize().padding(14.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                    TripBar(null, place, com.yeison.joylauncher.data.RouteInfo(listOf(o, o), 1980, 9000), com.yeison.joylauncher.data.Progress(0, o, 0.0, 5400.0, 0, 200.0, 0f), 9000.0, true, {}, {}, {}, {}, Modifier)
                    androidx.compose.foundation.layout.Column(Modifier.width(300.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        FasterRouteCard(6, {}, {}); UpdateCard("v1.150", false, 0, null) {}
                    }
                    NearbyPanel("Restaurantes", List(5) { place }, { "1,2 km" }, {}, {})
                }
            } } }
        }
        SkinState.dayMap = false
    }

    @Test fun elEcualizador_marcaPorDondeVa_yEnPausaSeCalma() {
        assertEquals(0, Pulse.lit(0f)); assertEquals(40, Pulse.lit(0.5f)); assertEquals(80, Pulse.lit(1.4f))
        for (b in 0..200) for (i in 0 until Pulse.BARS) { assertTrue(Pulse.height(i, b, true) in 0f..1f); assertTrue(Pulse.height(i, b, false) < 0.45f) }
    }
}
