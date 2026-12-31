package com.yeison.joylauncher.data

import android.app.Application
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Poner una canción, contra un Spotify de mentiras: que suene AQUÍ, y que si no suena lo diga. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SpotifyPlayTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private class Dev(val id: String, val name: String, val type: String, val here: Boolean)

    private var devices = listOf<Dev>()
    private var afterWake = listOf<Dev>()          // los que aparecen cuando se despierta Spotify
    private var playCode = 204; private var playBody = ""
    private val played = java.util.Collections.synchronizedList(ArrayList<String>()); private val paused = java.util.Collections.synchronizedList(ArrayList<String>())
    @Volatile private var now: String? = null
    @Volatile private var sound = false
    @Volatile private var woke = false
    private var lag = false          // Spotify demorado en contar qué suena

    @Before fun prende() {
        shadowOf(c.packageManager).installPackage(PackageInfo().apply { packageName = "com.spotify.music" })
        c.getSharedPreferences("spotify", 0).edit().clear().commit()
        Spotify.pace = 0.01; Spotify.ear = { sound }; woke = false; lag = false
        Spotify.fake = { method, url ->
            val p = url.substringBefore('?'); val dev = Regex("device_id=([^&]+)").find(url)?.groupValues?.get(1)
            val list = if (woke) devices + afterWake else devices
            when {
                p == "/me/player/devices" -> Spotify.Resp(200, """{"devices":[""" + list.joinToString(",") { """{"id":"${it.id}","name":"${it.name}","type":"${it.type}","is_active":false,"is_restricted":false}""" } + "]}")
                p == "/me/player/play" -> { if (playCode == 204) { played += dev!!; now = dev; sound = list.first { it.id == dev }.here }; Spotify.Resp(playCode, playBody) }
                p == "/me/player/pause" -> { paused += dev!!; now = null; Spotify.Resp(204, "") }
                p == "/me/player" && method == "GET" -> Spotify.Resp(200, if (lag) """{"is_playing":false}""" else """{"is_playing":${now != null},"device":{"id":"$now"}}""")
                else -> Spotify.Resp(204, "")
            }
        }
    }
    @After fun apaga() { Spotify.fake = null; Spotify.pace = 1.0; Spotify.ear = { false } }

    private fun play(): Boolean = runBlocking {
        val r = async(Dispatchers.IO) { Spotify.playContext(c, "spotify:playlist:1") { woke = true } }
        while (!r.isCompleted) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(5) }
        r.await()
    }

    @Test fun unSoloEquipo_suenaDeUna() {
        devices = listOf(Dev("car", "MT8163", "Tablet", true))
        assertTrue(Spotify.lastError, play()); assertEquals(listOf("car"), played)
        assertNull("Abrió Spotify sin necesidad", shadowOf(c).peekNextStartedActivity())
    }

    @Test fun celularYCarro_noSeQuedaSonandoEnElCelular_yLoRecuerda() {
        devices = listOf(Dev("cel", "Celular de Yeison", "Smartphone", false), Dev("car", "Android", "Tablet", true))
        assertTrue(play()); assertEquals("car", played.last()); assertEquals("El celular siguió sonando", listOf("cel"), paused)
        played.clear(); sound = false; now = null
        assertTrue(play()); assertEquals("Volvió a probar en el celular", listOf("car"), played)
    }

    @Test fun soloElComputador_noLaMandaAlla_despiertaElDeAqui_sinSalirseDelMapa() {
        devices = listOf(Dev("pc", "DESKTOP", "Computer", false)); afterWake = listOf(Dev("car", "Android", "Tablet", true))
        assertTrue(Spotify.lastError, play()); assertEquals(listOf("car"), played); assertEquals("Abrió otra pantalla", 0, opened())
    }

    private fun opened() = generateSequence { shadowOf(c).nextStartedActivity }.count { it.data != null }

    /** Lo que pasaba: con música ya sonando, Spotify se demoraba en confirmar, Joy creía que no y abría Spotify en cada canción. */
    @Test fun cambiarDeCancion_noAbreSpotify() {
        devices = listOf(Dev("car", "Android", "Tablet", true)); assertTrue(play()); assertEquals(0, opened())
        lag = true
        repeat(5) { assertTrue(Spotify.trace, play()) }
        assertEquals("Se salió del mapa", 0, opened()); assertEquals(6, played.size)
    }

    @Test fun conMusicaSonando_siSeVaParaOtroEquipo_seDaCuenta() {
        sound = true; devices = listOf(Dev("cel", "Celular de Yeison", "Smartphone", false), Dev("car", "Android", "Tablet", true))
        assertTrue(Spotify.trace, play()); assertEquals("car", played.last()); assertEquals(listOf("cel"), paused)
    }

    @Test fun siNoSuena_loDice_conElDetalle() {
        assertFalse(play()); assertTrue(Spotify.lastError!!, "dormido" in Spotify.lastError!!); assertTrue(Spotify.trace, "despertando" in Spotify.trace)
        assertEquals("Te sacó del mapa", 0, opened())
    }

    @Test fun sinPremium_noDaVueltas() {
        devices = listOf(Dev("car", "MT8163", "Tablet", true)); playCode = 403; playBody = """{"error":{"message":"Player command failed: Premium required"}}"""
        assertFalse(play()); assertTrue("Premium" in Spotify.lastError!!); assertNull(shadowOf(c).peekNextStartedActivity())
    }

    @Test fun sinSpotifyInstalado_loPide() { shadowOf(c.packageManager).removePackage("com.spotify.music"); assertFalse(play()); assertTrue("Instala" in Spotify.lastError!!) }

    @Test fun elOrden_primeroElComprobado_nuncaUnParlante() {
        fun d(id: String, n: String, t: String, a: Boolean = false) = Spotify.Device(id, n, t, a)
        val l = listOf(d("tv", "Sala", "TV", true), d("a", "Otro", "Smartphone", true), d("b", "joy", "Tablet"), d("e", "Eco", "Speaker"), d("s", "x", "Tablet"))
        assertEquals(listOf("s", "b", "a"), Spotify.order(l, setOf("joy"), "s").map { it.id })
    }

    /** Al prender el carro salía "Unable to resolve host" y tocaba darle a "Intentar otra vez". */
    @Test fun sinInternet_seDiceClaroYNoSeDesconecta() {
        for (e in listOf(java.net.UnknownHostException("Unable to resolve host"), java.net.SocketTimeoutException("timeout"), java.net.ConnectException("refused"), javax.net.ssl.SSLException("reset"))) {
            assertEquals(Spotify.OFFLINE, Spotify.say(e)); assertFalse(Spotify.expired(Spotify.say(e)))
        }
        assertNotEquals(Spotify.OFFLINE, Spotify.say(org.json.JSONException("raro")))
    }

    @Test fun lasPlaylistsSeGuardanParaLaProximaPrendida() {
        assertTrue(Spotify.savedPlaylists(c).isEmpty())
        val l = listOf(Spotify.SpPlaylist("Salsa de la buena ñ", "spotify:playlist:1", "https://i/1", 40), Spotify.SpPlaylist("Sin carátula", "spotify:playlist:2", null, 0))
        Spotify.keepPlaylists(c, l); Spotify.library.clear()
        assertEquals(l, Spotify.savedPlaylists(c))
        Spotify.disconnect(c); assertTrue(Spotify.savedPlaylists(c).isEmpty())
        c.getSharedPreferences("spotify", 0).edit().putString("playlists", "dañado").commit(); assertTrue(Spotify.savedPlaylists(c).isEmpty())
    }
}
