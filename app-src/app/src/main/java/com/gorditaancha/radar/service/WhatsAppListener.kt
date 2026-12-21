package com.gorditaancha.radar.service

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.gorditaancha.radar.engine.TitleParser
import java.util.concurrent.Executors

/**
 * Escucha las notificaciones del celular y se queda solo con las de WhatsApp.
 *
 * Usa el permiso oficial de Android "Acceso a notificaciones". No se conecta a
 * WhatsApp ni a sus servidores: lee lo mismo que vos ves en la barra de notificaciones.
 */
class WhatsAppListener : NotificationListenerService() {

    companion object {
        private const val TAG = "WhatsAppListener"
        val PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b") // WhatsApp y WhatsApp Business
        @Volatile var connected = false
    }

    private val worker = Executors.newSingleThreadExecutor()

    override fun onListenerConnected() {
        connected = true; Log.i(TAG, "conectado")
        Watchdog.schedule(applicationContext); Watchdog.clear(applicationContext)
    }
    override fun onListenerDisconnected() {
        connected = false; Log.w(TAG, "desconectado")
        Watchdog.rebind(applicationContext); Watchdog.checkSoon(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in PACKAGES) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category == Notification.CATEGORY_CALL) return
        val messages = try { extract(n) } catch (e: Exception) { Log.w(TAG, "no pude leer", e); emptyList() }
        if (messages.isEmpty()) return
        messages.firstOrNull()?.let { m -> n.contentIntent?.let { ChatLinks.byGroup[m.group] = it } }
        // WhatsApp vuelve a mandar toda la conversación en cada notificación nueva:
        // solo se analizan los mensajes que todavía no vimos (antes se repasaban todos cada vez)
        val fresh = messages.filter { firstTime(it) }
        if (fresh.isEmpty()) return
        worker.execute {
            for (m in fresh) {
                try { Radar.process(applicationContext, m) } catch (e: Exception) { Log.e(TAG, "error procesando", e) }
            }
        }
    }

    private val seenMsgs = object : LinkedHashMap<String, Boolean>(1024, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 5000
    }

    @Synchronized private fun firstTime(m: IncomingMessage): Boolean {
        val key = m.group + "|" + m.sender + "|" + m.time + "|" + m.text.hashCode()
        return seenMsgs.put(key, true) == null
    }

    @Suppress("DEPRECATION")
    private fun extract(n: Notification): List<IncomingMessage> {
        val ex = n.extras ?: return emptyList()
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val convTitle = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val isGroupFlag = Build.VERSION.SDK_INT >= 28 && ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        val raw = ex.getParcelableArray(Notification.EXTRA_MESSAGES)

        // Formato moderno ("conversación"): trae cada mensaje con su autor y hora
        if (raw != null && raw.isNotEmpty()) {
            val isGroup = isGroupFlag || convTitle != null
            val group = TitleParser.cleanGroup(convTitle ?: title)
            return raw.mapNotNull { p ->
                val b = p as? Bundle ?: return@mapNotNull null
                val text = b.getCharSequence("text")?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val person = if (Build.VERSION.SDK_INT >= 28) b.getParcelable("sender_person") as? Person else null
                val sender = b.getCharSequence("sender")?.toString() ?: person?.name?.toString()
                val phone = com.gorditaancha.radar.engine.Phone.extract(sender, person?.key, person?.uri)
                val contact = person?.uri?.takeIf { it.startsWith("content://") }
                // en grupos, un mensaje sin autor es tuyo: no se analiza
                if (isGroup && sender == null) return@mapNotNull null
                val time = b.getLong("time").takeIf { it > 0 } ?: System.currentTimeMillis()
                val type = b.getString("type").orEmpty()
                val uri = (b.getParcelable("uri") as? android.net.Uri)?.takeIf { type.startsWith("image/") }
                IncomingMessage(group, sender ?: group, text, time, isGroup, imageUri = uri,
                    senderPhone = phone, senderContact = contact)
            }
        }

        // Formato viejo: "Juan @ Grupo" + texto
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.takeIf { it.isNotBlank() } ?: return emptyList()
        if (title.isBlank() || title.equals("WhatsApp", true) || title.equals("WhatsApp Business", true)) return emptyList()
        val parsed = TitleParser.parse(title)
        val pic = ex.getParcelable(Notification.EXTRA_PICTURE) as? android.graphics.Bitmap
        return if (parsed != null) listOf(IncomingMessage(parsed.first, parsed.second, text, n.`when`, true, picture = pic,
            senderPhone = com.gorditaancha.radar.engine.Phone.extract(parsed.second, null, null)))
        else listOf(IncomingMessage(title, title, text, n.`when`, false, picture = pic))
    }
}
