package com.gorditaancha.radar.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import com.gorditaancha.radar.R
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.ui.MainActivity
import java.util.Calendar

/**
 * Perro guardián: cada 15 minutos revisa que el radar siga "viendo".
 *
 * Motorola y otras marcas cierran apps en segundo plano para ahorrar batería.
 * Si Android desconecta la lectura de notificaciones, el radar queda ciego sin
 * que te enteres. Este guardián:
 *  1. Intenta reconectarlo solo.
 *  2. Si no puede, o si hace muchas horas que no llega nada, te avisa con una
 *     notificación para que lo reactives con un toque.
 */
class Watchdog : JobService() {

    companion object {
        private const val JOB_ID = 4242
        const val CHANNEL = "radar_estado"
        private const val NOTIF_ID = 4243
        /** Horas sin mensajes (de día) para sospechar que algo anda mal. */
        const val STALE_HOURS = 3

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            js.schedule(JobInfo.Builder(JOB_ID, ComponentName(ctx, Watchdog::class.java))
                .setPeriodic(15 * 60_000L)
                .setPersisted(true)
                .build())
        }

        private const val SOON_ID = 4244

        /** Revisión rápida (en ~1 minuto): se usa cuando Android desconecta el lector. */
        fun checkSoon(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            js.schedule(JobInfo.Builder(SOON_ID, ComponentName(ctx, Watchdog::class.java))
                .setMinimumLatency(60_000L).setOverrideDeadline(90_000L).build())
        }

        fun hasAccess(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(ctx, WhatsAppListener::class.java).flattenToString()
            return flat.split(":").any { it == me }
        }

        /** Le pide a Android que vuelva a conectar el lector de notificaciones. */
        fun rebind(ctx: Context) {
            if (!hasAccess(ctx) || WhatsAppListener.connected) return
            runCatching { NotificationListenerService.requestRebind(ComponentName(ctx, WhatsAppListener::class.java)) }
        }

        fun createChannel(ctx: Context) {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Radar ciego", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Te avisa si el radar dejó de leer WhatsApp"
                    enableVibration(true); vibrationPattern = longArrayOf(0, 400, 150, 400)
                })
        }

        fun clear(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)

        /** Decide qué problema hay (o null si todo bien). Separado para poder probarlo. */
        fun diagnose(access: Boolean, connected: Boolean, lastSeenAt: Long, now: Long, hourOfDay: Int): String? = when {
            !access -> "SIN_ACCESO"
            !connected -> "DESCONECTADO"
            lastSeenAt > 0 && now - lastSeenAt > STALE_HOURS * 3_600_000L && hourOfDay in 10..23 -> "SILENCIO"
            else -> null
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onStartJob(params: JobParameters): Boolean {
        val prefs = Prefs(this)
        if (prefs.paused) return false
        if (hasAccess(this) && !WhatsAppListener.connected) {
            rebind(this)
            // le damos unos segundos a Android para reconectar antes de decidir
            handler.postDelayed({ evaluate(prefs); jobFinished(params, false) }, 20_000)
            return true
        }
        evaluate(prefs)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean { handler.removeCallbacksAndMessages(null); return true }

    private fun evaluate(prefs: Prefs) {
        val now = System.currentTimeMillis()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val problem = diagnose(hasAccess(this), WhatsAppListener.connected, prefs.lastSeenAt, now, hour)
        if (problem == null) { clear(this); return }
        // no repetir el mismo aviso más de una vez cada 3 horas
        if (prefs.lastWatchdogProblem == problem && now - prefs.lastWatchdogAt < 3 * 3_600_000L) return
        prefs.lastWatchdogProblem = problem; prefs.lastWatchdogAt = now
        val (title, body) = when (problem) {
            "SIN_ACCESO" -> "⚠️ El radar perdió el acceso" to "Android le sacó el permiso de leer notificaciones. Tocá para volver a darlo."
            "DESCONECTADO" -> "⚠️ El radar está ciego" to "Android lo desconectó. Tocá para reactivarlo."
            else -> "🤔 Hace ${(now - prefs.lastSeenAt) / 3_600_000} h que no leo WhatsApp" to
                "Puede que hayas estado con WhatsApp abierto (ahí no llegan notificaciones) o que Android me haya frenado. Tocá para revisar."
        }
        notify(title, body)
    }

    private fun notify(title: String, body: String) {
        createChannel(this)
        val open = PendingIntent.getActivity(this, 11, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle(title).setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ERROR)
            .setColor(0xFFFF4D57.toInt())
            .build()
        try { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n) } catch (_: SecurityException) {}
    }
}
