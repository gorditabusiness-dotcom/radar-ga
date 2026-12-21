package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.Category
import com.gorditaancha.radar.service.Radar

/**
 * Palabras clave como etiquetas: tocás una para borrarla, escribís abajo para sumar.
 * Los cambios se guardan al instante.
 */
class KeywordsActivity : Activity() {

    private lateinit var list: LinearLayout
    private var query = ""
    private val expanded = mutableSetOf(Category.SPOTTER)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = Ui.column(this, 18)
        root.addView(Ui.topBar(this, "PALABRAS", "Tocá una palabra para borrarla"))
        val search = Ui.input(this, "", "🔍  Buscar una palabra…")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { query = s.toString().trim().lowercase(); render() }
        })
        root.addView(search)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        root.addView(Ui.text(this, "No hace falta poner tildes ni mayúsculas, y los plurales simples se detectan solos. " +
            "Las marcas largas se reconocen aunque las escriban con un error (\"afliction\").", 12f, Ui.MUTED).apply {
            setPadding(Ui.dp(context, 4), Ui.dp(context, 6), Ui.dp(context, 4), Ui.dp(context, 24))
        })
        Ui.screen(this, Ui.scroll(this, root))
        render()
    }

    private fun render() {
        list.removeAllViews()
        val db = RadarDb.get(this)
        for (cat in Category.entries) {
            val all = db.keywords(cat)
            val words = if (query.isBlank()) all else all.filter { it.contains(query) }
            if (query.isNotBlank() && words.isEmpty()) continue
            list.addView(section(cat, all.size, words))
        }
    }

    private fun section(cat: Category, total: Int, words: List<String>): View {
        val spot = cat == Category.SPOTTER
        val neg = cat == Category.NEGATIVE
        val accent = when { spot -> Ui.GOLD; neg -> Ui.RED; else -> Ui.CHROME }
        val card = Ui.card(this).apply {
            if (spot) background = Ui.rounded(Ui.alpha(Ui.GOLD, 0.06f), Ui.dpf(context, 18f), Ui.alpha(Ui.GOLD, 0.55f), 3)
        }
        card.addView(Ui.row(this).apply {
            addView(Ui.text(context, (if (spot) "🎯 " else "") + cat.label, 16f, Ui.TEXT).apply {
                typeface = Ui.spartan(context, 700)
            })
            addView(Ui.grow(context))
            addView(Ui.chip(context, when { spot -> "SIEMPRE ALTA"; neg -> "DESCARTA"; else -> "+${cat.points} pts" }, accent))
        })
        card.addView(Ui.text(this, "${cat.help}  ·  $total palabras", 12f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 12))
        })

        val flow = FlowLayout(this)
        val limit = if (cat in expanded || query.isNotBlank()) Int.MAX_VALUE else 24
        words.take(limit).forEach { w -> flow.addView(wordChip(cat, w, accent)) }
        if (words.size > limit) flow.addView(Ui.chip(this, "+${words.size - limit} más", Ui.GOLD, size = 12f).apply {
            setPadding(Ui.dp(context, 12), Ui.dp(context, 6), Ui.dp(context, 12), Ui.dp(context, 6))
            setOnClickListener { expanded += cat; render() }
        })
        if (words.isEmpty() && spot) card.addView(Ui.text(this,
            "Acá van tus palabras más importantes: lo que no te podés perder. Por ejemplo \"drop\", \"preventa\" o una marca puntual.",
            13f, Ui.TEXT).apply { setPadding(0, 0, 0, Ui.dp(context, 10)) })
        card.addView(flow)

        // agregar
        val add = Ui.row(this).apply { setPadding(0, Ui.dp(context, 12), 0, 0) }
        val et = Ui.input(this, "", "Agregar a ${cat.label.lowercase()}…").apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = Ui.dp(context, 8) }
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        fun submit() {
            val parts = et.text.toString().split(',', '\n').map { it.trim() }.filter { it.isNotBlank() }
            if (parts.isEmpty()) return
            parts.forEach { RadarDb.get(this).addKeyword(cat, it) }
            Radar.reload(); et.setText(""); render()
        }
        et.setOnEditorActionListener { _: TextView, id: Int, ev: KeyEvent? ->
            if (id == EditorInfo.IME_ACTION_DONE || ev?.keyCode == KeyEvent.KEYCODE_ENTER) { submit(); true } else false
        }
        add.addView(et)
        add.addView(Ui.iconButton(this, "+", 22f) { submit() }.apply {
            setTextColor(Ui.BG); background = Ui.rounded(accent, Ui.dpf(context, 21f))
            (layoutParams as LinearLayout.LayoutParams).bottomMargin = Ui.dp(context, 10)
        })
        card.addView(add)
        return card
    }

    private fun wordChip(cat: Category, w: String, accent: Int): View = Ui.chip(this, "$w  ×", accent, size = 13f).apply {
        setPadding(Ui.dp(context, 12), Ui.dp(context, 6), Ui.dp(context, 10), Ui.dp(context, 6))
        typeface = Ui.spartan(context, 500)
        setOnClickListener {
            val b = AlertDialog.Builder(this@KeywordsActivity, android.R.style.Theme_Material_Dialog_Alert)
                .setMessage("¿Qué hacemos con \"$w\"?")
                .setPositiveButton("Borrar") { _, _ -> RadarDb.get(this@KeywordsActivity).removeKeyword(cat, w); Radar.reload(); render() }
                .setNegativeButton("Cancelar", null)
            if (cat != Category.SPOTTER && cat != Category.NEGATIVE) b.setNeutralButton("Pasar a Spotter") { _, _ ->
                val db = RadarDb.get(this@KeywordsActivity); db.removeKeyword(cat, w); db.addKeyword(Category.SPOTTER, w)
                Radar.reload(); render()
            }
            b.show()
        }
    }

}
