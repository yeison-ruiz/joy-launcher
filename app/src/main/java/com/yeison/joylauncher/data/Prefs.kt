package com.yeison.joylauncher.data

import android.content.Context

/** Preferencias guardadas: apps de la barra y voz elegida. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("joy", Context.MODE_PRIVATE)

    var railApps: List<String>
        get() = (sp.getString("rail_apps", null) ?: DEFAULT_RAIL).split(",").filter { it.isNotBlank() }
        set(v) { sp.edit().putString("rail_apps", v.joinToString(",")).commit() }

    /** Ya se aplicó el modo liviano una vez (para no volver a apagar "Oye Joy" si lo prendes). */
    var liteApplied: Boolean
        get() = sp.getBoolean("lite_applied", false)
        set(v) { sp.edit().putBoolean("lite_applied", v).commit() }

    var wakeOn: Boolean
        get() = sp.getBoolean("wake_on", true)
        set(v) { sp.edit().putBoolean("wake_on", v).commit() }

    /** Sensibilidad de "Oye Joy": 0 normal, 1 alta, 2 máxima. */
    var wakeSens: Int
        get() = sp.getInt("wake_sens", 1)
        set(v) { sp.edit().putInt("wake_sens", v).commit() }

    /** false = multimedia (suena en todas las pantallas), true = canal de navegación. */
    var voiceNavChannel: Boolean
        get() = sp.getBoolean("voice_nav_channel", false)
        set(v) { sp.edit().putBoolean("voice_nav_channel", v).commit() }

    /** Edificios en 3D sobre el mapa (lo más bonito, pero lo más pesado para la pantalla). */
    var buildings3D: Boolean
        get() = sp.getBoolean("buildings_3d_v2", false)
        set(v) { sp.edit().putBoolean("buildings_3d_v2", v).commit() }

    /** Entrada de micrófono escogida en la prueba (-1 = automático). */
    var micSource: Int
        get() = sp.getInt("mic_source", -1)
        set(v) { sp.edit().putInt("mic_source", v).commit() }

    /** true si el reconocimiento de Google no oye bien en este equipo: se usa el reconocedor propio. */
    var offlineCommands: Boolean
        get() = sp.getBoolean("offline_commands", false)
        set(v) { sp.edit().putBoolean("offline_commands", v).commit() }

    /** Zoom del mapa en 3D que escogiste con los dedos. */
    var mapZoom: Float
        get() = sp.getFloat("map_zoom", 18.6f)
        set(v) { sp.edit().putFloat("map_zoom", v).commit() }

    /** Lo mismo para el mapa libre, que muestra las calles a otra escala. */
    var freeZoom: Float
        get() = sp.getFloat("free_zoom", 18f)
        set(v) { sp.edit().putFloat("free_zoom", v).commit() }

    /** Dónde estabas la última vez (para abrir el mapa ahí). */
    var spot: String?
        get() = sp.getString("last_spot", null)
        set(v) { sp.edit().putString("last_spot", v).commit() }

    /** Capa de tráfico de Google en todas las calles (el verde). Por defecto solo se ve sobre tu ruta. */
    var trafficAll: Boolean
        get() = sp.getBoolean("traffic_all", false)
        set(v) { sp.edit().putBoolean("traffic_all", v).commit() }

    /** Tráfico en todas las calles con el mapa anterior (colores propios, por defecto encendido). */
    /** Edificios 3D con el mapa anterior (se ven bien iluminados, por defecto encendidos). */
    var buildingsMb: Boolean
        get() = sp.getBoolean("buildings_mb", true)
        set(v) { sp.edit().putBoolean("buildings_mb", v).commit() }

    var trafficMb: Boolean
        get() = sp.getBoolean("traffic_mb", true)
        set(v) { sp.edit().putBoolean("traffic_mb", v).commit() }

    /** Giro del carro 3D (grados) por si el modelo queda mirando para otro lado. */
    var carRotation: Float
        get() = sp.getFloat("car_rot", 180f)
        set(v) { sp.edit().putFloat("car_rot", v).commit() }

    /** Versión en la que el carrito 3D puso lento el mapa y quedó la flecha (al actualizar se vuelve a probar). */
    var arrowForVersion: Int
        get() = sp.getInt("arrow_for_version", 0)
        set(v) { sp.edit().putInt("arrow_for_version", v).commit() }

    /** Versión en la que el suavizado de bordes puso lento el mapa: ahí se usa sin él. */
    var roughForVersion: Int
        get() = sp.getInt("rough_for_version", 0)
        set(v) { sp.edit().putInt("rough_for_version", v).commit() }

    /** Tamaño del carro 3D. */
    var carScale: Float
        get() = sp.getFloat("car_scale", 18f)
        set(v) { sp.edit().putFloat("car_scale", v).commit() }

    /** Lugares favoritos: "lat,lng|dirección" o null. */
    var favHome: String?
        get() = sp.getString("fav_home", null)
        set(v) { sp.edit().putString("fav_home", v).commit() }

    var favWork: String?
        get() = sp.getString("fav_work", null)
        set(v) { sp.edit().putString("fav_work", v).commit() }

    /** Aviso cuando vas por encima del límite de velocidad. */
    var speedAlert: Boolean
        get() = sp.getBoolean("speed_alert", true)
        set(v) { sp.edit().putBoolean("speed_alert", v).commit() }

    /** Leer en voz alta los mensajes de WhatsApp/Telegram que lleguen. */
    var readMessages: Boolean
        get() = sp.getBoolean("read_messages", true)
        set(v) { sp.edit().putBoolean("read_messages", v).commit() }

    /** Última vez que se buscó actualización (ms). */
    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0L)
        set(v) { sp.edit().putLong("last_update_check", v).commit() }

    /** "auto" (día de 6 a. m. a 6 p. m., noche el resto), "day" o "night". */
    var mapTheme: String
        get() = sp.getString("map_theme", "auto") ?: "auto"
        set(v) { sp.edit().putString("map_theme", v).commit() }

    /** Modo rápido: apaga lo que obliga al mapa a redibujarse sin parar (para pantallas de poca memoria). */
    var fastMode: Boolean
        get() = sp.getBoolean("fast_mode", true)
        set(v) { sp.edit().putBoolean("fast_mode", v).commit() }
    var fastApplied: Boolean
        get() = sp.getBoolean("fast_applied", false)
        set(v) { sp.edit().putBoolean("fast_applied", v).commit() }

    /** Color de la línea de la ruta: blue, violet, green, sky. */
    var routeColor: String
        get() = sp.getString("route_color3", "ice") ?: "ice"
        set(v) { sp.edit().putString("route_color3", v).commit() }

    /** La voz natural (la 7), que se baja una vez. false = la de antes. */
    var naturalVoice: Boolean
        get() = sp.getBoolean("natural_voice", true)
        set(v) = sp.edit().putBoolean("natural_voice", v).apply()
    var voiceName: String?
        get() = sp.getString("voice_name", null)
        set(v) { sp.edit().putString("voice_name", v).commit() }

    companion object {
        fun listen(c: Context, onChange: () -> Unit): android.content.SharedPreferences.OnSharedPreferenceChangeListener {
            val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
            c.getSharedPreferences("joy", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(l)
            return l
        }
        fun unlisten(c: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener) {
            c.getSharedPreferences("joy", Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(l)
        }
        const val MAX_RAIL = 3
        const val CHROME = "com.android.chrome"
        private const val DEFAULT_RAIL = CHROME
    }
}
