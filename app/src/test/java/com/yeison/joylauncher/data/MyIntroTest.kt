package com.yeison.joylauncher.data

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Tu video o foto en la intro: que lo bueno entre y que lo malo no dañe lo que ya había. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class MyIntroTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    @Before fun limpio() = MyIntro.clear(c)
    private fun photo(w: Int, h: Int) = File(c.cacheDir, "f.jpg").also { f -> f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) } }

    @Test fun sinEscogerNada_saleLaDeJoy() = assertNull(MyIntro.get(c))

    @Test fun fotoGrande_seGuardaLiviana() {
        assertTrue(MyIntro.save(c, Uri.fromFile(photo(4000, 3000))).startsWith("Listo"))
        val m = MyIntro.get(c)!!; assertEquals(MyIntro.Kind.PHOTO, m.kind)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(m.file.path, o)
        assertTrue("Quedó de ${o.outWidth}", o.outWidth in 1000..1600); assertEquals(4f / 3, o.outWidth.toFloat() / o.outHeight, 0.01f)
    }

    @Test fun fotoParada_avisa() = assertTrue("parada" in MyIntro.save(c, Uri.fromFile(photo(700, 1200))))

    @Test fun archivoDanado_noBorraLaQueTenias() {
        MyIntro.save(c, Uri.fromFile(photo(1200, 700)))
        val bad = File(c.cacheDir, "x.mp4").apply { writeText("esto no es un video") }
        assertFalse(MyIntro.save(c, Uri.fromFile(bad)).startsWith("Listo"))
        assertFalse(MyIntro.save(c, Uri.fromFile(File(c.cacheDir, "no-existe.mp4"))).startsWith("Listo"))
        assertEquals("Se perdió la que ya tenías", MyIntro.Kind.PHOTO, MyIntro.get(c)?.kind)
        MyIntro.clear(c); assertNull(MyIntro.get(c))
    }

    @Test fun videosQueLaPantallaNoMueve_seRechazanExplicando() {
        assertNull(MyIntro.problem(20_000_000, 1920, 1080)); assertNull(MyIntro.problem(20_000_000, 1080, 1920))
        assertTrue("1080p" in MyIntro.problem(20_000_000, 3840, 2160)!!); assertTrue("MB" in MyIntro.problem(200_000_000, 1920, 1080)!!); assertNotNull(MyIntro.problem(1000, 0, 0))
    }

    @Test fun laFotoSeAbreAchicada() { assertEquals(1, MyIntro.sample(1600, 900)); assertEquals(2, MyIntro.sample(4000, 3000)); assertEquals(4, MyIntro.sample(8000, 6000)) }
}
