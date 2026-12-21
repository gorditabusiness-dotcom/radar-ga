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
import com.gorditaancha.radar.engine.DropTime
import com.gorditaancha.radar.engine.FollowUps
import com.gorditaancha.radar.engine.Priority
import com.gorditaancha.radar.engine.Text
import java.util.concurrent.ConcurrentHashMap

data class IncomingMessage(
    val group: String,
    val sender: String?,
    val text: String,
    val time: Long,
    val isGroup: Boolean,
    /** Enlace interno de WhatsApp a la foto del mensaje, si tiene. */
    val imageUri: android.net.Uri? = null,
    /** Foto que trae la notificación ya lista (formato viejo), si tiene. */
    val picture: android.graphics.Bitmap? = null,
    /** Número del que mandó el mensaje (formato wa.me), si la notificación lo trae. */
    val senderPhone: String? = null,
    /** Contacto agendado del que mandó el mensaje (content://...), si la notificación lo trae. */
    val senderContact: String? = null,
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
    @Volatile private var lastFlush = 0L
    @Volatile private var pendingReads = 0

    /** Se llama cuando cambiás palabras clave o umbrales. */
    fun reload() { detector = null }

    fun detector(ctx: Context): Detector =
        detector ?: Detector(RadarDb.get(ctx).keywords(), Prefs(ctx).thresholds, RadarDb.get(ctx).weights()).also { detector = it }

    fun process(ctx: Context, m: IncomingMessage) {
        val prefs = Prefs(ctx)
        val db = RadarDb.get(ctx)
        // anotar "estoy viendo mensajes" sin escribir en disco por cada notificación (1 vez cada 20 s)
        val now0 = System.currentTimeMillis()
        pendingReads++
        if (now0 - lastFlush > 20_000L) { prefs.flushSeen(now0, pendingReads); pendingReads = 0; lastFlush = now0 }
        com.gorditaancha.radar.data.Remote.checkAsync(ctx)
        if (prefs.paused) return
        if (!m.isGroup && !prefs.includeChats) return
        if (m.isGroup) prefs.rememberGroup(m.group)
        if (m.group in db.excludedGroups()) return

        val hasImage = m.imageUri != null || m.picture != null
        // drops: anuncios con día/hora y ráfagas de mensajes ("está dropeando")
        var dropId: Long? = null
        if (m.isGroup) runCatching {
            if (DropTime.isDrop(m.text) && !Detector.isReaction(m.text)) dropId = Drops.onDropMessage(ctx, m.group, m.sender, m.text, m.time)
            Drops.onMessage(ctx, m.group, m.time, hasImage)
        }.onFailure { Log.w(TAG, "drops", it) }

        val det = detector(ctx)
        val raw = det.analyze(m.text)
        // tus gustos: suma o resta unos pocos puntos según lo que marcaste antes
        val (bonus, why) = com.gorditaancha.radar.engine.Taste.bonus(raw.terms(), m.sender) { db.taste(it) }
        val a = det.withBonus(raw, bonus, why)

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

        // Mensajes de seguido: lo que el vendedor manda después de un Spotter se cuelga de esa tarjeta
        if (m.sender != null && !Detector.isReaction(m.text)) {
            val sp = db.lastSpotterBy(m.group, m.sender, m.time - 6 * 3_600_000L)
            if (sp != null && FollowUps.belongs(sp.time, sp.text, sp.follow, m.time, m.text)) {
                db.addFollow(sp.id, m.time, m.text, a.score, a.terms())
                if (hasImage && sp.photo == null) Photos.save(ctx, m.imageUri, m.picture)?.let { db.setPhoto(sp.id, it) }
                Log.i(TAG, "mensaje de seguido colgado del spotter ${sp.id}")
                return
            }
        }

        if (!a.isOpportunity) {
            // foto suelta: la guardamos por si el texto de venta llega después
            if (hasImage) Photos.save(ctx, m.imageUri, m.picture)?.let { Photos.remember(m.group, m.sender, it, m.time) }
            return
        }

        // Mismo mensaje reenviado a varios grupos: una sola alerta, y anotamos dónde más apareció
        if (Text.normalize(m.text).length >= 12) {
            val prev = db.findByText(m.text, m.time - 48 * 3_600_000L)
            if (prev != null && prev.group != m.group) { db.addAlsoIn(prev.id, m.group); return }
        }

        val dedup = Deduper(db, cooldownMs = prefs.cooldownMin * 60_000L)
        val r = dedup.check(m.group, m.sender, m.text, a.topTerm(), m.time)
        if (r == DedupResult.DUPLICATE) return

        val shouldAlert = r == DedupResult.NEW && (a.spotter || a.priority.ordinal <= prefs.minAlert.ordinal)
        val opp = Opportunity(0, m.time, m.group, m.sender, m.text, a.score, a.priority.name,
            a.detectedSummary(), a.reasons.joinToString("\n"), "NUEVA", shouldAlert, a.spotter,
            phone = m.senderPhone ?: Contacts.phoneFor(ctx, m.senderContact), terms = a.terms().joinToString(","))
        val id = db.insertOpportunity(opp)
        dropId?.let { db.linkDrop(it, id) }
        // foto: la de este mensaje o la última que mandó el mismo vendedor en el grupo
        val photo = (if (hasImage) Photos.save(ctx, m.imageUri, m.picture) else null) ?: Photos.recent(m.group, m.sender, m.time)
        if (photo != null) db.setPhoto(id, photo)
        Log.i(TAG, "oportunidad ${a.priority} ${a.score} en ${m.group} (alerta=$shouldAlert)")

        if (shouldAlert) {
            val saved = opp.copy(id = id, photo = photo)
            Alerts.show(ctx, saved, a.priority)
            if (prefs.telegramReady) Telegram.sendOpportunity(prefs, saved, a.priority)
        }

        val now = System.currentTimeMillis()
        if (now - lastPrune > 6 * 3600_000L) { lastPrune = now; db.prune(now)
            runCatching { Photos.prune(ctx, db.opportunities(5000, "ALL").mapNotNull { it.photo }.toSet(), now) } }
    }

    /**
     * Aprende de un botón (1 = Me interesa, 2 = Hablarle, 4 = Descartar): ajusta tus gustos y,
     * si te interesó, empuja las posibles marcas nuevas de ese mensaje en las sugerencias.
     */
    fun learnFrom(ctx: Context, id: Long, kind: Int) {
        val db = RadarDb.get(ctx)
        if (!db.feedback(id, kind)) return
        if (kind == 4) return
        val o = db.opportunity(id) ?: return
        runCatching {
            val det = detector(ctx)
            Discovery.candidates(o.text, det.analyze(o.text), det.knownTerms)
                .forEach { db.boostTerm(it, if (kind == 2) 2 else 1, System.currentTimeMillis(), o.text) }
        }
    }

    fun priorityOf(o: Opportunity) = runCatching { Priority.valueOf(o.priority) }.getOrDefault(Priority.BAJA)
}
