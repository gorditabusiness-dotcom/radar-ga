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

/** Pantalla principal: tablero con el radar, números del día y oportunidades. */
class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var undoBar: LinearLayout
    private val hideUndo = Runnable { undoBar.animate().alpha(0f).setDuration(200).withEndAction { undoBar.visibility = View.GONE }.start() }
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
        val frame = android.widget.FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        frame.addView(Ui.scroll(this, root), android.widget.FrameLayout.LayoutParams(-1, -1))
        undoBar = Ui.row(this).apply {
            setPadding(Ui.dp(context, 18), Ui.dp(context, 6), Ui.dp(context, 8), Ui.dp(context, 6))
            background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(context, 16f), Ui.BORDER, 2)
            elevation = Ui.dpf(context, 8f)
            visibility = View.GONE
        }
        frame.addView(undoBar, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(Ui.dp(this@MainActivity, 14), 0, Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 18))
        })
        Ui.screen(this, frame)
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

        com.gorditaancha.radar.RadarApp.lastCrash(this)?.let { report ->
            val c = Ui.card(this).apply {
                background = Ui.rounded(Ui.alpha(Ui.RED, 0.10f), Ui.dpf(context, 18f), Ui.alpha(Ui.RED, 0.6f), 2)
            }
            c.addView(Ui.label(this, "La app se cerró por un error", Ui.RED))
            c.addView(Ui.text(this, "Copiá el informe y pasámelo así lo arreglo. No incluye mensajes de WhatsApp.", 13f, Ui.TEXT)
                .apply { setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 10)) })
            c.addView(Ui.row(this).apply {
                addView(Ui.button(context, "Copiar informe", true) {
                    getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Radar informe", report))
                    android.widget.Toast.makeText(context, "Informe copiado", android.widget.Toast.LENGTH_SHORT).show()
                })
                addView(Ui.button(context, "Ocultar") { com.gorditaancha.radar.RadarApp.clearCrash(context); render() })
            })
            root.addView(c)
        }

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

        val counts = db.unseenCounts()
        statusIndex = root.childCount
        root.addView(statusBar(prefs, counts.values.sum()))
        root.addView(unseenTiles(counts))
        root.addView(actions(db))
        dropsStrip(db)?.let { root.addView(it) }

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
        if (list.isNotEmpty() && Prefs(this).swipeHintShown < 3) {
            root.addView(Ui.text(this, "Tip: deslizá una tarjeta ← para descartarla o → para abrirla", 12f, Ui.MUTED).apply {
                gravity = Gravity.CENTER; setPadding(0, 0, 0, Ui.dp(context, 10))
            })
        }
        list.forEachIndexed { i, o ->
            lateinit var sw: SwipeCard
            sw = SwipeCard(this, itemView(o),
                onLeft = { swipeDiscard(o, sw) },
                onRight = { Prefs(this).swipeHintShown += 1; startActivity(Intent(this, OpportunityActivity::class.java).putExtra("id", o.id)) })
            root.addView(sw)
            if (animateList) Ui.enter(sw, i)
        }
        animateList = false
        root.addView(Ui.text(this, "Todo se procesa dentro de este celular. Radar nunca escribe en WhatsApp.", 11f, Ui.FAINT).apply {
            gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 18), 0, Ui.dp(context, 8))
        })
    }

    // ---------- encabezado ----------
    private fun header(): View = Ui.row(this).apply {
        setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 16))
        // logo redondo con aro dorado
        addView(android.widget.ImageView(context).apply {
            setImageResource(com.gorditaancha.radar.R.drawable.logo_avatar)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            val sz = Ui.dp(context, 48)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply { rightMargin = Ui.dp(context, 12) }
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) }
            }
            foreground = Ui.rounded(android.graphics.Color.TRANSPARENT, 999f, Ui.GOLD, Ui.dp(context, 2))
            Ui.popIn(this)
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.chromeText(context, "SPOTTER", 26f).apply { letterSpacing = 0.12f; shimmer = true })
            addView(Ui.label(context, "PILCHERO", Ui.GOLD, 10f).apply {
                letterSpacing = 0.5f
                setPadding(Ui.dp(context, 2), Ui.dp(context, 2), 0, 0)
            })
        })
        addView(Ui.grow(context))
        addView(Ui.iconButton(context, "⌕", 18f) { tryMessage() }.apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = Ui.dp(context, 8) })
        addView(Ui.iconButton(context, "⚙", 18f) { startActivity(Intent(context, SettingsActivity::class.java)) })
    }

    // ---------- drops que vienen ----------
    private fun dropsStrip(db: RadarDb): View? {
        val now = System.currentTimeMillis()
        val live = com.gorditaancha.radar.service.Drops.live.filter { it.value > now - 30 * 60_000L }.keys
        val next = db.drops(now - 30 * 60_000L, now + 36 * 3_600_000L).take(3)
        if (live.isEmpty() && next.isEmpty()) return null
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 12))
            background = Ui.gradient(intArrayOf(Ui.alpha(Ui.ORANGE, 0.22f), Ui.SURFACE), Ui.dpf(context, 16f))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = Ui.dp(context, 8) }
        }
        col.addView(Ui.label(this, "🔥 Drops", Ui.ORANGE))
        live.forEach { g -> col.addView(Ui.row(this).apply {
            setPadding(0, Ui.dp(context, 8), 0, 0)
            addView(Ui.text(context, g, 14f, Ui.TEXT, true).apply { maxLines = 1; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            val ch = Ui.chip(context, "DROPEANDO", Ui.ORANGE, filled = true); addView(ch); Ui.pulse(ch)
        }) }
        next.forEach { d -> col.addView(Ui.row(this).apply {
            setPadding(0, Ui.dp(context, 8), 0, 0)
            addView(Ui.text(context, (if (d.remind >= 0) "⏰ " else "") + d.group, 14f, Ui.TEXT, true).apply {
                maxLines = 1; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            addView(Ui.text(context, com.gorditaancha.radar.service.Drops.whenLabel(d, now) + " · " +
                com.gorditaancha.radar.service.Drops.countdown(d.at, now), 12.5f, Ui.MUTED))
        }) }
        Ui.clickable(col, Ui.dpf(this, 16f)) { startActivity(Intent(this, DropsActivity::class.java)) }
        return col
    }

    // ---------- barra de estado ----------
    private fun statusBar(prefs: Prefs, unseen: Int): View {
        val access = Watchdog.hasAccess(this)
        val connected = WhatsAppListener.connected
        val (state, color) = when {
            !access -> "RADAR CIEGO" to Ui.RED
            prefs.paused -> "EN PAUSA" to Ui.ORANGE
            !connected -> "RECONECTANDO" to Ui.ORANGE
            unseen > 0 -> "ACTIVO · $unseen SIN VER" to Ui.GOLD
            else -> "ACTIVO · AL DÍA" to Ui.GOLD
        }
        val bar = Ui.row(this).apply {
            setPadding(Ui.dp(context, 12), Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10))
            background = Ui.rounded(if (!access) Ui.alpha(Ui.RED, 0.12f) else Ui.SURFACE, Ui.dpf(context, 18f),
                Ui.alpha(color, if (!access) 0.8f else 0.35f), 2)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dp(context, 4) }
        }
        bar.addView(RadarView(this).apply {
            tint = color; running = access && !prefs.paused
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 38), Ui.dp(context, 38))
        })
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 8), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        col.addView(Ui.label(this, state, color, 10f))
        col.addView(Ui.text(this, if (!access) "No está leyendo WhatsApp. Tocá acá para darle acceso."
            else "Último mensaje ${Ui.ago(prefs.lastSeenAt)} · ${fmt(prefs.readToday())} leídos hoy", 12f,
            if (!access) Ui.TEXT else Ui.MUTED).apply { setPadding(0, Ui.dp(context, 3), 0, 0) })
        bar.addView(col)
        if (!access) {
            Ui.clickable(bar, Ui.dpf(this, 18f)) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            Ui.pulse(bar)
        } else {
            bar.addView(Ui.iconButton(this, if (prefs.paused) "▶" else "❚❚", 13f) {
                prefs.paused = !prefs.paused; render()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36))
                if (prefs.paused) { setTextColor(Ui.BG); background = Ui.rounded(Ui.ORANGE, Ui.dpf(context, 18f)) }
            })
        }
        return bar
    }

    // ---------- lo que queda sin ver ----------
    private val lastCounts = HashMap<String, Int>()

    private fun unseenTiles(counts: Map<String, Int>): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(Ui.sectionTitle(this, "Sin ver"))
        val row = Ui.row(this)
        listOf(
            Triple("SPOTTER", "◎", Ui.GOLD), Triple("ALTA", "▲", Ui.RED),
            Triple("MEDIA", "◆", Ui.ORANGE), Triple("BAJA", "●", Ui.YELLOW),
        ).forEachIndexed { i, (key, glyph, color) ->
            val n = counts[key] ?: 0
            val selected = filter == "P:$key"
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 10))
                background = Ui.rounded(if (selected) Ui.alpha(color, 0.16f) else Ui.SURFACE, Ui.dpf(context, 16f),
                    when { selected -> color; n > 0 -> Ui.alpha(color, 0.5f); else -> Ui.BORDER }, if (selected) 3 else 2)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (i < 3) rightMargin = Ui.dp(context, 8) }
            }
            val icon = Ui.text(this, glyph, 14f, if (n > 0) color else Ui.FAINT).apply { gravity = android.view.Gravity.CENTER }
            tile.addView(icon)
            val num = Ui.text(this, n.toString(), 30f, if (n > 0) color else Ui.FAINT).apply {
                typeface = Ui.spartan(context, 700); includeFontPadding = false
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(context, 4) }
            }
            tile.addView(num)
            tile.addView(Ui.label(this, if (key == "SPOTTER") "Spotter" else key.lowercase(), Ui.MUTED, 8.5f).apply {
                gravity = android.view.Gravity.CENTER; setPadding(0, Ui.dp(context, 5), 0, 0)
                layoutParams = LinearLayout.LayoutParams(-1, -2)
            })
            // número que baja en vivo cuando ves oportunidades
            val before = lastCounts[key]
            if (before != null && before != n) Ui.countTo(num, before, n)
            lastCounts[key] = n
            if (n > 0) Ui.breathe(icon)
            Ui.clickable(tile, Ui.dpf(this, 16f)) {
                filter = if (selected) null else "P:$key"; animateList = true; render()
            }
            row.addView(tile)
        }
        wrap.addView(row)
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
            if (badge > 0) addView(Ui.chip(context, "$badge " + (if (lbl == "Drops") "próx." else "nuevas"), Ui.GOLD, filled = true, size = 9.5f).apply {
                (layoutParams ?: LinearLayout.LayoutParams(-2, -2)).let { lp -> layoutParams = lp }
                setPadding(Ui.dp(context, 7), Ui.dp(context, 1), Ui.dp(context, 7), Ui.dp(context, 1))
            })
            Ui.clickable(this, Ui.dpf(context, 16f)) { go() }
        }
        row.addView(tile("◎", "Palabras", 0) { startActivity(Intent(this, KeywordsActivity::class.java)) })
        row.addView(tile("✦", "Marcas", nSug) { startActivity(Intent(this, SuggestionsActivity::class.java)) })
        row.addView(tile("♡", "Gustos", 0) { startActivity(Intent(this, TasteActivity::class.java)) })
        val nDrops = db.drops(System.currentTimeMillis(), System.currentTimeMillis() + 7 * 86_400_000L).size
        row.addView(tile("🔥", "Drops", nDrops, last = true) { startActivity(Intent(this, DropsActivity::class.java)) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(row) }
        // acceso al panel de compras
        val cdb = com.gorditaancha.radar.data.ComprasDb.get(this)
        val enCurso = cdb.paquetes().count { it.status == "ARMANDO" || it.status == "ENVIADO" || it.status == "PROBLEMA" }
        col.addView(Ui.row(this).apply {
            setPadding(Ui.dp(context, 16), Ui.dp(context, 14), Ui.dp(context, 16), Ui.dp(context, 14))
            background = Ui.rounded(Ui.SURFACE, Ui.dpf(context, 16f), Ui.alpha(Ui.GOLD, 0.35f), 2)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = Ui.dp(context, 8) }
            addView(Ui.text(context, "🧮", 20f, Ui.GOLD))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(context, 12), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(Ui.text(context, "Compras y ganancia", 14.5f, Ui.TEXT).apply { typeface = Ui.spartan(context, 700) })
                addView(Ui.text(context, if (enCurso > 0) "$enCurso paquetes en curso" else "Calculadora, paquetes y pasantes", 12f, Ui.MUTED))
            })
            addView(Ui.text(context, "›", 22f, Ui.GOLD))
            Ui.clickable(this, Ui.dpf(context, 16f)) { startActivity(Intent(context, ComprasActivity::class.java)) }
        })
        return col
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
            maxLines = 12; ellipsize = TextUtils.TruncateAt.END; setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 10))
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
        // lo que el vendedor mandó después (Spotter): vista previa de las últimas 3 líneas
        val follows = com.gorditaancha.radar.engine.FollowUps.parse(o.follow)
        if (follows.isNotEmpty()) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(context, 12f), Ui.alpha(color, 0.3f), 1)
                setPadding(Ui.dp(context, 10), Ui.dp(context, 8), Ui.dp(context, 10), Ui.dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = Ui.dp(context, 10) }
            }
            if (follows.size > 3) box.addView(Ui.text(this, "+${follows.size - 3} mensajes antes", 11f, Ui.MUTED))
            follows.takeLast(3).forEach { f ->
                box.addView(Ui.text(this, "↳ " + f.text.replace('\n', ' '), 13f, Ui.TEXT).apply {
                    maxLines = 2; ellipsize = TextUtils.TruncateAt.END; alpha = 0.85f
                    setPadding(0, Ui.dp(context, 3), 0, Ui.dp(context, 3))
                })
            }
            c.addView(box)
        }
        val tags = FlowLayout(this)
        o.detected.split(" + ").filter { it.isNotBlank() }.forEach { tags.addView(Ui.chip(this, it, Ui.CHROME, size = 10f)) }
        val also = o.alsoIn?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        if (also.isNotEmpty()) tags.addView(Ui.chip(this, "↻ +${also.size} grupos", Ui.MUTED, size = 10f))
        if (follows.isNotEmpty()) tags.addView(Ui.chip(this, "↳ ${follows.size} más", Ui.GOLD, size = 10f))
        if (o.status != "NUEVA") tags.addView(Ui.chip(this, Ui.statusLabel(o.status), Ui.statusColor(o.status), size = 10f))
        c.addView(tags)
        outer.addView(c)
        Ui.clickable(outer, Ui.dpf(this, 18f)) {
            startActivity(Intent(this, OpportunityActivity::class.java).putExtra("id", o.id))
        }
        return outer
    }

    /** Descartar deslizando: la tarjeta se va y abajo aparece "Deshacer" unos segundos. */
    private fun swipeDiscard(o: Opportunity, sw: SwipeCard) {
        val db = RadarDb.get(this)
        val before = o.status
        db.setStatus(o.id, "DESCARTADA")
        com.gorditaancha.radar.service.Radar.learnFrom(this, o.id, 4)
        Prefs(this).swipeHintShown += 1
        sw.collapse { root.removeView(sw); refreshCounts() }
        undoBar.removeCallbacks(hideUndo)
        undoBar.removeAllViews()
        undoBar.addView(Ui.text(this, "Descartada", 14f, Ui.TEXT).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        undoBar.addView(Ui.button(this, "↺ Deshacer") {
            db.undoDiscard(o.id); if (before == "NUEVA") db.setStatus(o.id, "NUEVA")
            undoBar.removeCallbacks(hideUndo); hideUndo.run(); render()
        }.apply { (layoutParams as LinearLayout.LayoutParams).apply { bottomMargin = 0; rightMargin = 0 } })
        undoBar.alpha = 0f; undoBar.visibility = View.VISIBLE
        undoBar.animate().alpha(1f).setDuration(150).start()
        undoBar.postDelayed(hideUndo, 4000)
    }

    /** Actualiza solo los números de arriba (sin redibujar toda la lista). */
    private fun refreshCounts() {
        val db = RadarDb.get(this)
        val counts = db.unseenCounts()
        val oldBar = root.getChildAt(statusIndex); val oldTiles = root.getChildAt(statusIndex + 1)
        if (oldBar == null || oldTiles == null) return
        root.removeViewAt(statusIndex); root.removeViewAt(statusIndex)
        root.addView(statusBar(Prefs(this), counts.values.sum()), statusIndex)
        root.addView(unseenTiles(counts), statusIndex + 1)
    }

    private var statusIndex = 1

    private fun empty(): View = Ui.card(this, 24).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        val upToDate = filter?.startsWith("P:") == true || filter == "NUEVA"
        val badge = Ui.text(context, if (upToDate) "✓" else "◎", 26f, if (upToDate) Ui.BG else Ui.GOLD).apply {
            gravity = Gravity.CENTER
            background = if (upToDate) Ui.rounded(Ui.GOLD, Ui.dpf(context, 30f)) else Ui.rounded(Ui.alpha(Ui.GOLD, 0.1f), Ui.dpf(context, 30f), Ui.alpha(Ui.GOLD, 0.5f), 2)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 60), Ui.dp(context, 60)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        addView(badge)
        Ui.popIn(badge)
        addView(Ui.text(context, when {
            upToDate -> "Estás al día"
            filter == "SPOTTER" -> "Todavía nada de Spotter"
            filter == null -> "Todavía no hay oportunidades"
            else -> "Nada por acá"
        }, 17f, Ui.TEXT).apply { typeface = Ui.spartan(context, 700); gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 12), 0, 0) })
        addView(Ui.text(context, when {
            upToDate -> "No te queda nada sin ver. Cuando aparezca algo, te aviso."
            filter == "SPOTTER" -> "Cargá tus palabras más importantes en Palabras › Spotter."
            filter == null -> "El radar avisa apenas aparezca algo."
            else -> ""
        }, 13f, Ui.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dp(context, 4), 0, 0) })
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
                val a = Detector(RadarDb.get(context).keywords(), Prefs(context).thresholds, RadarDb.get(context).weights()).analyze(input.text.toString())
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
