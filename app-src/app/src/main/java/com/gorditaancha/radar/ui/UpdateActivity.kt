package com.gorditaancha.radar.ui

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import com.gorditaancha.radar.data.Remote
import java.net.HttpURLConnection
import java.net.URL

/**
 * Descarga la versión nueva y le pide a Android que la instale.
 * Android siempre muestra su propia ventana "¿Querés actualizar esta app?":
 * ninguna app puede actualizarse sin que vos lo confirmes.
 */
class UpdateActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Respuesta del instalador de Android
        if (intent.hasExtra(PackageInstaller.EXTRA_STATUS)) { handleStatus(intent); return }

        val root = Ui.column(this, 24)
        root.addView(Ui.topBar(this, "ACTUALIZAR"))
        status = Ui.text(this, "Preparando…", 15f)
        root.addView(status)
        Ui.screen(this, Ui.scroll(this, root))

        val upd = Remote.pendingUpdate(this)
        if (upd == null) { status.text = "Ya tenés la última versión."; return }
        root.addView(Ui.text(this, "\nVersión ${upd.versionName}\n${upd.notes}", 13f, Ui.MUTED), 1)

        if (!packageManager.canRequestPackageInstalls()) {
            status.text = "Android necesita que permitas a Spotter Pilchero instalar actualizaciones. " +
                "Activá \"Permitir de esta fuente\", volvé atrás y tocá Actualizar de nuevo."
            root.addView(Ui.button(this, "Abrir permiso", true) {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                finish()
            })
            return
        }
        status.text = "Descargando versión ${upd.versionName}…"
        Thread { install(upd.apkUrl) }.start()
    }

    private fun install(url: String) {
        try {
            val installer = packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(packageName)
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                var c = URL(url).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = true
                c.connectTimeout = 15_000; c.readTimeout = 60_000
                // GitHub redirige la descarga a otro dominio: seguimos la redirección a mano
                var hops = 0
                while (c.responseCode in 300..399 && hops++ < 5) {
                    val next = c.getHeaderField("Location"); c.disconnect()
                    c = URL(next).openConnection() as HttpURLConnection
                    c.connectTimeout = 15_000; c.readTimeout = 60_000
                }
                if (c.responseCode != 200) throw IllegalStateException("La descarga respondió ${c.responseCode}")
                session.openWrite("radar.apk", 0, -1).use { out -> c.inputStream.use { it.copyTo(out) }; session.fsync(out) }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getActivity(this, sessionId, Intent(this, UpdateActivity::class.java), flags)
                session.commit(pi.intentSender)
            }
            runOnUiThread { status.text = "Listo. Confirmá la instalación en la ventana de Android." }
        } catch (e: Exception) {
            runOnUiThread { status.text = "No se pudo descargar: ${e.message ?: e.javaClass.simpleName}. Probá de nuevo con wifi." }
        }
    }

    private fun handleStatus(i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Toast.makeText(this, "Actualizado ✓", Toast.LENGTH_LONG).show()
            else -> Toast.makeText(this, "No se instaló: ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
