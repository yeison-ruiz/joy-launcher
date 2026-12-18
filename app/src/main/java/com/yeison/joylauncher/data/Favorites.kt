package com.yeison.joylauncher.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng

/** Casa y Trabajo: se guardan en la pantalla y se usan con "llévame a casa". */
object Favorites {
    enum class Kind(val label: String) { HOME("Casa"), WORK("Trabajo") }

    fun get(c: Context, k: Kind): Place? {
        val raw = (if (k == Kind.HOME) Prefs(c).favHome else Prefs(c).favWork) ?: return null
        val parts = raw.split("|", limit = 2)
        val ll = parts[0].split(",")
        val lat = ll.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lng = ll.getOrNull(1)?.toDoubleOrNull() ?: return null
        return Place(k.label, parts.getOrNull(1).orEmpty(), LatLng(lat, lng))
    }

    fun save(c: Context, k: Kind, latLng: LatLng, address: String) {
        val v = "${latLng.latitude},${latLng.longitude}|" + address.replace("|", " ")
        if (k == Kind.HOME) Prefs(c).favHome = v else Prefs(c).favWork = v
    }

    fun clear(c: Context, k: Kind) { if (k == Kind.HOME) Prefs(c).favHome = null else Prefs(c).favWork = null }

    /** "casa", "mi casa", "la oficina", "home", "work"… → cuál favorito es. */
    fun kindOf(text: String): Kind? {
        val t = Actions.norm(text).removePrefix("mi ").removePrefix("la ").removePrefix("el ").removePrefix("my ").trim()
        return when (t) {
            "casa", "la casa", "hogar", "home", "house", "casita" -> Kind.HOME
            "trabajo", "oficina", "chamba", "work", "office", "job", "la oficina", "el trabajo" -> Kind.WORK
            else -> null
        }
    }
}
