package com.yeison.joylauncher.data

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.Calendar

/** Saludo al prender el carro: cuándo sale, qué dice y qué lugares ofrece. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class CarStartTest {
    private val min = 60_000L
    private val hour = 60 * min
    private val t0 = 1_798_000_000_000L
    private fun mark(wall: Long, elapsed: Long, uptime: Long = elapsed, off: Boolean = false) = StartRule.Mark(wall, elapsed, uptime, off)

    // ---- Cuándo saluda ----

    @Test fun laPrimeraVez_saluda() = assertTrue(StartRule.shouldGreet(null, mark(t0, min)))

    @Test fun despuesDeTodaLaNoche_saluda() {
        assertTrue("Apagada del todo", StartRule.shouldGreet(mark(t0, 5 * hour), mark(t0 + 9 * hour, min)))
        assertTrue("Solo dormida", StartRule.shouldGreet(mark(t0, 5 * hour, 5 * hour, true), mark(t0 + 9 * hour, 14 * hour, 5 * hour + min)))
        assertTrue("Dormida sin avisar que se apagó", StartRule.shouldGreet(mark(t0, 5 * hour, 5 * hour), mark(t0 + 9 * hour, 14 * hour, 5 * hour + min)))
    }

    @Test fun cadaPrendida_saluda_aunqueSeaCorta() {
        assertTrue("Tanqueando, apagada del todo", StartRule.shouldGreet(mark(t0, 5 * hour), mark(t0 + 5 * min, min)))
        assertTrue("Tanqueando, dormida", StartRule.shouldGreet(mark(t0, 5 * hour, 5 * hour, true), mark(t0 + 5 * min, 5 * hour + 5 * min, 5 * hour)))
        assertTrue("Dormida sin avisar", StartRule.shouldGreet(mark(t0, 5 * hour, 5 * hour), mark(t0 + 10 * min, 5 * hour + 10 * min, 5 * hour + min)))
        assertTrue("Viaje cortico y se reinició", StartRule.shouldGreet(mark(t0, 2 * min).copy(boot = 7), mark(t0 + 9 * min, 4 * min).copy(boot = 8)))
    }

    @Test fun unParpadeo_oDarArranque_noSaludaDosVeces() {
        assertFalse(StartRule.shouldGreet(mark(t0, 5 * hour, 5 * hour, true), mark(t0 + 20_000, 5 * hour + 20_000, 5 * hour + 20_000)))
        assertFalse("Al dar arranque se reinició otra vez", StartRule.shouldGreet(mark(t0, 40_000).copy(boot = 8), mark(t0 + 50_000, 30_000).copy(boot = 9), greetedAt = t0))
    }

    @Test fun alInstalarUnaVersionNueva_saluda() = assertTrue(StartRule.shouldGreet(mark(t0, hour).copy(version = 129), mark(t0 + min, hour + min).copy(version = 130)))

    @Test fun conWazeDosHoras_noSaludaAlVolver() =
        assertFalse(StartRule.shouldGreet(mark(t0, hour), mark(t0 + 2 * hour, 3 * hour)))

    @Test fun siElInternetCorrigeLaHora_noSaludaDeNuevo() =
        assertFalse(StartRule.shouldGreet(mark(1_000_000L, 2 * min), mark(t0, 3 * min)))

    @Test fun siElRelojSeBorro_saludaPeroNoInventaLaHora() {
        assertTrue(StartRule.shouldGreet(mark(t0, 5 * hour), mark(1_600_000_000_000L, min)))
        assertFalse(StartRule.clockOk(1_600_000_000_000L)); assertTrue(StartRule.clockOk(t0))
    }

    @Test fun laPantallaSeApagaYPrende_enLaVidaReal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val w = PowerWatch(app); w.start(); shadowOf(Looper.getMainLooper()).idle()
        w.consume()
        fun pass(d: Duration) = ShadowSystemClock.advanceBy(d)
        repeat(200) { pass(Duration.ofMinutes(1)); shadowOf(Looper.getMainLooper()).idle() }
        assertEquals("Saludó manejando", 0L, w.started.value)
        w.touch(); assertEquals("Saludó al volver de otra app", 0L, w.started.value)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF)); shadowOf(Looper.getMainLooper()).idle()
        pass(Duration.ofMinutes(10)); app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON)); shadowOf(Looper.getMainLooper()).idle()
        assertTrue("No saludó al prender", w.started.value > 0L); w.consume()
        assertTrue(PowerWatch.note(app), "saludó" in PowerWatch.note(app))
        // Radios que avisan la llave y no la pantalla
        app.sendBroadcast(Intent("com.microntek.acc.off")); shadowOf(Looper.getMainLooper()).idle(); pass(Duration.ofMinutes(5))
        app.sendBroadcast(Intent("com.microntek.acc.on")); shadowOf(Looper.getMainLooper()).idle()
        assertTrue("No saludó con el aviso de la llave", w.started.value > 0L); w.consume()
        w.stop()
        // Toda la noche apagada: arranca Joy de nuevo
        app.getSharedPreferences("joy_power", Context.MODE_PRIVATE).edit().putBoolean("off", true).commit()
        pass(Duration.ofHours(8))
        val w2 = PowerWatch(app); w2.start()
        assertTrue("No saludó después de 8 horas", w2.started.value > 0L)
        w2.consume(); w2.touch(); assertEquals("Saludó dos veces", 0L, w2.started.value)
        w2.stop()
    }

    @Test fun abiertaDeCero_laIntroVaSiempreDePrimera() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val a = PowerWatch(app); assertTrue(a.opening(true)); a.consume()
        // La cierras y la abres al ratico: sale igual
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        val b = PowerWatch(app); assertTrue("Abrió en el mapa", b.opening(true)); b.consume()
        // Android la cerró por memoria mientras usabas Waze, o vuelves de Spotify: directo al mapa
        val c = PowerWatch(app); assertTrue("Se atravesó", !c.opening(false))
        // Pero si de verdad se apagó el carro, sí
        app.getSharedPreferences("joy_power", Context.MODE_PRIVATE).edit().putBoolean("off", true).commit()
        ShadowSystemClock.advanceBy(Duration.ofHours(1))
        assertTrue(PowerWatch(app).opening(false))
    }

    @Test fun elCarroSaleSiempre_aunqueElVideoNoAbra() {
        val d = IntroVideo.Do.WAIT; val r = IntroVideo.Do.RETRY; val p = IntroVideo.Do.POSTER
        assertEquals("Va bien", d, IntroVideo.next(9_000, true, false, 1)); assertEquals("Apenas arranca", d, IntroVideo.next(500, false, false, 1))
        assertEquals("Error al despertar", r, IntroVideo.next(100, false, true, 1)); assertEquals("Se quedó mudo", r, IntroVideo.next(1_800, false, false, 1))
        assertEquals("Segunda falla: la foto", p, IntroVideo.next(1_800, false, false, 2)); assertEquals("Se cortó a la mitad", p, IntroVideo.next(3_000, true, true, 1))
        // Pase lo que pase, a los 5 segundos hay carro en la pantalla
        assertTrue((IntroVideo.PATIENCE_MS + 450) * IntroVideo.TRIES < 5_000)
        val f = java.io.File("src/main/res/drawable-nodpi/intro_final.webp"); assertTrue("Falta la foto", f.length() in 10_000..300_000)
    }

    @Test fun lasTarjetasDeAbajoCaben() {
        assertEquals("Pantalla del carro", Board.Parts(true, true), Board.fit(920f, false))
        assertEquals("Celular", Board.Parts(true, false), Board.fit(723f, false))
        assertEquals("Celular con ruta", Board.Parts(false, false), Board.fit(723f, true))
    }

    // ---- Qué dice ----

    @Test fun saludaSegunLaHora() {
        assertEquals(Greeting.Moment.MORNING, Greeting.moment(6)); assertEquals(Greeting.Moment.AFTERNOON, Greeting.moment(12))
        assertEquals(Greeting.Moment.AFTERNOON, Greeting.moment(17)); assertEquals(Greeting.Moment.NIGHT, Greeting.moment(18)); assertEquals(Greeting.Moment.NIGHT, Greeting.moment(1))
        for (h in 0..23) for (d in 1..3) Greeting.hello(Greeting.moment(h), "Yeison", d).let { assertTrue(it, "Yeison" in it && it.length < 50) }
        assertEquals("Repite siempre lo mismo", 3, (1..3).map { Greeting.hello(Greeting.Moment.MORNING, "Yeison", it) }.toSet().size)
        assertTrue("De noche habla duro", Greeting.volume(23) < Greeting.volume(10))
    }

    @Test fun preguntaSegunDondeEstes() {
        val casa = Departure.Option(home, true); val papas = Departure.Option(papas, false)
        assertEquals("¿Vamos a la casa? Son 18 minutos.", Greeting.ask(listOf(casa, papas), 18))
        assertEquals("¿Vamos a la casa? Queda a un minuto.", Greeting.ask(listOf(casa), 1))
        assertEquals("¿Para dónde vamos?", Greeting.ask(listOf(papas), 12))
        assertEquals("", Greeting.ask(emptyList(), null))
    }

    // ---- Qué lugares ofrece ----

    private val home = Departure.Spot("Casa", "", 4.5340, -75.6810)
    private val papas = Departure.Spot("Mis papás", "", 4.5500, -75.6600)
    private val suegra = Departure.Spot("Mi suegra", "", 4.5100, -75.7000)
    private val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 27, 10, 0, 0) }   // domingo
    private fun ago(days: Int, h: Int = 10) = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -days); set(Calendar.HOUR_OF_DAY, h) }.timeInMillis
    private fun opts(visits: List<Departure.Visit> = emptyList(), at: Departure.Spot? = home, h: Departure.Spot? = home, saved: List<Departure.Spot> = listOf(papas, suegra)) =
        Departure.options(h, saved, visits, at?.lat, at?.lng, cal)

    @Test fun enLaCasa_ofreceLosDemas_noLaCasa() {
        assertEquals(listOf("Mis papás", "Mi suegra"), opts().map { it.spot.name }); assertTrue(opts().none { it.home })
    }

    @Test fun dondeLaSuegra_ofreceLaCasaDePrimera_yNoElMismoSitio() {
        val o = opts(at = suegra)
        assertTrue(o.first().home); assertEquals(listOf("Casa", "Mis papás"), o.map { it.spot.name })
    }

    @Test fun losDomingosDondeLaSuegra_ellaSalePrimera() {
        val v = (1..4).map { Departure.Visit(suegra, ago(it * 7)) } + listOf(1, 3, 5, 9).map { Departure.Visit(papas, ago(it, 18)) }
        assertEquals("Mi suegra", opts(v).first().spot.name)
    }

    @Test fun sitioSinGuardar_apareceDesdeLaSegundaVez() {
        val gym = Departure.Spot("Gimnasio", "", 4.5420, -75.6700)
        assertFalse(opts(listOf(Departure.Visit(gym, ago(1)))).any { it.spot.name == "Gimnasio" })
        assertTrue(opts(listOf(Departure.Visit(gym, ago(1)), Departure.Visit(gym, ago(4)))).any { it.spot.name == "Gimnasio" })
    }

    @Test fun sinNadaGuardado_noMuestraTarjeta() = assertTrue(opts(h = null, saved = emptyList()).isEmpty())

    @Test fun nuncaMasDeTres_niRepetidos() {
        val many = (1..8).map { Departure.Spot("L$it", "", 4.60 + it * 0.01, -75.60) } + papas.copy(name = "Papás otra vez")
        val o = opts(saved = many + papas, at = suegra); assertEquals(3, o.size)
        assertEquals(o.size, o.map { it.spot.name }.toSet().size)
    }

    @Test fun laMemoria_guardaYNoCuentaDoble() {
        val c = ApplicationProvider.getApplicationContext<Application>()
        Departure.record(c, suegra, t0); Departure.record(c, suegra, t0 + 10 * min); Departure.record(c, suegra, t0 + 24 * hour)
        assertEquals(2, Departure.visits(c).size)
        Departure.record(c, papas, 1_000L); assertEquals("Guardó con el reloj malo", 2, Departure.visits(c).size)
        var l = emptyList<Departure.Visit>(); for (i in 0..500) l = Departure.add(l, Departure.Visit(suegra, i * 4 * hour)); assertTrue(l.size <= 200)
    }

    @Test fun conTusFavoritosDeVerdad_yLaOrdenDeVoz() {
        val c = ApplicationProvider.getApplicationContext<Application>()
        Favorites.save(c, Favorites.Kind.HOME, LatLng(home.lat, home.lng), ""); Favorites.saveCustom(c, "Mis papás", LatLng(papas.lat, papas.lng), ""); Favorites.saveCustom(c, "Mi suegra", LatLng(suegra.lat, suegra.lng), "")
        assertEquals(listOf("Casa", "Mis papás"), Departure.options(c, suegra.lat, suegra.lng, cal).map { it.spot.name })
        assertEquals("Mi suegra", Favorites.findCustom(c, "donde mi suegra")?.name)
        assertEquals("Mis papás", Favorites.findCustom(c, "la casa de mis papás")?.name)
    }

    // ---- El video ----

    @Test fun elVideoVieneYEsLiviano() {
        val dir = listOf(java.io.File("src/main/res/raw"), java.io.File("app/src/main/res/raw")).first { it.exists() }
        val b = java.io.File(dir, "intro_neon.mp4").readBytes()
        assertEquals("ftyp", String(b, 4, 4)); assertTrue("Pesa ${b.size / 1024} KB", b.size < 1_500_000)
        assertTrue("Trae sonido: taparía tu música", !String(b, Charsets.ISO_8859_1).contains("soun"))
    }
}
