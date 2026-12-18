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
    private const val CH_ALTA = "radar_alta"
    private const val CH_MEDIA = "radar_media"
    private const val CH_BAJA = "radar_baja"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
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
            .setContentTitle("Radar GA: hay una versión nueva ($version)")
            .setContentText(notes.ifBlank { "Abrí la app y tocá Actualizar." })
            .setContentIntent(open).setAutoCancel(true).build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(7, n) } catch (e: SecurityException) {}
    }

    fun time(t: Long): String = SimpleDateFormat("dd/MM HH:mm", Locale("es", "AR")).format(Date(t))

    fun show(ctx: Context, o: Opportunity, p: Priority) {
        val channel = when (p) { Priority.ALTA -> CH_ALTA; Priority.MEDIA -> CH_MEDIA; else -> CH_BAJA }
        val open = PendingIntent.getActivity(ctx, o.id.toInt(),
            Intent(ctx, OpenChatActivity::class.java).putExtra("id", o.id).putExtra("group", o.group)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = "${p.emoji} ${p.label} · ${o.group}"
        val body = "${o.sender ?: ""}: ${o.text}".trim().trimStart(':').trim()
        val big = "$body\n\nDetectado: ${o.detected}\n${time(o.time)}"
        val n = Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(big))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .build()
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(o.id.toInt(), n)
        } catch (e: SecurityException) { /* falta el permiso de notificaciones */ }
    }
}
