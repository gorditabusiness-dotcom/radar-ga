package com.gorditaancha.radar

import android.app.Application
import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Si la app se cierra por un error, guarda un informe corto (sin mensajes de WhatsApp)
 * para que lo puedas copiar y mandar desde la pantalla principal.
 */
class RadarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { com.gorditaancha.radar.service.Drops.createChannels(this) }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                getSharedPreferences("crash", Context.MODE_PRIVATE).edit()
                    .putString("report", "Radar v${BuildConfig.VERSION_NAME} · ${java.util.Date()}\n" + sw.toString().take(4000))
                    .commit()
            }
            previous?.uncaughtException(t, e)
        }
    }

    companion object {
        fun lastCrash(ctx: Context): String? = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE).getString("report", null)
        fun clearCrash(ctx: Context) = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE).edit().remove("report").apply()
    }
}
