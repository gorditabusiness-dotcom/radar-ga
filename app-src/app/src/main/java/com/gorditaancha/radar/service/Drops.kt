package com.gorditaancha.radar.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import com.gorditaancha.radar.R
import com.gorditaancha.radar.data.Drop
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.BurstTracker
import com.gorditaancha.radar.engine.DropTime
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Drops: guarda los anuncios con día y hora, programa el aviso antes de que arranque
 * y avisa cuando un grupo se pone a mandar todo junto ("está dropeando").
 */
object Drops {
    const val CH_ALARM = "radar_drop_alarma"
    const val CH_LIVE = "radar_drop_vivo"
    const val REMIND_OPTIONS = "0,5,15,30,60"

    private val burst = BurstTracker()
    /** Último mensaje con "drop" por grupo (aunque no diga la hora). */
    private val mentioned = ConcurrentHashMap<String, Long>()
    private val notifiedLive = ConcurrentHashMap<String, Long>()
    /** Grupos dropeando ahora (para la pantalla). */
    val live = ConcurrentHashMap<String, Long>()

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_ALARM, "Alarma de drops", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Suena como alarma antes de que arranque un drop"
            enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 800)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            setBypassDnd(true)
        })
        nm.createNotificationChannel(NotificationChannel(CH_LIVE, "Grupo dropeando", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Un grupo se puso a mandar muchas prendas juntas"
            enableVibration(true); vibrationPattern = longArrayOf(0, 150, 100, 150, 100, 150)
        })
    }

    /** Un mensaje con "drop"/"preventa": guarda el día y la hora si los dice. Devuelve el id del drop. */
    fun onDropMessage(ctx: Context, group: String, sender: String?, text: String, time: Long): Long? {
        mentioned[group] = time
        val w = DropTime.parse(text, time) ?: return null
        if (w.at < time - 30 * 60_000L) return null
        val db = RadarDb.get(ctx)
        val (d, isNew) = db.upsertDrop(group, sender, text, time, w.at, w.hasTime)
        val auto = Prefs(ctx).dropRemind
        if (isNew && auto >= 0 && w.hasTime) setRemind(ctx, d.id, auto)
        else if (!isNew && d.remind >= 0) schedule(ctx, db.drop(d.id) ?: d) // cambió la hora: reprogramar
        return d.id
    }

    /** Cada mensaje de grupo: si es una ráfaga en un grupo con drop, avisa (una vez cada 3 h por grupo). */
    fun onMessage(ctx: Context, group: String, time: Long, image: Boolean) {
        val (n, imgs) = burst.add(group, time, image)
        if (n < 6) return
        val announced = (mentioned[group] ?: 0L) > time - 36 * 3_600_000L || RadarDb.get(ctx).hasDropNear(group, time)
        if (!BurstTracker.isDropping(n, imgs, announced)) return
        live[group] = time
        if (!Prefs(ctx).dropBurst) return
        if ((notifiedLive[group] ?: 0L) > time - 3 * 3_600_000L) return
        notifiedLive[group] = time
        val open = ChatLinks.byGroup[group] ?: PendingIntent.getActivity(ctx, group.hashCode(),
            Intent(ctx, com.gorditaancha.radar.ui.DropsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n2 = Notification.Builder(ctx, CH_LIVE)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle("🔥 $group está dropeando")
            .setContentText("$n mensajes en 10 min" + (if (imgs > 0) ", $imgs con foto" else "") + ". Entrá ahora.")
            .setColor(0xFFFF9F1C.toInt())
            .setContentIntent(open).setAutoCancel(true)
            .setCategory(Notification.CATEGORY_EVENT)
            .build()
        notify(ctx, ("live" + group).hashCode(), n2)
    }

    fun isLive(group: String, now: Long = System.currentTimeMillis()) = (live[group] ?: 0L) > now - 30 * 60_000L

    // ---------- avisos programados ----------

    fun setRemind(ctx: Context, id: Long, minutes: Int) {
        val db = RadarDb.get(ctx)
        db.setDropRemind(id, minutes)
        val d = db.drop(id) ?: return
        if (minutes < 0) cancel(ctx, id) else schedule(ctx, d)
    }

    fun schedule(ctx: Context, d: Drop) {
        if (d.remind < 0) return
        val at = d.at - d.remind * 60_000L
        if (at < System.currentTimeMillis()) return
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(ctx, d.id)
        val show = PendingIntent.getActivity(ctx, d.id.toInt(), Intent(ctx, com.gorditaancha.radar.ui.DropsActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun cancel(ctx: Context, id: Long) = ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx, id))

    /** Después de reiniciar el celu Android borra las alarmas: se vuelven a poner. */
    fun rescheduleAll(ctx: Context) = runCatching {
        RadarDb.get(ctx).drops(System.currentTimeMillis()).forEach { schedule(ctx, it) }
    }

    private fun alarmIntent(ctx: Context, id: Long) = PendingIntent.getBroadcast(ctx, id.toInt(),
        Intent(ctx, DropAlarmReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun ring(ctx: Context, id: Long) {
        val d = RadarDb.get(ctx).drop(id) ?: return
        val open = ChatLinks.byGroup[d.group] ?: PendingIntent.getActivity(ctx, id.toInt(),
            Intent(ctx, com.gorditaancha.radar.ui.DropsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CH_ALARM)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle("⏰ Drop en ${d.group} " + if (d.remind == 0) "¡arranca ahora!" else "en ${d.remind} min")
            .setContentText("A las ${hm(d.at)}. ${d.text.take(120)}")
            .setStyle(Notification.BigTextStyle().bigText("A las ${hm(d.at)}\n\n${d.text}"))
            .setColor(0xFFFF9F1C.toInt())
            .setContentIntent(open).setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .build()
        notify(ctx, ("drop" + id).hashCode(), n)
    }

    private fun notify(ctx: Context, id: Int, n: Notification) {
        try { ctx.getSystemService(NotificationManager::class.java).notify(id, n) } catch (_: SecurityException) {}
    }

    // ---------- textos ----------
    private val AR = Locale("es", "AR")
    fun hm(t: Long): String = SimpleDateFormat("HH:mm", AR).apply { timeZone = DropTime.TZ }.format(t)

    /** "hoy 20:00", "mañana 21:30", "sáb 26/12 18:00". */
    fun whenLabel(d: Drop, now: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance(DropTime.TZ).apply { timeInMillis = d.at }
        val today = Calendar.getInstance(DropTime.TZ).apply { timeInMillis = now }
        val days = ((c.apply { }.let { trunc(it) } - trunc(today)) / 86_400_000L).toInt()
        val day = when (days) {
            0 -> "hoy"; 1 -> "mañana"; -1 -> "ayer"
            else -> SimpleDateFormat("EEE dd/MM", AR).apply { timeZone = DropTime.TZ }.format(d.at)
        }
        return if (d.hasTime) "$day ${hm(d.at)}" else "$day (sin hora)"
    }

    /** "en 2 h 15 min", "en 40 min", "hace 10 min". */
    fun countdown(at: Long, now: Long = System.currentTimeMillis()): String {
        val m = ((at - now) / 60_000L).toInt()
        return when {
            m < -1 -> "hace ${fmt(-m)}"
            m <= 1 -> "¡ahora!"
            else -> "en ${fmt(m)}"
        }
    }

    private fun fmt(m: Int) = when {
        m < 60 -> "$m min"
        m < 48 * 60 -> "${m / 60} h" + (if (m % 60 >= 5) " ${m % 60} min" else "")
        else -> "${m / 1440} días"
    }

    private fun trunc(c: Calendar): Long = (c.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

class DropAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1)
        if (id > 0) Drops.ring(ctx, id)
    }
}

/** Al prender el celu: volver a poner los avisos de drops y el chequeo del radar. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Drops.rescheduleAll(ctx)
        runCatching { Watchdog.schedule(ctx) }
    }
}
