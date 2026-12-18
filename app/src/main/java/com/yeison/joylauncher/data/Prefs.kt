package com.yeison.joylauncher.data

import android.content.Context

/** Preferencias guardadas: apps de la barra y voz elegida. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("joy", Context.MODE_PRIVATE)

    var railApps: List<String>
        get() = (sp.getString("rail_apps", null) ?: DEFAULT_RAIL).split(",").filter { it.isNotBlank() }
        set(v) = sp.edit().putString("rail_apps", v.joinToString(",")).apply()

    var wakeOn: Boolean
        get() = sp.getBoolean("wake_on", true)
        set(v) = sp.edit().putBoolean("wake_on", v).apply()

    /** Sensibilidad de "Oye Joy": 0 normal, 1 alta, 2 máxima. */
    var wakeSens: Int
        get() = sp.getInt("wake_sens", 1)
        set(v) = sp.edit().putInt("wake_sens", v).apply()

    /** false = multimedia (suena en todas las pantallas), true = canal de navegación. */
    var voiceNavChannel: Boolean
        get() = sp.getBoolean("voice_nav_channel", false)
        set(v) = sp.edit().putBoolean("voice_nav_channel", v).apply()

    /** Edificios en 3D sobre el mapa (lo más bonito, pero lo más pesado para la pantalla). */
    var buildings3D: Boolean
        get() = sp.getBoolean("buildings_3d", true)
        set(v) = sp.edit().putBoolean("buildings_3d", v).apply()

    var voiceName: String?
        get() = sp.getString("voice_name", null)
        set(v) = sp.edit().putString("voice_name", v).apply()

    companion object {
        const val MAX_RAIL = 3
        const val CHROME = "com.android.chrome"
        private const val DEFAULT_RAIL = CHROME
    }
}
