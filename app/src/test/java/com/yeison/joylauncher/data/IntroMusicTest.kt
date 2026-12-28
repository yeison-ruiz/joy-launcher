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
import com.yeison.joylauncher.ui.cardAlpha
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
        Spotify.library.keep("joy:liked", Spotify.Songs(listOf(Spotify.SpTrack("a", "b", "c", null)), null, 1)); Spotify.disconnect(c); assertFalse(Spotify.connected.value); assertNull(Spotify.library.songs("joy:liked"))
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

    // ---- Las canciones de cada playlist ----

    private fun page(from: Int, n: Int, total: Int, key: String) = """{"total":$total,"items":[""" + (from until from + n).joinToString(",") { """{"$key":{"name":"C$it","uri":"spotify:track:$it","artists":[{"name":"A"}]}}""" } + "]}"

    @Test fun playlistLarga_seTraePorPedazos_sinPerderNiRepetir() {
        var s = Spotify.merge(null, page(0, 50, 120, "item"), 0, 50, null); assertEquals(50, s.next)
        s = Spotify.merge(s, page(50, 50, 120, "track"), 50, 50, null); assertEquals(100, s.next)   // el nombre viejo también sirve
        s = Spotify.merge(s, page(100, 20, 120, "item"), 100, 50, null)
        assertNull("Siguió pidiendo", s.next); assertEquals(120, s.list.size); assertEquals(120, s.total); assertEquals("C119", s.list.last().name)
    }

    @Test fun pedazoVacio_noSeQuedaPidiendoParaSiempre() = assertNull(Spotify.merge(null, """{"total":80,"items":[]}""", 0, 50, null).next)

    @Test fun cancionesDeAlbum_usanLaCaratulaDelAlbum() =
        assertEquals("foto", Spotify.merge(null, """{"total":1,"items":[{"name":"X","uri":"spotify:track:1","artists":[{"name":"A"}]}]}""", 0, 50, "foto").list.single().image)

    @Test fun buscar_traeCancionesAlbumesYPlaylists_yAguantaHuecos() {
        val r = Spotify.parseResults("""{"tracks":{"items":[{"name":"S","uri":"spotify:track:1"}]},"albums":{"items":[{"name":"Al","uri":"spotify:album:9","artists":[{"name":"Grupo"}]}]},"playlists":{"items":[null,{"name":"Pl","uri":"spotify:playlist:7"}]}}""")
        assertEquals(1, r.songs.size); assertEquals(listOf("Al", "Pl"), r.sources.map { it.name }); assertEquals("Álbum · Grupo", r.sources[0].detail); assertEquals("7", r.sources[1].id)
    }

    @Test fun loGuardado_seRefrescaAlRato() {
        val l = Spotify.Library(); l.keep("u", Spotify.Songs(emptyList(), null, 0), 1000)
        assertTrue(l.songs("u", 60_000) != null); assertNull(l.songs("u", 1000 + 16 * 60_000L))
        repeat(20) { l.keep("p$it", Spotify.Songs(emptyList(), null, 0), 1000) }; assertNull("Llena la memoria", l.songs("p0", 1000))
    }

    @Test fun lasTarjetasSeDesvanecenAlSalir() { assertEquals(1f, cardAlpha(0.7f), 0f); assertTrue(cardAlpha(0.98f) < 0.35f); assertEquals(0f, cardAlpha(1.1f), 0f) }

    @Test fun elDifuminado_esParejo() {
        val f = com.yeison.joylauncher.ui.softFade(androidx.compose.ui.graphics.Color.Black, 0.6f, 1f)
        assertEquals(1f, f.first().second.alpha, 0.01f); assertEquals(0f, f.last().second.alpha, 0.01f)
        f.toList().zipWithNext { a, b -> assertTrue(b.first > a.first && b.second.alpha <= a.second.alpha && a.second.alpha - b.second.alpha < 0.13f) }
    }
}
