package com.gorditaancha.radar.alert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.gorditaancha.radar.R
import com.gorditaancha.radar.data.Opportunity
import com.gorditaancha.radar.engine.Priority
import com.gorditaancha.radar.ui.OpenChatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Alertas en el mismo celular. Tocar la alerta abre el grupo de WhatsApp. */
object Alerts {
    const val CH_SPOTTER = "radar_spotter"
    const val CH_ALTA = "radar_alta"
    const val CH_MEDIA = "radar_media"
    const val CH_BAJA = "radar_baja"

    /** Canales que el usuario puede personalizar (sonido, vibración) desde Ajustes. */
    val USER_CHANNELS = listOf(CH_SPOTTER to "🎯 Spotter", CH_ALTA to "🔴 Alta", CH_MEDIA to "🟠 Media", CH_BAJA to "🟡 Baja")

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_SPOTTER, "Spotter", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Tus palabras más importantes. Ponele un sonido distinto para reconocerlo sin mirar"
            enableVibration(true); vibrationPattern = longArrayOf(0, 120, 80, 120, 80, 260)
        })
        nm.createNotificationChannel(NotificationChannel(CH_ALTA, "Oportunidades ALTA", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Suena y aparece arriba de todo"; enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(CH_MEDIA, "Oportunidades MEDIA", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_BAJA, "Oportunidades BAJA", NotificationManager.IMPORTANCE_LOW))
    }

    fun showUpdate(ctx: Context, version: String, notes: String) {
        val open = PendingIntent.getActivity(ctx, 7, Intent(ctx, com.gorditaancha.radar.ui.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CH_BAJA)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle("Spotter Pilchero: hay una versión nueva ($version)")
            .setContentText(notes.ifBlank { "Abrí la app y tocá Actualizar." })
            .setContentIntent(open).setAutoCancel(true).build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(7, n) } catch (e: SecurityException) {}
    }

    fun time(t: Long): String = SimpleDateFormat("dd/MM HH:mm", Locale("es", "AR")).format(Date(t))

    fun show(ctx: Context, o: Opportunity, p: Priority) {
        val channel = when {
            o.spotter -> CH_SPOTTER; p == Priority.ALTA -> CH_ALTA; p == Priority.MEDIA -> CH_MEDIA; else -> CH_BAJA
        }
        val open = PendingIntent.getActivity(ctx, o.id.toInt(),
            Intent(ctx, OpenChatActivity::class.java).putExtra("id", o.id).putExtra("group", o.group)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = if (o.spotter) "🎯 SPOTTER · ${o.group}" else "${p.emoji} ${p.label} · ${o.group}"
        val body = "${o.sender ?: ""}: ${o.text}".trim().trimStart(':').trim()
        val big = "$body\n\nDetectado: ${o.detected}\n${time(o.time)}"
        val n = Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(com.gorditaancha.radar.service.Photos.load(o.photo)?.let { bmp ->
                Notification.BigPictureStyle().bigPicture(bmp).setSummaryText(body)
            } ?: Notification.BigTextStyle().bigText(big))
            .apply { com.gorditaancha.radar.service.Photos.load(o.photo)?.let { setLargeIcon(it) } }
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setColor(if (o.spotter) 0xFFD8B65C.toInt() else com.gorditaancha.radar.ui.Ui.priorityColor(o.priority))
            .setSubText(if (o.spotter) "Spotter" else "${o.score} pts")
            .addAction(action(ctx, o, "💬 Hablarle", ActionReceiver.DETAIL))
            .addAction(action(ctx, o, "Me interesa", ActionReceiver.INTERESA))
            .addAction(action(ctx, o, "Descartar", ActionReceiver.DESCARTAR))
            .build()
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(o.id.toInt(), n)
        } catch (e: SecurityException) { /* falta el permiso de notificaciones */ }
    }

    private fun action(ctx: Context, o: Opportunity, label: String, what: String): Notification.Action {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val code = (o.id * 10 + what.length).toInt()
        // Android 12+ no deja abrir pantallas desde un receptor: el detalle va directo como actividad
        val pi = if (what == ActionReceiver.DETAIL)
            PendingIntent.getActivity(ctx, code, Intent(ctx, com.gorditaancha.radar.ui.OpportunityActivity::class.java)
                .putExtra("id", o.id).putExtra("fromAlert", true).putExtra("talk", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        else PendingIntent.getBroadcast(ctx, code, Intent(ctx, ActionReceiver::class.java).setAction(what).putExtra("id", o.id), flags)
        return Notification.Action.Builder(null, label, pi).build()
    }

    fun cancel(ctx: Context, id: Long) = ctx.getSystemService(NotificationManager::class.java).cancel(id.toInt())
}
