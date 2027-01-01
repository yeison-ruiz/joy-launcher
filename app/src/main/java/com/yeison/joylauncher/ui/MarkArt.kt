package com.yeison.joylauncher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Los iconos de la vía, dibujados a mano para que se lean chiquitos y en movimiento. */
object MarkArt {
    private fun fill(c: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.toInt() }
    private fun line(c: Long, w: Float) = fill(c).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private fun pic(d: Float, w: Int, h: Int, draw: Canvas.() -> Unit): Bitmap { val b = Bitmap.createBitmap((w * d).toInt(), (h * d).toInt(), Bitmap.Config.ARGB_8888); Canvas(b).apply { scale(d, d); draw() }; return b }

    fun all(d: Float): Map<String, Bitmap> = mapOf("via-s" to light(d), "via-r" to sign(d) { hump() }, "via-b" to sign(d) { dip() }, "via-c" to camera(d))

    /** Semáforo: caja oscura con las tres luces encendidas, porque no se sabe cuál está puesta. */
    private fun light(d: Float) = pic(d, 20, 40) {
        drawRoundRect(RectF(8.6f, 30f, 11.4f, 40f), 1f, 1f, fill(0xFF10131C))
        drawRoundRect(RectF(1f, 1f, 19f, 34f), 6f, 6f, fill(0xFFF4F1EA)); drawRoundRect(RectF(2.4f, 2.4f, 17.6f, 32.6f), 4.8f, 4.8f, fill(0xFF14171F))
        drawCircle(10f, 8.4f, 3.9f, fill(0xFFE5483C)); drawCircle(10f, 17.5f, 3.9f, fill(0xFFF2B531)); drawCircle(10f, 26.6f, 3.9f, fill(0xFF3FA95B))
    }
    /** El rombo amarillo de las señales preventivas colombianas. */
    private fun sign(d: Float, inside: Canvas.() -> Unit) = pic(d, 32, 34) {
        fun diamond(r: Float) = Path().apply { moveTo(16f, 16f - r); lineTo(16f + r, 16f); lineTo(16f, 16f + r); lineTo(16f - r, 16f); close() }
        drawPath(diamond(14f), line(0xFF14171F, 2.6f)); drawPath(diamond(14f), fill(0xFFF5B920)); inside()
    }
    private fun Canvas.hump() = drawPath(Path().apply { moveTo(7.5f, 19.5f); lineTo(10f, 19.5f); cubicTo(12f, 19.5f, 12.4f, 12.8f, 16f, 12.8f); cubicTo(19.6f, 12.8f, 20f, 19.5f, 22f, 19.5f); lineTo(24.5f, 19.5f); close() }, fill(0xFF14171F))
    private fun Canvas.dip() = drawPath(Path().apply { moveTo(7.5f, 13.6f); lineTo(10f, 13.6f); cubicTo(12.4f, 13.6f, 12.6f, 19.6f, 16f, 19.6f); cubicTo(19.4f, 19.6f, 19.6f, 13.6f, 22f, 13.6f); lineTo(24.5f, 13.6f) }, line(0xFF14171F, 2.8f))
    private fun camera(d: Float) = pic(d, 34, 42) {
        drawPath(Path().apply { moveTo(12f, 31f); lineTo(17f, 41f); lineTo(22f, 31f); close() }, fill(0xFFB3261E))
        drawRoundRect(RectF(1f, 1f, 33f, 33f), 10f, 10f, fill(0xFFB3261E)); drawRoundRect(RectF(1f, 1f, 33f, 33f), 10f, 10f, line(0xFFF4F1EA, 1.6f))
        drawRoundRect(RectF(12.5f, 9f, 19.5f, 14f), 1.6f, 1.6f, fill(0xFFFFF8EC)); drawRoundRect(RectF(7f, 11.5f, 27f, 24.5f), 3f, 3f, fill(0xFFFFF8EC))
        drawCircle(16.4f, 18f, 4.3f, fill(0xFFB3261E)); drawCircle(16.4f, 18f, 2.1f, fill(0xFFFFF8EC)); drawCircle(24f, 14.8f, 1.1f, fill(0xFFB3261E))
    }
}
