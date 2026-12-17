package com.yeison.joylauncher.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.core.graphics.drawable.toBitmap

data class AppInfo(val label: String, val packageName: String, val icon: Bitmap)

object Apps {
    const val WAZE = "com.waze"
    const val GMAPS = "com.google.android.apps.maps"
    const val SPOTIFY = "com.spotify.music"
    const val YT_MUSIC = "com.google.android.apps.youtube.music"

    fun loadAll(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                AppInfo(
                    label = it.loadLabel(pm).toString(),
                    packageName = it.activityInfo.packageName,
                    icon = it.loadIcon(pm).toBitmap(96, 96),
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun isInstalled(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    fun launch(context: Context, pkg: String) {
        val i = context.packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        } else {
            openStore(context, pkg)
        }
    }

    /** Abre Waze listo para escribir el destino. */
    fun openWaze(context: Context) {
        try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul"))
            i.setPackage(WAZE)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        } catch (_: ActivityNotFoundException) {
            launch(context, WAZE)
        }
    }

    const val GEMINI = "com.google.android.apps.bard"

    /** Abre Gemini flotante (asistente del sistema); si no se puede, la app de Gemini. */
    fun openGemini(context: Context) {
        // Primero el asistente flotante (Gemini encima del mapa), luego la app completa
        val tries = listOf(
            { Intent("android.intent.action.VOICE_ASSIST") },
            { Intent(Intent.ACTION_VOICE_COMMAND) },
            { Intent("android.intent.action.ASSIST") },
            { context.packageManager.getLaunchIntentForPackage(GEMINI) },
        )
        for (t in tries) {
            val i = t() ?: continue
            try {
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
            } catch (_: Exception) { }
        }
        openStore(context, GEMINI)
    }

    fun openDialer(context: Context) {
        try {
            context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No hay app de teléfono", Toast.LENGTH_SHORT).show()
        }
    }

    fun label(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("Música")

    fun openStore(context: Context, pkg: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No está instalada", Toast.LENGTH_SHORT).show()
        }
    }
}
