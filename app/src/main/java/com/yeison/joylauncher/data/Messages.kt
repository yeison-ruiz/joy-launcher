package com.yeison.joylauncher.data

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Mensajes que llegan (WhatsApp, WhatsApp Business, Telegram) para leerlos y responder por voz. */
object Messages {
    data class Msg(val app: String, val sender: String, val text: String, val reply: Notification.Action?)

    private val _incoming = MutableSharedFlow<Msg>(extraBufferCapacity = 8)
    val incoming: SharedFlow<Msg> = _incoming
    @Volatile var last: Msg? = null
        private set

    private val apps = mapOf(
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp",
        "org.telegram.messenger" to "Telegram",
    )
    private val seen = LinkedHashMap<String, Long>()
    private val noise = Regex("(?i)(\\d+ (mensajes|messages|chats)|nuevos mensajes|new messages|whatsapp web|buscando mensajes|checking for new messages|llamada|call|calling|copia de seguridad|backup)")

    fun onPosted(sbn: StatusBarNotification) {
        val app = apps[sbn.packageName] ?: return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (sbn.isOngoing) return
        val ex = n.extras ?: return
        var sender = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        // Estilo de chat: tomamos el último mensaje real
        val msgs = runCatching {
            @Suppress("DEPRECATION") ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        }.getOrNull()
        val lastB = msgs?.lastOrNull() as? Bundle
        if (lastB != null) {
            lastB.getCharSequence("text")?.toString()?.let { text = it }
            val who = lastB.getCharSequence("sender")?.toString()
            val conv = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            if (!who.isNullOrBlank()) sender = if (!conv.isNullOrBlank() && conv != who) "$who en $conv" else who
        }
        sender = sender.replace(Regex("\\s*\\(\\d+ mensajes?\\)$"), "").trim()
        if (sender.isBlank() || text.isBlank() || noise.containsMatchIn(sender) || noise.matches(text)) return
        if (text.length > 400) text = text.take(400) + "…"
        // WhatsApp repite la misma notificación varias veces: solo una vez por mensaje
        val key = "$sender|$text"
        val now = System.currentTimeMillis()
        synchronized(seen) {
            seen.entries.removeAll { now - it.value > 10 * 60_000 }
            if (seen.containsKey(key)) return
            seen[key] = now
        }
        val reply = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        val m = Msg(app, sender, text, reply)
        last = m
        _incoming.tryEmit(m)
    }

    /** Envía tu respuesta por el botón "Responder" de la notificación. */
    fun reply(c: Context, m: Msg, text: String): Boolean {
        val action = m.reply ?: return false
        val inputs = action.remoteInputs ?: return false
        return runCatching {
            val intent = Intent()
            val bundle = Bundle()
            for (ri in inputs) bundle.putCharSequence(ri.resultKey, text)
            RemoteInput.addResultsToIntent(inputs, intent, bundle)
            action.actionIntent.send(c, 0, intent)
            true
        }.getOrDefault(false)
    }
}
