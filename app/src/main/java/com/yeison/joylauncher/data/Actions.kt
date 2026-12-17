package com.yeison.joylauncher.data

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import java.text.Normalizer

/** Acciones del asistente que funcionan sin permisos especiales. */
object Actions {

    /** Manda una tecla multimedia (como los botones del timón) a la app de música activa. */
    fun mediaKey(context: Context, keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, keyCode, 0))
    }

    /** Le pide a Spotify (o la app de música) que busque y reproduzca. */
    fun playFromSearch(context: Context, query: String): Boolean {
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        for (pkg in listOf(Apps.SPOTIFY, Apps.YT_MUSIC, null)) {
            val intent = Intent(i).apply { if (pkg != null) setPackage(pkg) }
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }

    fun norm(s: String) = Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9 ]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun lev(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        return d[a.length][b.length]
    }

    /** Encuentra la app aunque el nombre llegue medio mal escuchado. */
    fun findApp(apps: List<AppInfo>, spoken: String): AppInfo? {
        val q = norm(spoken).removePrefix("el ").removePrefix("la ").removePrefix("google ").trim()
        if (q.isBlank()) return null
        val scored = apps.map { app ->
            val label = norm(app.label)
            val words = label.split(" ") + label.replace(" ", "")
            val score = when {
                label == q -> 0
                label.startsWith(q) || q.startsWith(label) -> 1
                label.contains(q) || q.contains(label) -> 2
                else -> 3 + words.minOf { lev(it, q) }
            }
            app to score
        }.sortedBy { it.second }
        val best = scored.firstOrNull() ?: return null
        val allowed = 3 + maxOf(1, q.length / 3)
        return if (best.second <= allowed) best.first else null
    }
}
