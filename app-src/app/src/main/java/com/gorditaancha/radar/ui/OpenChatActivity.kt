package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.ActivityOptions
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.gorditaancha.radar.data.RadarDb
import com.gorditaancha.radar.service.ChatLinks
import com.gorditaancha.radar.service.WhatsAppListener

/**
 * Pantalla invisible: al tocar una alerta, abre el grupo de WhatsApp.
 * Usa el mismo "acceso directo" que trae la notificación original de WhatsApp.
 * Si ya no está disponible (por ejemplo, después de reiniciar el celu), abre WhatsApp.
 */
class OpenChatActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", -1)
        if (id > 0) RadarDb.get(this).opportunity(id)?.let {
            if (it.status == "NUEVA") RadarDb.get(this).setStatus(id, "REVISADA")
        }
        val group = intent.getStringExtra("group")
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
            if (launch != null) {
                startActivity(launch)
                Toast.makeText(this, "Buscá el grupo: $group", Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }
}
