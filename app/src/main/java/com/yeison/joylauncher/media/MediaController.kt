package com.yeison.joylauncher.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NowPlaying(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val art: Bitmap? = null,
    val isPlaying: Boolean = false,
    val packageName: String = "",
    val durationMs: Long = 0,
)

/** Observa la app de música activa y expone sus datos y controles. */
class MediaHub(private val context: Context) {

    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state

    private val _hasAccess = MutableStateFlow(false)
    val hasAccess: StateFlow<Boolean> = _hasAccess

    /** Solo para las pruebas: como si estuviera sonando [np]. */
    internal fun preview(np: NowPlaying, at: Long = 0) { _hasAccess.value = true; previewAt = at; _state.value = np }
    private var previewAt = 0L

    private val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listenerComponent = ComponentName(context, MediaListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var controller: MediaController? = null
    private var playback: PlaybackState? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        // Pausa/play/avance: no se vuelve a pedir la carátula. Si nada visible cambió, la pantalla ni se entera.
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            playback = state
            _state.value = _state.value.copy(isPlaying = MusicBar.isSounding(state?.state))
        }
        override fun onSessionDestroyed() {
            refreshSessions()
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        attach(pickBest(list))
    }

    fun checkAccess(): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
        val ok = enabled.contains(context.packageName)
        _hasAccess.value = ok
        return ok
    }

    fun start() {
        if (!checkAccess()) return
        try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler)
        } catch (_: SecurityException) {
            _hasAccess.value = false
            return
        }
        refreshSessions()
    }

    fun stop() {
        try {
            manager.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (_: Exception) { }
        controller?.unregisterCallback(callback)
        controller = null
    }

    fun refreshSessions() {
        try {
            attach(pickBest(manager.getActiveSessions(listenerComponent)))
        } catch (_: SecurityException) {
            _hasAccess.value = false
        }
    }

    private fun pickBest(list: List<MediaController>?): MediaController? {
        if (list.isNullOrEmpty()) return null
        val i = MusicBar.pick(
            list.map { MusicBar.isSounding(it.playbackState?.state) },
            list.indexOfFirst { it.sessionToken == controller?.sessionToken }
        )
        return list.getOrNull(i)
    }

    private fun attach(c: MediaController?) {
        if (c?.sessionToken == controller?.sessionToken && c != null) {
            publish(); return
        }
        controller?.unregisterCallback(callback)
        controller = c
        c?.registerCallback(callback, handler)
        publish()
    }

    private fun publish() {
        val c = controller
        if (c == null) {
            playback = null
            _state.value = NowPlaying(); return
        }
        val md = c.metadata
        val pb = c.playbackState
        playback = pb
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        val prev = _state.value
        val art = (md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON))?.let { small(it) }
            // Misma canción sin carátula por un momento: se deja la que había
            ?: prev.art.takeIf { prev.title == title && prev.artist == artist && prev.packageName == c.packageName }
        _state.value = NowPlaying(
            title = title,
            artist = artist,
            album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            art = art,
            isPlaying = MusicBar.isSounding(pb?.state),
            packageName = c.packageName,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
        )
    }

    /** Carátula pequeña: la original puede pesar varios MB en memoria. */
    private fun small(b: Bitmap): Bitmap {
        val (w, h) = MusicBar.artSize(b.width, b.height)
        if (w == b.width && h == b.height) return b
        return runCatching { Bitmap.createScaledBitmap(b, w, h, true) }.getOrDefault(b)
    }

    /** Posición actual estimada (para la línea de avance). */
    fun currentPosition(): Long {
        val pb = playback ?: return previewAt
        return MusicBar.position(
            pb.position, pb.lastPositionUpdateTime, pb.playbackSpeed, pb.state == PlaybackState.STATE_PLAYING,
            android.os.SystemClock.elapsedRealtime(), _state.value.durationMs
        )
    }

    fun playPause() {
        val t = controller?.transportControls ?: return
        if (_state.value.isPlaying) t.pause() else t.play()
    }

    fun play() = controller?.transportControls?.play()
    fun pause() = controller?.transportControls?.pause()
    fun hasSession() = controller != null

    /** Pide a la app de música (Spotify) que busque y reproduzca algo. */
    fun playFromSearch(query: String): Boolean {
        val t = controller?.transportControls ?: return false
        return runCatching { t.playFromSearch(query, android.os.Bundle()); true }.getOrDefault(false)
    }

    /** Sesión de una app concreta (aunque no sea la que está sonando). */
    fun sessionOf(pkg: String): MediaController? = runCatching {
        manager.getActiveSessions(listenerComponent).firstOrNull { it.packageName == pkg }
    }.getOrNull()

    /** Le pide a esa app que busque y reproduzca, sin abrirla en pantalla. */
    fun playInApp(pkg: String, query: String): Boolean {
        val c = sessionOf(pkg) ?: return false
        return runCatching { c.transportControls.playFromSearch(query, android.os.Bundle()); true }.getOrDefault(false)
    }

        fun next() = controller?.transportControls?.skipToNext()
    fun previous() = controller?.transportControls?.skipToPrevious()
}
