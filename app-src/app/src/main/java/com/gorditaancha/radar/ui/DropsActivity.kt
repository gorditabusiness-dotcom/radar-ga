package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast
import com.gorditaancha.radar.data.Drop
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.DropTime
import com.gorditaancha.radar.service.Drops
import java.util.Calendar

/** Drops: los que vienen (con cuenta regresiva y aviso), los grupos dropeando ahora y los ajustes. */
class DropsActivity : Activity() {
    private lateinit var root: LinearLayout
    private val db by lazy { RadarDb.get(this) }
    private val prefs by lazy { Prefs(this) }
    private val tick = Runnable { render(); scheduleTick() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
    }

    override fun onResume() { super.onResume(); render(); scheduleTick() }
    override fun onPause() { super.onPause(); root.removeCallbacks(tick) }
    /** La cuenta regresiva se actualiza una vez por minuto (no gasta). */
    private fun scheduleTick() { root.removeCallbacks(tick); root.postDelayed(tick, 60_000L) }

    private fun render() {
        root.removeAllViews()
        root.addView(Ui.topBar(this, "DROPS", "Que no se te pase ninguno"))
        val now = System.currentTimeMillis()

        // --- dropeando ahora ---
        val live = Drops.live.filter { it.value > now - 30 * 60_000L }.keys.sorted()
        live.forEachIndexed { i, g ->
            val c = Ui.card(this, 16).apply {
                background = Ui.gradient(intArrayOf(Ui.alpha(Ui.ORANGE, 0.28f), Ui.SURFACE), Ui.dpf(context, 18f))
            }
            c.addView(Ui.row(this).apply {
                val fire = Ui.text(context, "🔥", 24f); addView(fire); Ui.pulse(fire)
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(context, 12), 0, 0, 0)
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    addView(Ui.text(context, g, 16f, Ui.TEXT, true))
                    addView(Ui.text(context, "Está dropeando ahora", 12.5f, Ui.ORANGE))
                })
                addView(Ui.button(context, "Entrar ›", primary = true) { openGroup(g) })
            })
            root.addView(c); Ui.enter(c, i)
        }

        // --- próximos ---
        val upcoming = db.drops(now - 2 * 3_600_000L)
        root.addView(Ui.sectionTitle(this, if (upcoming.isEmpty()) "Próximos" else "Próximos · ${upcoming.size}"))
        if (upcoming.isEmpty()) root.addView(Ui.card(this, 22).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(Ui.text(context, "⏰", 30f).apply { gravity = Gravity.CENTER })
            addView(Ui.text(context, "Cuando un grupo anuncie un drop o una preventa con día y hora (\"drop hoy 20hs\"), " +
                "aparece acá con cuenta regresiva y te aviso antes.", 13.5f, Ui.MUTED).apply {
                gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 8), 0, 0) })
        })
        upcoming.forEachIndexed { i, d -> root.addView(dropCard(d, now).also { Ui.enter(it, i + live.size) }) }
        root.addView(Ui.wideButton(this, "＋ Agendar un drop a mano") { addManual() })

        // --- ajustes ---
        val s = Ui.card(this)
        s.addView(Ui.label(this, "Aviso automático antes de cada drop", Ui.GOLD))
        s.addView(FlowLayout(this).apply {
            setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 4))
            listOf(-1 to "Apagado", 5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 hora").forEach { (m, l) ->
                addView(Ui.filterChip(context, l, prefs.dropRemind == m) { prefs.dropRemind = m; render() })
            }
        })
        s.addView(Ui.text(this, "Se programa solo cuando un mensaje dice la hora. Suena como alarma.", 12f, Ui.FAINT))
        s.addView(Ui.spacer(this, 14))
        s.addView(Ui.row(this).apply {
            addView(Ui.text(context, "Avisarme cuando un grupo está dropeando", 14f, Ui.TEXT).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            addView(android.widget.Switch(context).apply {
                isChecked = prefs.dropBurst; setOnCheckedChangeListener { _, v -> prefs.dropBurst = v }
            })
        })
        s.addView(Ui.text(this, "Si un grupo que anunció drop manda 6 mensajes en 10 minutos (o cualquier grupo larga 12 con fotos), te aviso.",
            12f, Ui.FAINT).apply { setPadding(0, Ui.dp(context, 4), 0, 0) })
        root.addView(s)
    }

    private fun dropCard(d: Drop, now: Long): LinearLayout {
        val soon = d.at - now in 0..3_600_000L
        val past = d.at < now - 5 * 60_000L
        val accent = when { past -> Ui.FAINT; soon -> Ui.ORANGE; else -> Ui.GOLD }
        val c = Ui.card(this, 16).apply {
            background = Ui.rounded(Ui.SURFACE, Ui.dpf(context, 18f), Ui.alpha(accent, 0.55f), 2)
            if (past) alpha = 0.6f
        }
        c.addView(Ui.row(this).apply {
            addView(Ui.text(context, d.group, 16f, Ui.TEXT, true).apply { maxLines = 1; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            val cd = Ui.chip(context, Drops.countdown(d.at, now), accent, filled = soon)
            addView(cd); if (soon) Ui.pulse(cd)
        })
        c.addView(Ui.text(this, Drops.whenLabel(d, now), 26f, accent).apply {
            typeface = Ui.spartan(context, 700); setPadding(0, Ui.dp(context, 6), 0, 0) })
        c.addView(Ui.text(this, d.text, 13f, Ui.MUTED).apply { maxLines = 3; setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 10)) })
        if (!past) {
            c.addView(Ui.label(this, "Avisarme"))
            c.addView(FlowLayout(this).apply {
                setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 6))
                listOf(-1 to "🔕 No", 0 to "Al empezar", 5 to "5 min antes", 15 to "15 min", 30 to "30 min", 60 to "1 h").forEach { (m, l) ->
                    addView(Ui.filterChip(context, if (m == d.remind && m >= 0) "⏰ $l" else l, d.remind == m) {
                        if (!d.hasTime && m >= 0) Toast.makeText(context, "Ese mensaje no dice la hora: tocá ✎ Hora y ponela", Toast.LENGTH_LONG).show()
                        Drops.setRemind(context, d.id, m); render()
                    })
                }
            })
        }
        c.addView(Ui.row(this).apply {
            addView(Ui.button(context, "Abrir grupo") { openGroup(d.group) })
            addView(Ui.button(context, "✎ Hora") { pickTime(d) })
            if (!past) addView(Ui.button(context, "⏰ Reloj") { clockAlarm(d) })
            addView(Ui.grow(context))
            addView(Ui.iconButton(context, "✕", 14f) { Drops.cancel(context, d.id); db.deleteDrop(d.id); render() })
        })
        d.oppId?.let { id -> Ui.clickable(c, Ui.dpf(this, 18f)) { startActivity(Intent(this, OpportunityActivity::class.java).putExtra("id", id)) } }
        return c
    }

    private fun openGroup(g: String) {
        startActivity(Intent(this, OpenChatActivity::class.java).putExtra("group", g))
    }

    /** Alarma en la app Reloj del celu (para los que prefieren su alarma de siempre). */
    private fun clockAlarm(d: Drop) {
        val c = Calendar.getInstance(DropTime.TZ).apply { timeInMillis = d.at - maxOf(d.remind, 0) * 60_000L }
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, c.get(Calendar.HOUR_OF_DAY))
            .putExtra(AlarmClock.EXTRA_MINUTES, c.get(Calendar.MINUTE))
            .putExtra(AlarmClock.EXTRA_MESSAGE, "Drop ${d.group}")
        runCatching { startActivity(i) }.onFailure { Toast.makeText(this, "No encontré la app Reloj", Toast.LENGTH_SHORT).show() }
    }

    private fun pickTime(d: Drop, onDone: (() -> Unit)? = null) {
        val c = Calendar.getInstance(DropTime.TZ).apply { timeInMillis = d.at }
        DatePickerDialog(this, { _, y, mo, day ->
            TimePickerDialog(this, { _, h, mi ->
                c.set(y, mo, day, h, mi, 0)
                db.setDropTime(d.id, c.timeInMillis, true)
                db.drop(d.id)?.let { Drops.cancel(this, it.id); Drops.schedule(this, it) }
                onDone?.invoke(); render()
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun addManual() {
        val groups = prefs.knownGroups()
        val input = Ui.input(this, "", "Grupo")
        val box = Ui.column(this, 20).apply {
            addView(input)
            if (groups.isNotEmpty()) addView(Ui.scroll(context, FlowLayout(context).apply {
                groups.take(40).forEach { g -> addView(Ui.chip(context, g, Ui.CHROME, size = 12f).apply {
                    Ui.clickable(this, Ui.dpf(context, 20f)) { input.setText(g) } }) }
            }).apply { layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(context, 180)) })
        }
        AlertDialog.Builder(this).setTitle("¿Qué grupo dropea?").setView(box)
            .setPositiveButton("Elegir día y hora") { _, _ ->
                val g = input.text.toString().trim().ifEmpty { "Drop" }
                val start = Calendar.getInstance(DropTime.TZ).apply { add(Calendar.HOUR_OF_DAY, 1); set(Calendar.MINUTE, 0) }.timeInMillis
                val id = db.addDrop(g, start, maxOf(prefs.dropRemind, 0))
                db.drop(id)?.let { pickTime(it) }
            }.setNegativeButton("Cancelar", null).show()
    }
}
