package com.gorditaancha.radar.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Switch
import com.gorditaancha.radar.alert.Alerts
import com.gorditaancha.radar.data.Opportunity
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.Detector
import com.gorditaancha.radar.service.WhatsAppListener
import java.util.Calendar

/** Pantalla principal: estado del radar, estadísticas y oportunidades detectadas. */
class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private var filter: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Alerts.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        root = Ui.column(this)
        setContentView(Ui.scroll(this, root))
    }

    override fun onResume() {
        super.onResume(); render()
        com.gorditaancha.radar.data.Remote.checkAsync(this) { runOnUiThread { if (!isFinishing) render() } }
    }

    private fun hasNotificationAccess(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, WhatsAppListener::class.java).flattenToString()
        return flat.split(":").any { it == me }
    }

    private fun buttons(vararg b: View) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(Ui.row(this@MainActivity).apply { b.forEach { addView(it) } })
    }

    private fun render() {
        root.removeAllViews()
        val prefs = Prefs(this)
        val db = RadarDb.get(this)
        root.addView(Ui.title(this, "RADAR · GORDITA ANCHA"))

        com.gorditaancha.radar.data.Remote.pendingUpdate(this)?.let { u ->
            val c = Ui.card(this)
            c.addView(Ui.text(this, "✨ Versión nueva: ${u.versionName}", 16f, Ui.GOLD, true))
            if (u.notes.isNotBlank()) c.addView(Ui.text(this, u.notes, 13f, Ui.MUTED))
            c.addView(Ui.button(this, "Actualizar", true) { startActivity(Intent(this, UpdateActivity::class.java)) })
            root.addView(c)
        }

        // --- estado ---
        val status = Ui.card(this)
        val access = hasNotificationAccess()
        val (label, color) = when {
            !access -> "⚠️ Falta darle acceso a las notificaciones" to Ui.RED
            prefs.paused -> "⏸ Radar en pausa" to Ui.ORANGE
            else -> "● Radar activo" to Ui.GOLD
        }
        status.addView(Ui.text(this, label, 17f, color, true))
        val last = prefs.lastSeenAt
        status.addView(Ui.text(this, if (last == 0L) "Todavía no llegó ningún mensaje de WhatsApp."
            else "Último mensaje leído: ${Alerts.time(last)}", 13f, Ui.MUTED))
        if (!access) status.addView(Ui.button(this, "Dar acceso a notificaciones", true) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        status.addView(Switch(this).apply {
            text = "Pausar el radar"; setTextColor(Ui.TEXT); isChecked = prefs.paused
            setOnCheckedChangeListener { _, v -> prefs.paused = v; render() }
        })
        root.addView(status)

        // --- estadísticas ---
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
        val st = db.stats(cal.timeInMillis)
        val stats = Ui.card(this)
        stats.addView(Ui.text(this, "HOY", 12f, Ui.MUTED, true))
        stats.addView(Ui.text(this, "🔴 ${st["hoy_ALTA"] ?: 0} alta   🟠 ${st["hoy_MEDIA"] ?: 0} media   🟡 ${st["hoy_BAJA"] ?: 0} baja", 16f))
        stats.addView(Ui.text(this, "Total: ${st["NUEVA"] ?: 0} sin revisar · ${st["INTERESA"] ?: 0} interesan · " +
            "${st["REVISADA"] ?: 0} revisadas · ${st["DESCARTADA"] ?: 0} descartadas", 13f, Ui.MUTED))
        st.keys.firstOrNull { it.startsWith("top:") }?.let {
            stats.addView(Ui.text(this, "Grupo con más oportunidades: ${it.removePrefix("top:")} (${st[it]})", 13f, Ui.MUTED))
        }
        root.addView(stats)

        val nSug = db.suggestions().size
        root.addView(buttons(
            Ui.button(this, "Palabras clave") { startActivity(Intent(this, KeywordsActivity::class.java)) },
            Ui.button(this, if (nSug > 0) "Marcas nuevas ($nSug)" else "Marcas nuevas", nSug > 0) {
                startActivity(Intent(this, SuggestionsActivity::class.java)) },
            Ui.button(this, "Probar un mensaje") { tryMessage() },
            Ui.button(this, "Ajustes") { startActivity(Intent(this, SettingsActivity::class.java)) },
        ))

        // --- filtros e historial ---
        root.addView(Ui.text(this, "OPORTUNIDADES", 12f, Ui.MUTED, true).apply { setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 6)) })
        fun f(lbl: String, v: String?) = Ui.button(this, lbl, filter == v) { filter = v; render() }
        root.addView(buttons(f("Todas", null), f("Sin revisar", "NUEVA"), f("Interesan", "INTERESA"),
            f("Revisadas", "REVISADA"), f("Descartadas", "DESCARTADA")))

        val list = db.opportunities(200, filter)
        if (list.isEmpty()) root.addView(Ui.text(this, "Nada por acá todavía.", 14f, Ui.MUTED))
        list.forEach { root.addView(itemView(it)) }
    }

    private fun itemView(o: Opportunity): View = Ui.card(this).apply {
        val head = "${o.priority} · ${o.group}"
        addView(Ui.text(context, head, 14f, Ui.priorityColor(o.priority), true))
        addView(Ui.text(context, "${o.sender ?: ""} · ${Alerts.time(o.time)}" +
            (if (o.status != "NUEVA") " · ${o.status.lowercase()}" else ""), 12f, Ui.MUTED))
        addView(Ui.text(context, o.text.take(220), 14f))
        addView(Ui.text(context, "Detectado: ${o.detected}", 12f, Ui.GOLD))
        if (o.status == "DESCARTADA") alpha = 0.5f
        setOnClickListener { detail(o) }
    }

    private fun detail(o: Opportunity) {
        val body = Ui.column(this, 20)
        body.addView(Ui.text(this, "${o.sender ?: ""} · ${Alerts.time(o.time)}", 12f, Ui.MUTED))
        body.addView(Ui.text(this, o.text, 15f))
        body.addView(Ui.text(this, "\nPuntaje: ${o.score}\n${o.reasons}", 13f, Ui.GOLD))
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("${o.priority} · ${o.group}")
            .setView(Ui.scroll(this, body))
            .setPositiveButton("Abrir grupo") { _, _ ->
                RadarDb.get(this).setStatus(o.id, if (o.status == "NUEVA") "REVISADA" else o.status)
                startActivity(Intent(this, OpenChatActivity::class.java).putExtra("group", o.group))
            }
            .setNeutralButton("Descartar") { _, _ -> RadarDb.get(this).setStatus(o.id, "DESCARTADA"); render() }
            .setNegativeButton("Me interesa") { _, _ -> RadarDb.get(this).setStatus(o.id, "INTERESA"); render() }
            .create()
        dlg.show()
    }

    /** Pegás un mensaje y ves qué haría el radar: ideal para ajustar palabras. */
    private fun tryMessage() {
        val input = Ui.input(this, "", "Pegá acá un mensaje de un grupo", multiline = true)
        val box = Ui.column(this, 20).apply { addView(input) }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Probar un mensaje")
            .setView(box)
            .setPositiveButton("Analizar") { _, _ ->
                val prefs = Prefs(this)
                val a = Detector(RadarDb.get(this).keywords(), prefs.thresholds).analyze(input.text.toString())
                val res = if (a.isOpportunity) "Prioridad ${a.priority.label} (${a.score} pts)\n\n${a.reasons.joinToString("\n")}"
                else "No es oportunidad (${a.score} pts).\n\n${a.reasons.joinToString("\n").ifBlank { "No encontró palabras conocidas." }}"
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Resultado").setMessage(res).setPositiveButton("OK", null).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
