package com.gorditaancha.radar.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import com.gorditaancha.radar.alert.Alerts
import com.gorditaancha.radar.alert.Telegram
import com.gorditaancha.radar.data.Opportunity
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.Priority
import com.gorditaancha.radar.engine.Thresholds
import com.gorditaancha.radar.service.Radar

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val root = Ui.column(this)
        root.addView(Ui.title(this, "AJUSTES"))

        // --- batería ---
        val bat = Ui.card(this)
        val pm = getSystemService(PowerManager::class.java)
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        bat.addView(Ui.text(this, "Funcionar siempre", 15f, Ui.GOLD, true))
        bat.addView(Ui.text(this, if (ignoring) "✓ El ahorro de batería no va a cerrar el radar."
            else "Android puede cerrar el radar para ahorrar batería. Tocá el botón y elegí \"Permitir\".", 13f, Ui.MUTED))
        if (!ignoring) bat.addView(Ui.button(this, "Quitar ahorro de batería", true) { askBattery() })
        root.addView(bat)

        // --- alertas ---
        val al = Ui.card(this)
        al.addView(Ui.text(this, "¿Desde qué prioridad te aviso?", 15f, Ui.GOLD, true))
        val rg = RadioGroup(this)
        listOf(Priority.ALTA to "Solo ALTA", Priority.MEDIA to "ALTA y MEDIA (recomendado)", Priority.BAJA to "Todas, incluso BAJA")
            .forEachIndexed { i, (p, l) ->
                rg.addView(RadioButton(this).apply { id = 100 + i; text = l; setTextColor(Ui.TEXT); isChecked = prefs.minAlert == p
                    setOnCheckedChangeListener { _, c -> if (c) prefs.minAlert = p } })
            }
        al.addView(rg)
        al.addView(Ui.text(this, "\nMinutos de espera antes de volver a avisar por el mismo vendedor y la misma marca:", 13f, Ui.MUTED))
        val cool = Ui.input(this, prefs.cooldownMin.toString(), number = true)
        al.addView(cool)
        al.addView(Ui.text(this, "Puntaje mínimo para cada prioridad (ALTA / MEDIA / BAJA):", 13f, Ui.MUTED))
        val t = prefs.thresholds
        val ta = Ui.input(this, t.alta.toString(), number = true)
        val tm = Ui.input(this, t.media.toString(), number = true)
        val tb = Ui.input(this, t.baja.toString(), number = true)
        al.addView(ta); al.addView(tm); al.addView(tb)
        al.addView(CheckBox(this).apply {
            text = "Analizar también chats individuales (no solo grupos)"; setTextColor(Ui.TEXT); isChecked = prefs.includeChats
            setOnCheckedChangeListener { _, v -> prefs.includeChats = v }
        })
        al.addView(Ui.button(this, "Guardar", true) {
            prefs.cooldownMin = cool.text.toString().toIntOrNull()?.coerceIn(0, 1440) ?: 30
            val a = ta.text.toString().toIntOrNull() ?: 65
            val m = tm.text.toString().toIntOrNull() ?: 40
            val b = tb.text.toString().toIntOrNull() ?: 25
            prefs.thresholds = Thresholds(maxOf(a, m), maxOf(m, b), b)
            Radar.reload()
            Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
        })
        al.addView(Ui.button(this, "Probar una alerta") { Alerts.show(this, fake(), Priority.ALTA) })
        root.addView(al)

        // --- telegram ---
        val tg = Ui.card(this)
        tg.addView(Ui.text(this, "Copia en Telegram (opcional)", 15f, Ui.GOLD, true))
        tg.addView(Ui.text(this, "1) En Telegram buscá @BotFather, mandale /newbot y seguí los pasos.\n" +
            "2) Copiá el token que te da y pegalo acá.\n3) Abrí tu bot nuevo y mandale /start.\n4) Tocá \"Vincular\".", 13f, Ui.MUTED))
        val token = Ui.input(this, prefs.telegramToken, "Token del bot")
        tg.addView(token)
        val chatInfo = Ui.text(this, if (prefs.telegramReady) "✓ Vinculado" else "Sin vincular", 13f,
            if (prefs.telegramReady) Ui.GOLD else Ui.MUTED)
        tg.addView(chatInfo)
        tg.addView(Ui.button(this, "Vincular", true) {
            prefs.telegramToken = token.text.toString()
            Thread {
                val id = Telegram.findChatId(prefs.telegramToken)
                runOnUiThread {
                    if (id != null) { prefs.telegramChatId = id; chatInfo.text = "✓ Vinculado"; chatInfo.setTextColor(Ui.GOLD) }
                    else Toast.makeText(this, "No encontré tu /start. Revisá el token y mandale /start al bot.", Toast.LENGTH_LONG).show()
                }
            }.start()
        })
        tg.addView(Ui.button(this, "Mandar prueba") {
            Thread {
                val err = if (!prefs.telegramReady) "Primero vinculá el bot." else
                    Telegram.send(prefs.telegramToken, prefs.telegramChatId, Telegram.format(fake(), Priority.ALTA))
                runOnUiThread { Toast.makeText(this, err ?: "Enviado ✓", Toast.LENGTH_LONG).show() }
            }.start()
        })
        root.addView(tg)

        // --- grupos ---
        val gr = Ui.card(this)
        gr.addView(Ui.text(this, "Grupos que NO quiero vigilar", 15f, Ui.GOLD, true))
        val known = prefs.knownGroups()
        val excluded = RadarDb.get(this).excludedGroups()
        if (known.isEmpty()) gr.addView(Ui.text(this, "Los grupos aparecen acá a medida que llegan mensajes.", 13f, Ui.MUTED))
        val boxes = (known + excluded).distinct().sorted().map { g ->
            CheckBox(this).apply { text = g; setTextColor(Ui.TEXT); isChecked = g in excluded }.also { gr.addView(it) }
        }
        gr.addView(Ui.button(this, "Guardar grupos", true) {
            RadarDb.get(this).setExcludedGroups(boxes.filter { it.isChecked }.map { it.text.toString() })
            Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
        })
        root.addView(gr)

        // --- actualizaciones ---
        val up = Ui.card(this)
        up.addView(Ui.text(this, "Actualizaciones", 15f, Ui.GOLD, true))
        val r = com.gorditaancha.radar.data.Remote
        val lc = r.lastCheck(this)
        up.addView(Ui.text(this, "App v${com.gorditaancha.radar.BuildConfig.VERSION_NAME} · reglas v${r.rulesVersion(this)}" +
            (if (r.rulesNote(this).isNotBlank()) " (${r.rulesNote(this)})" else "") +
            "\nÚltima revisión: " + (if (lc == 0L) "nunca" else Alerts.time(lc)) +
            (r.lastError(this)?.let { "\n⚠️ $it" } ?: ""), 13f, Ui.MUTED))
        up.addView(Ui.button(this, "Buscar ahora") {
            r.checkAsync(this, force = true) { runOnUiThread { Toast.makeText(this, "Revisado ✓", Toast.LENGTH_SHORT).show(); recreate() } }
        })
        root.addView(up)

        // --- permisos ---
        root.addView(Ui.button(this, "Acceso a notificaciones del sistema") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        root.addView(Ui.text(this, "Radar · todo se procesa dentro de este celular. La app nunca escribe en WhatsApp.", 11f, Ui.MUTED))
        setContentView(Ui.scroll(this, root))
    }

    @SuppressLint("BatteryLife")
    private fun askBattery() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun fake() = Opportunity(999999, System.currentTimeMillis(), "Grupo de prueba", "Usuario X",
        "Liquido dos baggy JNCO originales, talle 34. Consultar precio", 82, "ALTA",
        "Jnco + Baggy + Liquido", "Marca buscada: jnco\nPrenda estrella: baggy\nIntención de venta: liquido", "NUEVA", true)
}
