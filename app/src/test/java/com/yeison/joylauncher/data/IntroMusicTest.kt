package com.yeison.joylauncher.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** La intro con dos botones y la música al lado del mapa. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class IntroMusicTest {
    // ---- Intro ----
    @Test fun siArrancasSinTocarNada_quedaElMapa() {
        val i = IntroRule(); repeat(10) { assertNull(i.second(0, false)) }
        assertNull(i.second(14, false)); assertNull(i.second(15, false)); assertEquals(IntroRule.Why.DRIVING, i.second(16, false))
    }
    @Test fun unBrincoDelGps_noLaQuita() { val i = IntroRule(); repeat(20) { assertNull(i.second(if (it % 3 == 0) 0 else 25, true)) } }
    @Test fun quieta_seVaAlMinuto_peroNoMientrasTeEscucha() {
        val i = IntroRule(); repeat(200) { assertNull(i.second(0, true)) }
        repeat(IntroRule.IDLE_S - 1) { assertNull(i.second(0, false)) }; assertEquals(IntroRule.Why.IDLE, i.second(0, false))
    }
    @Test fun diceTusLugares() {
        assertEquals("Casa, Mis papás, Mi suegra", IntroRule.places(listOf("Casa", "Mis papás", "Mi suegra")))
        assertEquals("Casa, Mis papás y 3 más", IntroRule.places(listOf("Casa", "Mis papás", "a", "b", "c"))); assertTrue(IntroRule.places(emptyList()).isNotBlank())
    }

    // ---- Lo que le dices ----
    @Test fun pedirMusica_laAbre() {
        for (t in listOf("música", "quiero escuchar música", "escuchar música", "pon música", "Abre la música", "mis playlists", "quiero música", "ponme mi música"))
            assertEquals("Con \"$t\"", Command.OpenMusic, CommandParser.parse(t))
    }
    @Test fun lasDemasOrdenesSiguenIgual() {
        assertEquals(Command.PlaySearch("vivir mi vida"), CommandParser.parse("pon vivir mi vida")); assertEquals(Command.PlayPlaylist("salsa"), CommandParser.parse("pon mi playlist de salsa"))
        assertEquals(Command.Pause, CommandParser.parse("pausa")); assertEquals(Command.Next, CommandParser.parse("siguiente")); assertEquals(Command.Play, CommandParser.parse("sigue"))
        assertEquals(Command.Pause, CommandParser.parse("para la música")); assertEquals(Command.Home, CommandParser.parse("mapa"))
        assertTrue(CommandParser.parse("quiero escuchar a los rolling stones") is Command.PlaySearch); assertTrue(CommandParser.parse("llévame a la casa") is Command.GoFavorite)
    }

    // ---- Spotify ----
    private fun track(n: String, id: String) = """{"name":"$n","uri":"spotify:track:$id","artists":[{"name":"Grupo"}],"album":{"images":[{"url":"g"},{"url":"m"},{"url":"p"}]}}"""

    @Test fun leeLasCanciones_vengaComoVenga() {
        val l = Spotify.parseTracks(JSONArray("""[{"track":${track("Una", "1")}},{"item":${track("Dos", "2")}},${track("Tres", "3")},{"track":null},null,{"track":{"name":"","uri":"spotify:track:4"}},{"track":{"name":"Local","uri":"spotify:local:x"}}]"""))
        assertEquals(listOf("Una", "Dos", "Tres"), l.map { it.name }); assertEquals("Grupo", l[0].artist); assertEquals("m", l[0].image)
        assertTrue(Spotify.parseTracks(null).isEmpty())
    }
    @Test fun leeLasPlaylists_conElFormatoViejoYElNuevo() {
        val l = Spotify.parsePlaylists("""{"items":[{"name":"Vieja","uri":"spotify:playlist:1","images":[{"url":"a"}],"tracks":{"total":12}},{"name":"Nueva","uri":"spotify:playlist:2","images":null,"items":{"total":7}},null,{"name":"Sin dirección"}]}""")
        assertEquals(listOf(12, 7), l.map { it.count }); assertEquals("a", l[0].image); assertNull(l[1].image)
        assertTrue(Spotify.parsePlaylists("{}").isEmpty())
    }
    @Test fun explicaLosErrores() {
        assertTrue("Premium" in Spotify.explain(403, """{"error":{"status":403,"message":"Player command failed: Premium required"}}"""))
        assertTrue("User Management" in Spotify.explain(403, """{"error":{"message":"User not registered in the Developer Dashboard"}}"""))
        assertTrue("vuelve a conect" in Spotify.explain(401, "")); assertTrue(Spotify.explain(502, "<html>").isNotBlank())
    }
    @Test fun siYaHabiasEntrado_sigueConectado() {
        val c = ApplicationProvider.getApplicationContext<Application>(); val sp = c.getSharedPreferences("spotify", Context.MODE_PRIVATE)
        sp.edit().clear().commit(); Spotify.init(c); assertFalse(Spotify.connected.value)
        sp.edit().putString("refresh", "x").commit(); Spotify.init(c); assertTrue("Pidió entrar otra vez", Spotify.connected.value)
        Spotify.library.liked = listOf(Spotify.SpTrack("a", "b", "c", null)); Spotify.disconnect(c); assertFalse(Spotify.connected.value); assertNull(Spotify.library.liked)
    }

    @Test fun conexionVencida_seNota_peroSinInternetNo() {
        assertTrue(Spotify.expired("Spotify 400: {\"error\":\"invalid_grant\",\"error_description\":\"Refresh token revoked\"}"))
        assertFalse(Spotify.expired("Unable to resolve host accounts.spotify.com")); assertFalse(Spotify.expired("Spotify 503: ")); assertFalse(Spotify.expired(null))
    }

    @Test fun loQueSuena_segunTuCuenta() {
        val n = Spotify.parseNow("""{"is_playing":true,"progress_ms":50000,"item":{"name":"Una","duration_ms":200000,"artists":[{"name":"Alguien"}],"album":{"images":[{"url":"a"},{"url":"b"}]}}}""")!!
        assertEquals(Spotify.Now("Una", "Alguien", "b", true, 0.25f), n)
        assertNull("Un anuncio no trae canción", Spotify.parseNow("""{"is_playing":true,"item":null}"""))
        assertNull(Spotify.parseNow("""{"is_playing":false,"item":{"name":"Sin fotos","album":{"images":[]}}}""")!!.image?.ifBlank { null })
    }

    @Test fun elErrorDeSpotifySeMuestraTalCual() {
        assertTrue("Premium" in Spotify.explain(403, "")); assertTrue("dueño raro" in Spotify.explain(403, """{"error":{"message":"dueño raro"}}"""))
    }
}
