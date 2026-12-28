package com.yeison.joylauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

/** El video o la foto que escoges para la intro. Se copia dentro de Joy: sirve aunque saques la USB, y no sale de esta pantalla. */
object MyIntro {
    enum class Kind { VIDEO, PHOTO }
    data class Mine(val kind: Kind, val file: File)

    const val MAX_MB = 80
    private const val MAX_SIDE = 1920     // más grande, la pantalla del carro no lo mueve
    private const val PHOTO_SIDE = 1600

    private fun dir(c: Context) = File(c.filesDir, "intro").apply { mkdirs() }
    private fun video(c: Context) = File(dir(c), "mia.mp4")
    private fun photo(c: Context) = File(dir(c), "mia.jpg")

    fun get(c: Context): Mine? = when {
        video(c).length() > 0 -> Mine(Kind.VIDEO, video(c))
        photo(c).length() > 0 -> Mine(Kind.PHOTO, photo(c))
        else -> null
    }

    fun clear(c: Context) { video(c).delete(); photo(c).delete() }

    /** Por qué no sirve un video, o null si está bien. */
    fun problem(bytes: Long, w: Int, h: Int): String? = when {
        bytes > MAX_MB * 1_048_576L -> "Pesa mucho: que sea de menos de $MAX_MB MB"
        w <= 0 || h <= 0 -> "No pude abrir ese video. Prueba con un MP4"
        maxOf(w, h) > MAX_SIDE -> "Está en ${maxOf(w, h)}×${minOf(w, h)}, muy grande para la pantalla. Grábalo o expórtalo en 1080p"
        else -> null
    }

    /** Cuánto achicar la foto al abrirla (potencias de 2) para no llenar la memoria. */
    fun sample(w: Int, h: Int): Int { var s = 1; while (maxOf(w, h) / (s * 2) >= PHOTO_SIDE) s *= 2; return s }

    /** Copia lo escogido. Devuelve el mensaje para mostrar. Lo anterior solo se borra si lo nuevo sirve. */
    fun save(c: Context, uri: Uri): String {
        val tmp = File(dir(c), "nuevo.tmp")
        return try {
            var n = 0L
            val input = c.contentResolver.openInputStream(uri) ?: return "No pude abrir ese archivo"
            input.use { i -> tmp.outputStream().use { o ->
                val b = ByteArray(64 * 1024)
                while (true) { val r = i.read(b); if (r < 0) break; n += r; if (n > MAX_MB * 1_048_576L) return problem(n, 1, 1)!!; o.write(b, 0, r) }
            } }
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(tmp.path, it) }
            if (size.outWidth > 0) savePhoto(c, tmp, size.outWidth, size.outHeight) else saveVideo(c, tmp, n)
        } catch (e: Exception) {
            "No pude guardarlo: " + (e.message ?: e.javaClass.simpleName)
        } catch (e: OutOfMemoryError) {
            "La foto es muy grande para la memoria de la pantalla"
        } finally { tmp.delete() }
    }

    private fun savePhoto(c: Context, tmp: File, w: Int, h: Int): String {
        val raw = BitmapFactory.decodeFile(tmp.path, BitmapFactory.Options().apply { inSampleSize = sample(w, h) }) ?: return "No pude abrir esa foto"
        // Los celulares guardan la foto acostada y anotan cómo girarla
        val turn = when (runCatching { android.media.ExifInterface(tmp.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        val k = minOf(1f, PHOTO_SIDE.toFloat() / maxOf(raw.width, raw.height))
        val b = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(k, k); postRotate(turn) }, true)
        val out = File(dir(c), "listo.tmp")
        out.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val tall = b.height > b.width
        clear(c); if (!out.renameTo(photo(c))) return "No pude guardar la foto"
        return if (tall) "Listo, aunque está parada y se recorta: acostada se ve mejor" else "Listo, ya es tu intro"
    }

    private fun saveVideo(c: Context, tmp: File, bytes: Long): String {
        val r = MediaMetadataRetriever(); var w = 0; var h = 0
        try {
            r.setDataSource(tmp.path)
            fun v(k: Int) = r.extractMetadata(k)?.toIntOrNull() ?: 0
            w = v(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); h = v(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            if (v(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) w = h.also { h = w }
        } catch (_: Exception) { } finally { runCatching { r.release() } }
        problem(bytes, w, h)?.let { return it }
        clear(c); if (!tmp.renameTo(video(c))) return "No pude guardar el video"
        return if (h > w) "Listo, aunque está parado y se recorta: acostado se ve mejor" else "Listo, ya es tu intro"
    }
}
