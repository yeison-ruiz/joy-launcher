package com.yeison.joylauncher.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.yeison.joylauncher.data.Messages

/**
 * Con "Acceso a notificaciones" Android deja leer la música de otras apps (Spotify, YouTube Music…)
 * y los mensajes que llegan (WhatsApp, Telegram) para leerlos en voz alta.
 */
class MediaListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        runCatching { Messages.onPosted(sbn) }
    }
}
