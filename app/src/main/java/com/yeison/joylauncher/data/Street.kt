package com.yeison.joylauncher.data

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Nombre de la calle por la que vas (geocodificación inversa del sistema). */
object Street {
    suspend fun nameAt(context: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        runCatching {
            @Suppress("DEPRECATION")
            val list = Geocoder(context, Locale("es", "CO")).getFromLocation(lat, lon, 1)
            val a = list?.firstOrNull() ?: return@runCatching null
            a.thoroughfare ?: a.subLocality ?: a.locality
        }.getOrNull()
    }

    fun direction(bearing: Float): String {
        val dirs = listOf("norte", "nororiente", "oriente", "suroriente", "sur", "suroccidente", "occidente", "noroccidente")
        val i = (((bearing % 360) + 360) % 360 / 45f + 0.5f).toInt() % 8
        return "hacia el ${dirs[i]}"
    }
}
