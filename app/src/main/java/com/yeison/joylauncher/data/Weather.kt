package com.yeison.joylauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class Weather(val tempC: Int, val code: Int, val isDay: Boolean) {
    val label: String
        get() = when (code) {
            0 -> "Despejado"
            1, 2 -> "Parcial nublado"
            3 -> "Nublado"
            45, 48 -> "Neblina"
            51, 53, 55, 56, 57 -> "Llovizna"
            61, 63, 66, 80, 81 -> "Lluvia"
            65, 67, 82 -> "Lluvia fuerte"
            95, 96, 99 -> "Tormenta"
            else -> "—"
        }
}

/** Clima gratis con Open-Meteo (no necesita API key). */
object WeatherApi {
    suspend fun fetch(lat: Double, lon: Double): Weather? = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(
                String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,is_day",
                    lat, lon
                )
            )
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val cur = JSONObject(body).getJSONObject("current")
            Weather(
                tempC = Math.round(cur.getDouble("temperature_2m")).toInt(),
                code = cur.getInt("weather_code"),
                isDay = cur.optInt("is_day", 1) == 1,
            )
        }.getOrNull()
    }
}
