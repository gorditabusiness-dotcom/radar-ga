package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.ActivityOptions
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.engine.Snippet
import com.gorditaancha.radar.service.ChatLinks
import com.gorditaancha.radar.service.WhatsAppListener

/**
 * Pantalla invisible: al tocar una alerta, abre el grupo de WhatsApp.
 * Usa el mismo "acceso directo" que trae la notificación original de WhatsApp.
 * Si ya no está disponible (por ejemplo, después de reiniciar el celu), abre WhatsApp.
 *
 * WhatsApp no deja abrir un mensaje puntual: el chat se abre abajo de todo.
 * Por eso, antes de abrir, copiamos un pedacito del mensaje para buscarlo en el chat.
 */
class OpenChatActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = RadarDb.get(this)
        val id = intent.getLongExtra("id", -1)
        val opp = if (id > 0) db.opportunity(id) else null
        if (opp != null && opp.status == "NUEVA") db.setStatus(opp.id, "REVISADA")
        val group = intent.getStringExtra("group") ?: opp?.group

        val snippet = opp?.let { Snippet.forSearch(it.text, it.detected) }.orEmpty()
        if (snippet.isNotBlank()) runCatching {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Radar GA", snippet))
        }

        val pi = group?.let { ChatLinks.byGroup[it] }
        var opened = false
        if (pi != null) {
            opened = try {
                if (Build.VERSION.SDK_INT >= 34) {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    pi.send(this, 0, null, null, null, null, opts.toBundle())
                } else pi.send()
                true
            } catch (e: Exception) { false }
        }
        if (!opened) {
            val launch = WhatsAppListener.PACKAGES.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
            if (launch != null) startActivity(launch)
        }
        val hint = when {
            !opened && snippet.isNotBlank() -> "Abrí \"$group\". Para ir al mensaje: ⋮ › Buscar › pegar"
            !opened -> "Buscá el grupo: $group"
            snippet.isNotBlank() -> "Para ir al mensaje: ⋮ › Buscar › pegar (ya está copiado)"
            else -> null
        }
        if (hint != null) Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
        finish()
    }
}
