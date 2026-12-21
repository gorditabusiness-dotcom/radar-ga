package com.gorditaancha.radar.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import com.gorditaancha.radar.alert.Alerts
import com.gorditaancha.radar.data.Opportunity
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.data.RadarDb

/** Detalle de una oportunidad: mensaje completo, por qué avisó y qué hacer. */
class OpportunityActivity : Activity() {

    private var id: Long = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra("id", -1)
        Alerts.cancel(this, id)
        RadarDb.get(this).opportunity(id)?.let { if (it.status == "NUEVA") RadarDb.get(this).setStatus(id, "REVISADA") }
        render()
    }

    private fun render() {
        val o = RadarDb.get(this).opportunity(id) ?: run { finish(); return }
        val color = if (o.spotter) Ui.GOLD else Ui.priorityColor(o.priority)

        val root = Ui.column(this, 18)
        root.addView(Ui.topBar(this, "OPORTUNIDAD"))

        // --- cabecera ---
        root.addView(Ui.row(this).apply {
            addView(Ui.chip(context, if (o.spotter) "🎯 SPOTTER" else "PRIORIDAD ${o.priority}", color, filled = true, size = 12f))
            addView(Ui.grow(context))
            addView(Ui.chip(context, Ui.statusLabel(o.status), Ui.statusColor(o.status), size = 11f))
        })
        root.addView(Ui.text(this, o.group, 24f, Ui.TEXT).apply {
            typeface = Ui.spartan(context, 700); setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 2))
        })
        val sender = o.sender?.takeIf { it != o.group }
        root.addView(Ui.text(this, listOfNotNull(sender, Alerts.time(o.time) + " · " + Ui.ago(o.time)).joinToString("  ·  "),
            13f, Ui.MUTED))
        root.addView(Ui.spacer(this, 16))

        // --- foto ---
        com.gorditaancha.radar.service.Photos.load(o.photo)?.let { bmp ->
            val h = (bmp.height.toFloat() / bmp.width * 360).toInt().coerceIn(160, 420)
            root.addView(Ui.photo(this, bmp, h, 18f).apply {
                (layoutParams as LinearLayout.LayoutParams).bottomMargin = Ui.dp(context, 12)
            })
        }

        // --- mensaje ---
        val msg = Ui.card(this, 18).apply {
            background = Ui.rounded(Ui.SURFACE_2, Ui.dpf(context, 18f), Ui.alpha(color, 0.35f), 2)
        }
        msg.addView(Ui.label(this, "Mensaje", color))
        msg.addView(Ui.text(this, o.text, 16.5f, Ui.TEXT).apply {
            setTextIsSelectable(true); setPadding(0, Ui.dp(context, 10), 0, 0); setLineSpacing(0f, 1.25f)
        })
        root.addView(msg)

        // --- reenviado a otros grupos ---
        val also = o.alsoIn?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        if (also.isNotEmpty()) {
            val c = Ui.card(this)
            c.addView(Ui.label(this, "También lo mandó a ${also.size} grupos más"))
            c.addView(FlowLayout(this).apply {
                setPadding(0, Ui.dp(context, 10), 0, 0)
                also.forEach { addView(Ui.chip(context, it, Ui.CHROME, size = 12f)) }
            })
            root.addView(c)
        }

        // --- puntaje ---
        val score = Ui.card(this)
        score.addView(Ui.row(this).apply {
            addView(Ui.label(context, "Puntaje"))
            addView(Ui.grow(context))
            addView(Ui.text(context, "${o.score}", 22f, color).apply { typeface = Ui.spartan(context, 700) })
            addView(Ui.text(context, " pts", 12f, Ui.MUTED))
        })
        score.addView(scoreBar(o, color))
        score.addView(Ui.spacer(this, 12))
        score.addView(Ui.label(this, "Por qué te avisé"))
        o.reasons.split('\n').filter { it.isNotBlank() }.forEach { r ->
            score.addView(Ui.row(this).apply {
                gravity = Gravity.TOP
                setPadding(0, Ui.dp(context, 8), 0, 0)
                addView(Ui.text(context, "◆", 9f, Ui.GOLD).apply { setPadding(0, Ui.dp(context, 4), Ui.dp(context, 10), 0) })
                addView(Ui.text(context, r, 14f, Ui.TEXT))
            })
        }
        root.addView(score)

        root.addView(Ui.text(this, "Tip: WhatsApp abre el grupo abajo de todo. Al tocar Abrir te copio un pedazo del " +
            "mensaje: en el chat tocá ⋮ › Buscar y pegalo para ir directo.", 12f, Ui.MUTED).apply {
            setPadding(Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 130))
        })

        // --- acciones fijas abajo ---
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 18), Ui.dp(context, 14), Ui.dp(context, 18), Ui.dp(context, 14))
            background = Ui.gradient(intArrayOf(Ui.alpha(Ui.BG, 0f), Ui.BG, Ui.BG), 0f,
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM)
        }
        bottom.addView(Ui.wideButton(this, "Abrir en WhatsApp", true) {
            startActivity(Intent(this, OpenChatActivity::class.java).putExtra("id", o.id).putExtra("group", o.group))
        })
        bottom.addView(Ui.row(this).apply {
            fun half(lbl: String, last: Boolean = false, go: () -> Unit) = Ui.button(context, lbl) { go() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(context, 46), 1f).apply { if (!last) rightMargin = Ui.dp(context, 8) }
            }
            addView(half(if (o.status == "INTERESA") "✓ Me interesa" else "♡ Me interesa") { set(o, "INTERESA") })
            addView(half("Descartar") { set(o, "DESCARTADA"); finish() })
            addView(half("Copiar", last = true) { copy(o) })
        })

        val frame = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        frame.addView(Ui.scroll(this, root), FrameLayout.LayoutParams(-1, -1))
        frame.addView(bottom, FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        Ui.screen(this, frame)
    }

    /** Barra de puntaje con marcas de los umbrales de prioridad. */
    private fun scoreBar(o: Opportunity, color: Int): View {
        val t = Prefs(this).thresholds
        val max = 120f
        return FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(context, 10)).apply { topMargin = Ui.dp(context, 10) }
            addView(View(context).apply { background = Ui.rounded(Ui.SURFACE_2, 100f) }, FrameLayout.LayoutParams(-1, -1))
            post {
                val w = width
                addView(View(context).apply {
                    background = Ui.gradient(intArrayOf(Ui.alpha(color, 0.5f), color), 100f,
                        android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT)
                }, FrameLayout.LayoutParams((w * (o.score.coerceIn(4, max.toInt()) / max)).toInt(), -1))
                for (th in listOf(t.baja, t.media, t.alta)) addView(View(context).apply { setBackgroundColor(Ui.alpha(Ui.TEXT, 0.35f)) },
                    FrameLayout.LayoutParams(Ui.dp(context, 2), -1).apply { leftMargin = (w * th / max).toInt() })
            }
        }
    }

    private fun set(o: Opportunity, status: String) {
        RadarDb.get(this).setStatus(o.id, if (o.status == status && status == "INTERESA") "REVISADA" else status)
        render()
    }

    private fun copy(o: Opportunity) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Radar GA", o.text))
        Toast.makeText(this, "Mensaje copiado", Toast.LENGTH_SHORT).show()
    }
}
