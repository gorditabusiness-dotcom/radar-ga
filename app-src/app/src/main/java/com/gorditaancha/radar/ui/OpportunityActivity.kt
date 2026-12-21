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
        if (savedInstanceState == null && intent.getBooleanExtra("talk", false)) RadarDb.get(this).opportunity(id)?.let { talk(it) }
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

        // --- drop anunciado en este mensaje ---
        RadarDb.get(this).dropForOpp(o.id)?.let { d ->
            val now = System.currentTimeMillis()
            val c = Ui.card(this).apply { background = Ui.gradient(intArrayOf(Ui.alpha(Ui.ORANGE, 0.25f), Ui.SURFACE), Ui.dpf(context, 18f)) }
            c.addView(Ui.label(this, "🔥 Drop", Ui.ORANGE))
            c.addView(Ui.text(this, com.gorditaancha.radar.service.Drops.whenLabel(d, now), 22f, Ui.TEXT).apply { typeface = Ui.spartan(context, 700) })
            c.addView(Ui.text(this, com.gorditaancha.radar.service.Drops.countdown(d.at, now), 13f, Ui.MUTED))
            if (d.at > now) c.addView(FlowLayout(this).apply {
                setPadding(0, Ui.dp(context, 10), 0, 0)
                listOf(-1 to "🔕 Sin aviso", 15 to "⏰ 15 min antes", 30 to "⏰ 30 min antes").forEach { (m, l) ->
                    addView(Ui.filterChip(context, l, d.remind == m) { com.gorditaancha.radar.service.Drops.setRemind(context, d.id, m); render() })
                }
                addView(Ui.filterChip(context, "Más ›", false) { startActivity(Intent(context, DropsActivity::class.java)) })
            })
            root.addView(c)
        }

        // --- lo que mandó después (Spotter) ---
        val follows = com.gorditaancha.radar.engine.FollowUps.parse(o.follow)
        if (follows.isNotEmpty()) {
            val c = Ui.card(this)
            c.addView(Ui.label(this, "Después mandó (${follows.size})", color))
            val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            follows.forEach { f ->
                c.addView(Ui.row(this).apply {
                    gravity = android.view.Gravity.TOP
                    setPadding(0, Ui.dp(context, 10), 0, 0)
                    addView(Ui.text(context, fmt.format(java.util.Date(f.time)), 11.5f, Ui.MUTED).apply {
                        setPadding(0, Ui.dp(context, 2), Ui.dp(context, 10), 0)
                    })
                    addView(Ui.text(context, f.text, 15f, Ui.TEXT).apply {
                        setTextIsSelectable(true); setLineSpacing(0f, 1.2f)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                })
            }
            root.addView(c)
        }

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

        // --- subir / bajar palabras de este mensaje ---
        val terms = o.terms?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        if (terms.isNotEmpty()) {
            val db = RadarDb.get(this)
            val cats = db.keywords().groupBy { it.term }.mapValues { e -> e.value.first().category.label }
            val tune = Ui.card(this)
            tune.addView(Ui.label(this, "¿Te importan más o menos?"))
            tune.addView(Ui.text(this, "▲ suma 10 puntos a esa palabra en todos los mensajes, ▼ resta 10. Se aplica al toque.",
                12f, Ui.MUTED).apply { setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 6)) })
            terms.forEach { t -> tune.addView(tunerRow(this, t, cats[t])) }
            root.addView(tune)
        }

        // --- calculadora con el precio del mensaje ---
        val allText = (listOf(o.text) + com.gorditaancha.radar.engine.FollowUps.parse(o.follow).map { it.text }).joinToString("\n")
        val bsFound = com.gorditaancha.radar.engine.Profit.parseBs(allText)
        root.addView(Ui.wideButton(this, if (bsFound != null) "🧮  Calcular ganancia (${com.gorditaancha.radar.engine.Profit.bs(bsFound)})"
            else "🧮  Calcular ganancia") {
            startActivity(Intent(this, CalcActivity::class.java).putExtra("bs", bsFound ?: 0.0)
                .putExtra("descr", o.text.take(300)).putExtra("vendedor", o.sender).putExtra("grupo", o.group))
        })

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
        fun half(lbl: String, primary: Boolean = false, last: Boolean = false, h: Int = 46, go: () -> Unit) =
            Ui.button(this, lbl, primary) { go() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(context, h), 1f).apply { if (!last) rightMargin = Ui.dp(context, 8) }
            }
        bottom.addView(Ui.row(this).apply {
            setPadding(0, 0, 0, Ui.dp(context, 8))
            addView(half("💬  Hablarle", primary = true, h = 52) { talk(o) })
            addView(half("Abrir grupo", last = true, h = 52) {
                startActivity(Intent(this@OpportunityActivity, OpenChatActivity::class.java).putExtra("id", o.id).putExtra("group", o.group))
            })
        })
        bottom.addView(Ui.row(this).apply {
            addView(half(if (o.status == "INTERESA") "✓ Me interesa" else "♡ Me interesa") { set(o, "INTERESA") })
            addView(if (o.status == "DESCARTADA") half("↺ Deshacer") { undoDiscard(o) } else half("Descartar") { discard(o) })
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
        val undo = o.status == status && status == "INTERESA"
        RadarDb.get(this).setStatus(o.id, if (undo) "REVISADA" else status)
        if (!undo) com.gorditaancha.radar.service.Radar.learnFrom(this, o.id, 1)
        render()
    }

    /** Descartar: marca, aprende y vuelve a la lista (si veníamos de una alerta, abre la app en vez de cerrarla). */
    private fun discard(o: Opportunity) {
        RadarDb.get(this).setStatus(o.id, "DESCARTADA")
        com.gorditaancha.radar.service.Radar.learnFrom(this, o.id, 4)
        // Nos quedamos en la pantalla (marcada como descartada) para que puedas deshacer.
        Toast.makeText(this, "Descartada. Volvé con la flecha o tocá Deshacer.", Toast.LENGTH_SHORT).show()
        render()
    }

    private fun undoDiscard(o: Opportunity) {
        RadarDb.get(this).undoDiscard(o.id)
        render()
    }

    /** Vuelve siempre a la lista de oportunidades, aunque hayas entrado desde una alerta con la app cerrada. */
    private fun backToList() {
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        super.finish()
    }

    /** Flecha de volver o botón atrás: si no hay nada detrás, abre la lista en vez de cerrar la app. */
    override fun finish() { if (isTaskRoot) backToList() else super.finish() }

    // ---------- hablarle al vendedor ----------
    private var pendingTalk: Opportunity? = null

    /**
     * Abre el chat PRIVADO con el vendedor, con un mensaje ya escrito. El mensaje no se manda solo:
     * lo revisás y tocás enviar en WhatsApp. Cuenta como "me interesa mucho" para tus gustos.
     */
    private fun talk(o: Opportunity) {
        val sender = o.sender?.takeIf { it != o.group }
        var phone = o.phone ?: com.gorditaancha.radar.service.Contacts.phoneByName(this, sender)
        if (phone == null && sender != null && !askedContacts && !com.gorditaancha.radar.service.Contacts.granted(this)) {
            askedContacts = true
            pendingTalk = o
            requestPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
            return
        }
        val db = RadarDb.get(this)
        db.setStatus(o.id, "INTERESA")
        com.gorditaancha.radar.service.Radar.learnFrom(this, o.id, 2)
        if (phone != null) {
            if (o.phone == null) db.setPhone(o.id, phone)
            val snippet = com.gorditaancha.radar.engine.Snippet.forSearch(o.text, o.detected)
            val msg = "Hola! Vi lo que publicaste en ${o.group}" + (if (snippet.isNotBlank()) " (\"$snippet…\")" else "") +
                ". ¿Sigue disponible?"
            val text = android.net.Uri.encode(msg)
            val direct = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("whatsapp://send?phone=$phone&text=$text"))
            val web = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$phone?text=$text"))
            val ok = runCatching { startActivity(direct) }.isSuccess || runCatching { startActivity(web) }.isSuccess
            if (!ok) Toast.makeText(this, "No pude abrir WhatsApp", Toast.LENGTH_LONG).show()
            render()
            return
        }
        render()
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("No tengo el número" + (sender?.let { " de $it" } ?: ""))
            .setMessage("WhatsApp no pasó su número en la notificación (pasa cuando no lo tenés agendado). " +
                "Te abro el grupo con el mensaje ya copiado para buscarlo: tocá el nombre del vendedor arriba del mensaje y elegí \"Enviar mensaje\".")
            .setPositiveButton("Abrir grupo") { _, _ ->
                startActivity(Intent(this, OpenChatActivity::class.java).putExtra("id", o.id).putExtra("group", o.group))
            }
            .setNegativeButton("Cancelar", null).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_CONTACTS) return
        val o = pendingTalk ?: return
        pendingTalk = null
        // diga que sí o que no, seguimos: si no hay número, talk() muestra el plan B
        talk(RadarDb.get(this).opportunity(o.id) ?: o)
    }

    private var askedContacts = false

    companion object { private const val REQ_CONTACTS = 41 }

    private fun copy(o: Opportunity) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Radar GA", o.text))
        Toast.makeText(this, "Mensaje copiado", Toast.LENGTH_SHORT).show()
    }
}
