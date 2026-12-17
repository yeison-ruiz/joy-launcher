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
    val positionMs: Long = 0,
)

/** Observa la app de música activa y expone sus datos y controles. */
class MediaHub(private val context: Context) {

    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state

    private val _hasAccess = MutableStateFlow(false)
    val hasAccess: StateFlow<Boolean> = _hasAccess

    private val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listenerComponent = ComponentName(context, MediaListenerService::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var controller: MediaController? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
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
        return list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.first()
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
            _state.value = NowPlaying(); return
        }
        val md = c.metadata
        val pb = c.playbackState
        _state.value = NowPlaying(
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "",
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            isPlaying = pb?.state == PlaybackState.STATE_PLAYING,
            packageName = c.packageName,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            positionMs = pb?.position ?: 0,
        )
    }

    /** Posición actual estimada (para la barra de progreso). */
    fun currentPosition(): Long {
        val pb = controller?.playbackState ?: return 0
        if (pb.state != PlaybackState.STATE_PLAYING) return pb.position
        val elapsed = android.os.SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime
        return pb.position + (elapsed * pb.playbackSpeed).toLong()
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
