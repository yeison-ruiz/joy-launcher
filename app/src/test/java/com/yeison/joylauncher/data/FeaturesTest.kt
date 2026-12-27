package com.yeison.joylauncher.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lo nuevo va prendido, pero un error nunca puede dejarlo sin mapa. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = Application::class)
class FeaturesTest {
    @Test fun prendido_siSeCaeAbreSinLoNuevo_yLaSiguienteVersionLoIntentaOtraVez() {
        val c = ApplicationProvider.getApplicationContext<Application>()
        Features.start(c, 128); assertTrue(Features.LIGHTS && Features.ROAD_ALERTS && Features.REST && Features.TOWNS)
        Features.crashed(c, 128); Features.start(c, 128)
        assertFalse(Features.LIGHTS || Features.ROAD_ALERTS || Features.REST || Features.TOWNS)
        Features.start(c, 129); assertTrue(Features.LIGHTS && Features.TOWNS)
    }
}
