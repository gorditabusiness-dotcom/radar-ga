package com.gorditaancha.radar.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.gorditaancha.radar.data.RadarDb

/** Botones de la alerta: marcar sin abrir la app, o ir al detalle. */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val DETAIL = "com.gorditaancha.radar.DETAIL"
        const val INTERESA = "com.gorditaancha.radar.INTERESA"
        const val DESCARTAR = "com.gorditaancha.radar.DESCARTAR"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1)
        if (id <= 0) return
        val db = RadarDb.get(ctx)
        when (intent.action) {
            INTERESA -> { db.setStatus(id, "INTERESA"); com.gorditaancha.radar.service.Radar.learnFrom(ctx, id, 1); Toast.makeText(ctx, "Guardada en Me interesa ✓", Toast.LENGTH_SHORT).show() }
            DESCARTAR -> { db.setStatus(id, "DESCARTADA"); com.gorditaancha.radar.service.Radar.learnFrom(ctx, id, 4) }
        }
        Alerts.cancel(ctx, id)
    }
}
