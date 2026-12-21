package com.gorditaancha.radar.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.gorditaancha.radar.alert.Alerts
import com.gorditaancha.radar.data.Opportunity
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.data.Remote
import com.gorditaancha.radar.engine.Detector
import com.gorditaancha.radar.service.Watchdog
import com.gorditaancha.radar.service.WhatsAppListener
import java.util.Calendar

/** Pantalla principal: tablero con el radar, números del día y oportunidades. */
class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private var filter: String? = null
    private var animateList = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Alerts.createChannels(this)
        Watchdog.createChannel(this)
        Watchdog.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        root = Ui.column(this, 18)
        Ui.screen(this, Ui.scroll(this, root))
    }

    override fun onResume() {
        super.onResume()
        Watchdog.rebind(this)
        animateList = true
        render()
        Remote.checkAsync(this) { runOnUiThread { if (!isFinishing) render() } }
    }

    private fun render() {
        root.removeAllViews()
        val prefs = Prefs(this)
        val db = RadarDb.get(this)

        root.addView(header())

        Remote.pendingUpdate(this)?.let { u ->
            val c = Ui.card(this).apply {
                background = Ui.rounded(Ui.alpha(Ui.GOLD, 0.08f), Ui.dpf(context, 18f), Ui.alpha(Ui.GOLD, 0.5f), 2)
            }
            c.addView(Ui.label(this, "Versión nueva disponible", Ui.GOLD))
            c.addView(Ui.text(this, "Radar ${u.versionName}", 18f, Ui.TEXT).apply { typeface = Ui.spartan(context, 700) })
            if (u.notes.isNotBlank()) c.addView(Ui.text(this, u.notes, 13f, Ui.MUTED))
            c.addView(Ui.spacer(this, 8))
            c.addView(Ui.button(this, "Actualizar ahora", true) { startActivity(Intent(this, UpdateActivity::class.java)) })
            root.addView(c)
        }

        root.addView(hero(prefs))
        root.addView(statsRow(db))
        root.addView(actions(db))

        // --- oportunidades ---
        val nSpot = db.countSpotter()
        root.addView(Ui.sectionTitle(this, "Oportunidades"))
        fun f(lbl: String, v: String?) = Ui.filterChip(this, lbl, filter == v) { filter = v; animateList = true; render() }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; clipToPadding = false
            addView(Ui.row(this@MainActivity).apply {
                addView(f("Todas", null))
                addView(f(if (nSpot > 0) "🎯 Spotter · $nSpot" else "🎯 Spotter", "SPOTTER"))
                addView(f("Sin ver", "NUEVA"))
                addView(f("Me interesan", "INTERESA"))
                addView(f("Vistas", "REVISADA"))
                addView(f("Descartadas", "DESCARTADA"))
            })
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = Ui.dp(context, 12) }
        })

        val list = db.opportunities(150, filter)
        if (list.isEmpty()) root.addView(empty())
        list.forEachIndexed { i, o ->
            val v = itemView(o)
            root.addView(v)
            if (animateList) Ui.enter(v, i)
        }
        animateList = false
        root.addView(Ui.text(this, "Todo se procesa dentro de este celular. Radar nunca escribe en WhatsApp.", 11f, Ui.FAINT).apply {
            gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 18), 0, Ui.dp(context, 8))
        })
    }

    // ---------- encabezado ----------
    private fun header(): View = Ui.row(this).apply {
        setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 16))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.chromeText(context, "RADAR", 30f).apply { letterSpacing = 0.14f })
            addView(Ui.label(context, "Gordita Ancha", Ui.GOLD, 9f).apply {
                setPadding(Ui.dp(context, 2), Ui.dp(context, 2), 0, 0)
            })
        })
        addView(Ui.grow(context))
        addView(Ui.iconButton(context, "⚙", 18f) { startActivity(Intent(context, SettingsActivity::class.java)) })
    }

    // ---------- radar + estado ----------
    private fun hero(prefs: Prefs): View {
        val access = Watchdog.hasAccess(this)
        val connected = WhatsAppListener.connected
        val (state, color) = when {
            !access -> "SIN ACCESO" to Ui.RED
            prefs.paused -> "EN PAUSA" to Ui.ORANGE
            !connected -> "CONECTANDO" to Ui.ORANGE
            else -> "ACTIVO" to Ui.GOLD
        }
        val card = Ui.card(this, 16).apply {
            background = Ui.gradient(intArrayOf(android.graphics.Color.parseColor("#17171C"), android.graphics.Color.parseColor("#0F0F12")),
                Ui.dpf(context, 22f)).apply { setStroke(2, Ui.BORDER) }
        }
        val row = Ui.row(this)
        val radar = RadarView(this).apply {
            tint = color; running = access && !prefs.paused
            blips = blips()
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 128), Ui.dp(context, 128))
        }
        row.addView(radar)
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 16), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        info.addView(Ui.row(this).apply {
            addView(View(context).apply {
                background = Ui.rounded(color, 100f)
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 8), Ui.dp(context, 8)).apply { rightMargin = Ui.dp(context, 8) }
            })
            addView(Ui.label(context, state, color, 10f))
        })
        val groups = (prefs.knownGroups().toSet() - RadarDb.get(this).excludedGroups()).size
        info.addView(Ui.text(this, if (groups > 0) "Vigilando $groups grupos" else "Esperando mensajes", 19f).apply {
            typeface = Ui.spartan(context, 700); setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 2))
        })
        val read = prefs.readToday()
        info.addView(Ui.text(this, "${fmt(read)} mensajes leídos hoy", 13f, Ui.MUTED))
        info.addView(Ui.text(this, "Último: ${Ui.ago(prefs.lastSeenAt)}", 13f, Ui.MUTED))
        row.addView(info)
        card.addView(row)

        card.addView(Ui.spacer(this, 12))
        if (!access) {
            card.addView(Ui.text(this, "Android no le está dando las notificaciones de WhatsApp al radar. Sin esto no ve nada.", 13f, Ui.TEXT))
            card.addView(Ui.spacer(this, 8))
            card.addView(Ui.wideButton(this, "Dar acceso a notificaciones", true) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            })
        } else {
            card.addView(Ui.row(this).apply {
                addView(Ui.button(context, if (prefs.paused) "▶  Reanudar" else "❚❚  Pausar", prefs.paused) {
                    prefs.paused = !prefs.paused; render()
                }.apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = 0 })
            })
        }
        return card
    }

    private fun blips(): List<RadarView.Blip> {
        val now = System.currentTimeMillis()
        return RadarDb.get(this).opportunities(40, null, now - 24 * 3_600_000L).map { o ->
            val age = (now - o.time) / (24f * 3_600_000f)
            RadarView.Blip(
                angle = ((o.id * 137.5) % 360).toFloat(),
                radius = 0.25f + 0.65f * age.coerceIn(0f, 1f),
                color = if (o.spotter) Ui.GOLD else Ui.priorityColor(o.priority),
                strength = (1f - age).coerceIn(0.25f, 1f),
            )
        }
    }

    // ---------- números del día ----------
    private fun statsRow(db: RadarDb): View {
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
        val st = db.stats(cal.timeInMillis)
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(Ui.sectionTitle(this, "Hoy").apply { setPadding(Ui.dp(context, 2), Ui.dp(context, 8), 0, Ui.dp(context, 10)) })
        val row = Ui.row(this)
        listOf(
            Triple("Spotter", st["hoy_SPOTTER"] ?: 0, Ui.GOLD),
            Triple("Alta", st["hoy_ALTA"] ?: 0, Ui.RED),
            Triple("Media", st["hoy_MEDIA"] ?: 0, Ui.ORANGE),
            Triple("Baja", st["hoy_BAJA"] ?: 0, Ui.YELLOW),
        ).forEachIndexed { i, (lbl, n, color) ->
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 12))
                background = Ui.rounded(Ui.SURFACE, Ui.dpf(context, 16f), if (n > 0) Ui.alpha(color, 0.45f) else Ui.BORDER, 2)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i < 3) rightMargin = Ui.dp(context, 8)
                }
                addView(Ui.text(context, n.toString(), 28f, if (n > 0) color else Ui.FAINT).apply {
                    typeface = Ui.spartan(context, 700); includeFontPadding = false
                })
                addView(Ui.label(context, lbl, Ui.MUTED, 8.5f).apply { setPadding(0, Ui.dp(context, 4), 0, 0) })
            })
        }
        wrap.addView(row)
        val tot = "${st["NUEVA"] ?: 0} sin ver · ${st["INTERESA"] ?: 0} te interesan · ${st["DESCARTADA"] ?: 0} descartadas"
        wrap.addView(Ui.text(this, tot, 12f, Ui.MUTED).apply { setPadding(Ui.dp(context, 2), Ui.dp(context, 10), 0, 0) })
        st.keys.firstOrNull { it.startsWith("top:") }?.let {
            wrap.addView(Ui.text(this, "Grupo que más te trae: ${it.removePrefix("top:")} (${st[it]})", 12f, Ui.MUTED)
                .apply { setPadding(Ui.dp(context, 2), Ui.dp(context, 2), 0, 0) })
        }
        return wrap
    }

    // ---------- accesos rápidos ----------
    private fun actions(db: RadarDb): View {
        val nSug = db.suggestions().size
        val row = Ui.row(this).apply { setPadding(0, Ui.dp(context, 14), 0, 0) }
        fun tile(glyph: String, lbl: String, badge: Int, last: Boolean = false, go: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(context, 6), Ui.dp(context, 14), Ui.dp(context, 6), Ui.dp(context, 12))
            background = Ui.rounded(Ui.SURFACE, Ui.dpf(context, 16f), if (badge > 0) Ui.alpha(Ui.GOLD, 0.6f) else Ui.BORDER, 2)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (!last) rightMargin = Ui.dp(context, 8)
            }
            addView(Ui.text(context, glyph, 20f, Ui.GOLD).apply { gravity = Gravity.CENTER })
            addView(Ui.text(context, lbl, 12.5f, Ui.TEXT).apply {
                typeface = Ui.spartan(context, 600); gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(0, Ui.dp(context, 4), 0, 0)
            })
            if (badge > 0) addView(Ui.chip(context, "$badge nuevas", Ui.GOLD, filled = true, size = 9.5f).apply {
                (layoutParams ?: LinearLayout.LayoutParams(-2, -2)).let { lp -> layoutParams = lp }
                setPadding(Ui.dp(context, 7), Ui.dp(context, 1), Ui.dp(context, 7), Ui.dp(context, 1))
            })
            Ui.clickable(this, Ui.dpf(context, 16f)) { go() }
        }
        row.addView(tile("◎", "Palabras", 0) { startActivity(Intent(this, KeywordsActivity::class.java)) })
        row.addView(tile("✦", "Marcas nuevas", nSug) { startActivity(Intent(this, SuggestionsActivity::class.java)) })
        row.addView(tile("⌕", "Probar", 0, last = true) { tryMessage() })
        return row
    }

    // ---------- tarjeta de oportunidad ----------
    private fun itemView(o: Opportunity): View {
        val color = if (o.spotter) Ui.GOLD else Ui.priorityColor(o.priority)
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(Ui.SURFACE, Ui.dpf(context, 18f),
                if (o.spotter) Ui.alpha(Ui.GOLD, 0.55f) else Ui.BORDER, if (o.spotter) 3 else 2)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = Ui.dp(context, 10) }
            if (o.status == "DESCARTADA") tag = "dim"
            alpha = if (o.status == "DESCARTADA") 0.45f else 1f
        }
        // barra de color a la izquierda
        outer.addView(View(this).apply {
            background = Ui.rounded(color, Ui.dpf(context, 4f))
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 4), ViewGroup.LayoutParams.MATCH_PARENT).apply {
                setMargins(Ui.dp(context, 8), Ui.dp(context, 14), 0, Ui.dp(context, 14))
            }
        })
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 16), Ui.dp(context, 14))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        c.addView(Ui.row(this).apply {
            addView(Ui.chip(context, if (o.spotter) "🎯 SPOTTER" else o.priority, color, filled = true))
            addView(Ui.text(context, o.group, 14.5f, Ui.TEXT).apply {
                typeface = Ui.spartan(context, 700); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(Ui.dp(context, 8), 0, Ui.dp(context, 8), 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (o.status == "NUEVA") addView(View(context).apply {
                background = Ui.rounded(Ui.GOLD, 100f)
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 7), Ui.dp(context, 7)).apply { rightMargin = Ui.dp(context, 6) }
            })
            addView(Ui.text(context, Ui.ago(o.time), 11.5f, Ui.MUTED))
        })
        val sender = o.sender?.takeIf { it != o.group }
        if (sender != null) c.addView(Ui.text(this, sender, 12f, Ui.MUTED).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, Ui.dp(context, 6), 0, 0)
        })
        val textRow = Ui.row(this).apply { gravity = Gravity.TOP }
        textRow.addView(Ui.text(this, o.text, 14f, Ui.TEXT).apply {
            maxLines = 3; ellipsize = TextUtils.TruncateAt.END; setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        com.gorditaancha.radar.service.Photos.load(o.photo)?.let { bmp ->
            textRow.addView(Ui.photo(this, bmp, 64, 12f).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 64), Ui.dp(context, 64)).apply {
                    leftMargin = Ui.dp(context, 10); topMargin = Ui.dp(context, 8)
                }
            })
        }
        c.addView(textRow)
        val tags = FlowLayout(this)
        o.detected.split(" + ").filter { it.isNotBlank() }.forEach { tags.addView(Ui.chip(this, it, Ui.CHROME, size = 10f)) }
        val also = o.alsoIn?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        if (also.isNotEmpty()) tags.addView(Ui.chip(this, "↻ +${also.size} grupos", Ui.MUTED, size = 10f))
        if (o.status != "NUEVA") tags.addView(Ui.chip(this, Ui.statusLabel(o.status), Ui.statusColor(o.status), size = 10f))
        c.addView(tags)
        outer.addView(c)
        Ui.clickable(outer, Ui.dpf(this, 18f)) {
            startActivity(Intent(this, OpportunityActivity::class.java).putExtra("id", o.id))
        }
        return outer
    }

    private fun empty(): View = Ui.card(this, 24).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(Ui.text(context, "◎", 30f, Ui.FAINT).apply { gravity = Gravity.CENTER })
        addView(Ui.text(context, when (filter) {
            "SPOTTER" -> "Todavía nada de Spotter. Cargá tus palabras más importantes en Palabras › Spotter."
            null -> "Todavía no hay oportunidades. El radar avisa apenas aparezca algo."
            else -> "Nada por acá."
        }, 14f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 8), 0, 0) })
    }

    /** Pegás un mensaje y ves qué haría el radar: ideal para ajustar palabras. */
    private fun tryMessage() {
        val input = Ui.input(this, "", "Pegá acá un mensaje de un grupo", multiline = true)
        val result = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val box = Ui.column(this, 20).apply {
            addView(Ui.chromeText(context, "PROBAR MENSAJE", 15f).apply { setPadding(0, 0, 0, Ui.dp(context, 12)) })
            addView(input); addView(result)
        }
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_NoActionBar)
            .setView(Ui.scroll(this, box)).create()
        box.addView(Ui.row(this).apply {
            addView(Ui.button(context, "Analizar", true) {
                val a = Detector(RadarDb.get(context).keywords(), Prefs(context).thresholds).analyze(input.text.toString())
                result.removeAllViews()
                val color = when { a.spotter -> Ui.GOLD; a.isOpportunity -> Ui.priorityColor(a.priority.label); else -> Ui.FAINT }
                result.addView(Ui.row(context).apply {
                    addView(Ui.chip(context, when { a.spotter -> "🎯 SPOTTER"; a.isOpportunity -> a.priority.label; else -> "NO AVISA" },
                        color, filled = true, size = 12f))
                    addView(Ui.text(context, "  ${a.score} pts", 14f, Ui.MUTED))
                })
                result.addView(Ui.text(context, a.reasons.joinToString("\n").ifBlank { "No encontró palabras conocidas." }, 13f, Ui.TEXT)
                    .apply { setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 10)) })
            })
            addView(Ui.button(context, "Cerrar") { dlg.dismiss() })
        })
        dlg.window?.setBackgroundDrawable(Ui.rounded(Ui.SURFACE, Ui.dpf(this, 22f), Ui.BORDER, 2))
        dlg.show()
    }

    private fun fmt(n: Int) = String.format(java.util.Locale("es", "AR"), "%,d", n)
}
