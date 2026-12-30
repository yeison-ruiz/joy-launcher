package com.yeison.joylauncher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.yeison.joylauncher.R
import com.yeison.joylauncher.data.RoadSign
import org.json.JSONObject

/** Dibuja los letreros del mapa: tarjeta oscura, icono de color y una punta que señala el sitio exacto. */
class SignArt(private val ctx: Context, private val d: Float = ctx.resources.displayMetrics.density, private val open: (String) -> java.io.InputStream) {
    private val sheet by lazy { open("iconos@2x.png").use { BitmapFactory.decodeStream(it) } }
    private val where by lazy { JSONObject(open("iconos@2x.json").bufferedReader().use { it.readText() }) }
    private fun letter(w: Int) = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, if (w >= 700) R.font.outfit_700 else if (w >= 600) R.font.outfit_600 else R.font.outfit_500)!! }.getOrDefault(Typeface.DEFAULT_BOLD)
    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 14f * d; typeface = letter(600) }
    private val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9C3E6.toInt(); textSize = 12f * d; typeface = letter(500) }
    private val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF121829.toInt() }
    private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(s: RoadSign): Bitmap {
        val text = maxOf(title.measureText(s.title), detail.measureText(s.detail))
        val w = 46f * d + text + 12f * d; val h = 42f * d; val tip = 9f * d
        val b = Bitmap.createBitmap(Math.ceil(w.toDouble()).toInt(), Math.ceil((h + tip).toDouble()).toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawRoundRect(RectF(0f, 0f, w, h), 13f * d, 13f * d, card)
        c.drawPath(Path().apply { moveTo(w / 2 - 8 * d, h - 1); lineTo(w / 2 + 8 * d, h - 1); lineTo(w / 2, h + tip); close() }, card)
        where.optJSONObject(s.icon)?.let { j ->
            val x = j.getInt("x"); val y = j.getInt("y")
            c.drawBitmap(sheet, Rect(x, y, x + j.getInt("width"), y + j.getInt("height")), RectF(6 * d, 6 * d, 36 * d, 36 * d), pic)
        }
        c.drawText(s.title, 43 * d, 18.5f * d, title); c.drawText(s.detail, 43 * d, 33.5f * d, detail)
        return b
    }
}
