package com.gorditaancha.radar.service

import android.app.PendingIntent
import android.content.Context
import android.util.Log
import com.gorditaancha.radar.alert.Alerts
import com.gorditaancha.radar.alert.Telegram
import com.gorditaancha.radar.data.Opportunity
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.DedupResult
import com.gorditaancha.radar.engine.Deduper
import com.gorditaancha.radar.engine.Detector
import com.gorditaancha.radar.engine.Discovery
import com.gorditaancha.radar.engine.Priority
import java.util.concurrent.ConcurrentHashMap

data class IncomingMessage(
    val group: String,
    val sender: String?,
    val text: String,
    val time: Long,
    val isGroup: Boolean,
)

/** Accesos directos para abrir cada grupo de WhatsApp desde la alerta (viven mientras corre la app). */
object ChatLinks {
    val byGroup = ConcurrentHashMap<String, PendingIntent>()
}

/**
 * El cerebro: recibe cada mensaje nuevo y decide si es oportunidad.
 * Flujo: filtros -> detector -> dedup -> guardar -> alerta.
 */
object Radar {
    private const val TAG = "Radar"
    @Volatile private var detector: Detector? = null
    @Volatile private var lastPrune = 0L

    /** Se llama cuando cambiás palabras clave o umbrales. */
    fun reload() { detector = null }

    private fun detector(ctx: Context): Detector =
        detector ?: Detector(RadarDb.get(ctx).keywords(), Prefs(ctx).thresholds).also { detector = it }

    fun process(ctx: Context, m: IncomingMessage) {
        val prefs = Prefs(ctx)
        val db = RadarDb.get(ctx)
        prefs.lastSeenAt = System.currentTimeMillis()
        prefs.countRead()
        com.gorditaancha.radar.data.Remote.checkAsync(ctx)
        if (prefs.paused) return
        if (!m.isGroup && !prefs.includeChats) return
        if (m.isGroup) prefs.rememberGroup(m.group)
        if (m.group in db.excludedGroups()) return

        val det = detector(ctx)
        val a = det.analyze(m.text)

        // Aprendizaje: contar posibles marcas nuevas (aunque el mensaje no sea alerta)
        try {
            val cands = Discovery.candidates(m.text, a, det.knownTerms)
            if (cands.isNotEmpty()) {
                val seenKey = "disc:" + com.gorditaancha.radar.engine.Text.hash(m.group + "|" + m.text)
                if (!db.checkAndPut(seenKey, m.time, 7L * 24 * 3600 * 1000)) {
                    cands.forEach { db.countTerm(it, m.time, m.text) }
                }
            }
        } catch (e: Exception) { Log.w(TAG, "discovery", e) }

        if (!a.isOpportunity) return

        val dedup = Deduper(db, cooldownMs = prefs.cooldownMin * 60_000L)
        val r = dedup.check(m.group, m.sender, m.text, a.topTerm(), m.time)
        if (r == DedupResult.DUPLICATE) return

        val shouldAlert = r == DedupResult.NEW && (a.spotter || a.priority.ordinal <= prefs.minAlert.ordinal)
        val opp = Opportunity(0, m.time, m.group, m.sender, m.text, a.score, a.priority.name,
            a.detectedSummary(), a.reasons.joinToString("\n"), "NUEVA", shouldAlert, a.spotter)
        val id = db.insertOpportunity(opp)
        Log.i(TAG, "oportunidad ${a.priority} ${a.score} en ${m.group} (alerta=$shouldAlert)")

        if (shouldAlert) {
            val saved = opp.copy(id = id)
            Alerts.show(ctx, saved, a.priority)
            if (prefs.telegramReady) Telegram.sendOpportunity(prefs, saved, a.priority)
        }

        val now = System.currentTimeMillis()
        if (now - lastPrune > 6 * 3600_000L) { lastPrune = now; db.prune(now) }
    }

    fun priorityOf(o: Opportunity) = runCatching { Priority.valueOf(o.priority) }.getOrDefault(Priority.BAJA)
}
