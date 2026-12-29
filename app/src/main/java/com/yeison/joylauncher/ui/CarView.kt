package com.yeison.joylauncher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import android.view.View
import com.yeison.joylauncher.R
import com.yeison.joylauncher.data.CarFrames
import com.yeison.joylauncher.data.Wave

/**
 * Tu carro encima del mapa: el sedán blanco, la ondita, las farolas y la luz de freno.
 * Va en una capa propia, así moverlo o animar la onda no obliga a dibujar el mapa otra vez.
 */
class CarView(ctx: Context) : View(ctx) {
    private var px = 0f
    private var py = 0f
    private var heading = 0.0
    private var bearing = 0.0
    private var flat = false
    private var unit = 1f            // 1 = pantalla de 600 de alto con el carro en tamaño normal
    private var shown = false
    /** Farolas y freno, de 0 a 1. */
    var lamps = 0f
    var brake = 0f
    var dark = true
    var creditsLeft = 20f

    private val soft = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val wave = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f * resources.displayMetrics.density }
    private val box = RectF()
    private val photos = LruCache<String, Bitmap>(14)
    private val lampPic by lazy { BitmapFactory.decodeResource(resources, R.drawable.luz_farolas) }
    private val brakePic by lazy { BitmapFactory.decodeResource(resources, R.drawable.luz_freno) }

    init { isClickable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun place(x: Float, y: Float, heading: Double, bearing: Double, flat: Boolean, unit: Float) {
        px = x; py = y; this.heading = heading; this.bearing = bearing; this.flat = flat; this.unit = unit; shown = true
        invalidate()
    }

    private fun photo(name: String): Bitmap? = photos.get(name) ?: runCatching {
        context.assets.open("mapa/carro/$name.webp").use { BitmapFactory.decodeStream(it) }
    }.getOrNull()?.also { photos.put(name, it) }

    private fun square(c: Canvas, b: Bitmap, side: Float, alpha: Float) {
        box.set(-side / 2, -side / 2, side / 2, side / 2); soft.alpha = (alpha * 255).toInt().coerceIn(0, 255); c.drawBitmap(b, null, box, soft)
    }

    override fun onDraw(c: Canvas) {
        if (shown) {
            val lie = if (flat) 1f else TILT      // lo que va pintado en el piso se ve acostado
            val rel = (heading - bearing).toFloat()
            val w = Wave.at(android.os.SystemClock.uptimeMillis())
            c.save(); c.translate(px, py); c.scale(1f, lie)
            if (w.alpha > 0) { wave.color = Color.argb((w.alpha * 255).toInt(), 79, 155, 255); c.drawCircle(0f, 0f, (w.radiusDp * unit).toFloat(), wave) }
            if (lamps > 0f || brake > 0f) {
                c.rotate(rel)
                if (lamps > 0f) square(c, lampPic, LIGHT * unit, lamps)
                if (brake > 0f) square(c, brakePic, LIGHT * unit, brake)
            }
            c.restore()
            val (name, rest) = if (flat) "plano" to rel else CarFrames.pick(heading, bearing)
            photo(name)?.let { c.save(); c.translate(px, py); c.rotate(rest); square(c, it, PHOTO * unit, 1f); c.restore() }
        }
        // Créditos del mapa: son obligatorios
        text.color = if (dark) 0x99FFFFFF.toInt() else 0x991F2533.toInt()
        c.drawText(com.yeison.joylauncher.data.FreeMap.CREDITS, creditsLeft, height - CREDITS_UP * resources.displayMetrics.density, text)
    }

    companion object {
        const val TILT = 0.56f                 // coseno de 56 grados: la inclinación del mapa
        private const val PHOTO = 104f         // la foto trae 6,4 m; el carro queda de unos 38 de ancho
        private const val LIGHT = 320f
        private const val CREDITS_UP = 6f
    }
}
