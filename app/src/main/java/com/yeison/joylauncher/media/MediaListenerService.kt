package com.yeison.joylauncher.media

import android.service.notification.NotificationListenerService

/**
 * Servicio vacío: Android solo deja leer las sesiones de música de otras apps
 * (Spotify, YouTube Music...) si la app tiene "Acceso a notificaciones".
 */
class MediaListenerService : NotificationListenerService()
