package com.yeison.joylauncher

import android.media.AudioFormat
import android.os.Process
import android.os.SystemClock
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.yeison.joylauncher.data.VoiceCache
import com.yeison.joylauncher.data.VoicePack
import com.yeison.joylauncher.data.VoiceRoom
import com.yeison.joylauncher.data.VoiceText
import java.io.File

/**
 * La voz natural como un motor de voz de Android. Corre en su propio proceso: si se queda sin memoria o se cae,
 * el mapa sigue como si nada y la app habla con la voz de antes.
 */
class VoiceService : TextToSpeechService() {
    private var engine: OfflineTts? = null
    private val cache by lazy { VoiceCache(this) }
    @Volatile private var stopped = false
    @Volatile private var usedAt = 0L
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val rest = object : Runnable {      // un rato sin usarla: devuelve la memoria
        override fun run() { if (busy.tryLock()) try { if (engine != null && room().let { VoiceRoom.letGo(SystemClock.elapsedRealtime() - usedAt, it.availMem, it.threshold) }) { engine?.release(); engine = null } } finally { busy.unlock() }; main.postDelayed(this, 30_000) }
    }
    private fun room() = android.app.ActivityManager.MemoryInfo().also { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }

    override fun onCreate() { super.onCreate(); main.postDelayed(rest, 60_000) }
    override fun onDestroy() { main.removeCallbacks(rest); super.onDestroy() }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?) =
        if (lang == "spa" || lang == "es") TextToSpeech.LANG_COUNTRY_AVAILABLE else TextToSpeech.LANG_NOT_SUPPORTED
    override fun onGetLanguage() = arrayOf("spa", "COL", "")
    override fun onLoadLanguage(lang: String?, country: String?, variant: String?) = onIsLanguageAvailable(lang, country, variant)
    override fun onStop() { stopped = true }

    private val busy = java.util.concurrent.locks.ReentrantLock()
    override fun onSynthesizeText(request: SynthesisRequest, cb: SynthesisCallback) { busy.lock(); try { speak(request, cb) } finally { busy.unlock() } }
    private fun speak(request: SynthesisRequest, cb: SynthesisCallback) {
        stopped = false; usedAt = SystemClock.elapsedRealtime()
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + 2)       // el mapa va primero
        var started = false
        val hurry = request.params?.getString("joy.afan") == "1"       // te está respondiendo: un paso menos, casi no se nota
        try {
            for ((i, p) in VoiceText.pieces(request.charSequenceText?.toString().orEmpty()).withIndex()) {
                if (stopped) return
                val pcm = cache.get(p) ?: make(p, if (hurry) STEPS - 1 else STEPS) ?: run { cb.error(TextToSpeech.ERROR_SYNTHESIS); return }
                if (stopped) return
                if (!started) { started = true; cb.start(RATE, AudioFormat.ENCODING_PCM_16BIT, 1) }
                if (i > 0) send(cb, ByteArray(VoiceCache.PAUSE))
                if (!send(cb, pcm)) return
            }
            if (!started) cb.start(RATE, AudioFormat.ENCODING_PCM_16BIT, 1)
            cb.done()
        } catch (e: Throwable) { cb.error(TextToSpeech.ERROR_SYNTHESIS) }
        usedAt = SystemClock.elapsedRealtime()
    }

    private fun send(cb: SynthesisCallback, b: ByteArray): Boolean {
        var at = 0; val max = cb.maxBufferSize / 2 * 2
        while (at < b.size) { if (stopped) return false; val n = minOf(max, b.size - at); if (cb.audioAvailable(b, at, n) != TextToSpeech.SUCCESS) return false; at += n }
        return true
    }

    private fun make(piece: String, steps: Int): ByteArray? {
        val e = engine ?: load() ?: return null
        val t0 = SystemClock.elapsedRealtime()
        val a = e.generateWithConfig(VoiceText.latin(piece), GenerationConfig(sid = VOICE, numSteps = steps, speed = 1.0f, extra = mapOf("lang" to "es")))
        if (a.samples.isEmpty()) return null
        val r = (SystemClock.elapsedRealtime() - t0) / 1000f / (a.samples.size / a.sampleRate.toFloat())
        cache.rhythm = cache.rhythm?.let { it * 0.7f + r * 0.3f } ?: r
        android.util.Log.i("JOYVOZ", "frase lista, ritmo %.2f".format(r))
        return VoiceSound.pcm(a.samples).also { cache.put(piece, it) }
    }

    /** Si dos veces seguidas se cae cargándola, este aparato no puede: no se vuelve a intentar. */
    private fun load(): OfflineTts? {
        if (!VoicePack.ready(this)) return null
        val mark = File(VoicePack.home(this), "cargando"); val falls = runCatching { mark.readText().toInt() }.getOrDefault(0)
        if (falls >= 2) { cache.note = "este aparato no la puede correr"; return null }
        val r = room(); if (!VoiceRoom.fits(r.availMem, r.threshold)) { cache.note = "poca memoria libre (${r.availMem shr 20} MB)"; return null }
        mark.writeText("${falls + 1}")
        fun f(k: Int) = File(VoicePack.model(this), VoicePack.FILES[k]).path
        return runCatching {
            OfflineTts(null, OfflineTtsConfig(model = OfflineTtsModelConfig(supertonic = OfflineTtsSupertonicModelConfig(f(0), f(1), f(2), f(3), f(4), f(5), f(6)), numThreads = 2)))
        }.onFailure { android.util.Log.e("JOYVOZ", "no cargó", it) }.getOrNull()?.also { engine = it; mark.delete(); cache.note = "" }
    }

    companion object {
        const val RATE = 44_100
        const val VOICE = 4          // la que escogió Yeison: "Voz 7"
        const val STEPS = 5
    }
}

object VoiceSound {
    /** A sonido de 16 bits: sin los silencios de los lados (media frase de demora) y siempre al mismo volumen. */
    fun pcm(x: FloatArray, rate: Int = 44_100): ByteArray {
        var top = 0f; for (v in x) top = maxOf(top, Math.abs(v))
        if (top <= 0f) return ByteArray(0)
        val quiet = top * 0.02f; val pad = rate * 45 / 1000
        val a = (x.indexOfFirst { Math.abs(it) > quiet } - pad).coerceAtLeast(0)
        val b = (x.indexOfLast { Math.abs(it) > quiet } + pad * 2).coerceAtMost(x.size - 1)
        val k = 0.92f / top * 32767f; val out = ByteArray((b - a + 1) * 2)
        for (i in a..b) { val s = (x[i] * k).toInt().coerceIn(-32768, 32767); out[(i - a) * 2] = s.toByte(); out[(i - a) * 2 + 1] = (s shr 8).toByte() }
        return out
    }
}
