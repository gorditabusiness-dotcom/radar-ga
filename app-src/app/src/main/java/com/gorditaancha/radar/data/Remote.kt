package com.gorditaancha.radar.data

import android.content.Context
import android.util.Log
import com.gorditaancha.radar.BuildConfig
import com.gorditaancha.radar.engine.Category
import com.gorditaancha.radar.engine.DefaultKeywords
import com.gorditaancha.radar.engine.Thresholds
import com.gorditaancha.radar.service.Radar
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

/**
 * Actualizaciones a distancia.
 *
 * La app lee dos archivos publicados en internet:
 *  - rules.json: palabras clave y umbrales. Se aplican solos, sin reinstalar.
 *  - update.json: si hay una versión nueva de la app, muestra el botón "Actualizar".
 *
 * Las palabras que agregaste o borraste vos desde la app se respetan: solo se
 * aplica la DIFERENCIA entre la versión anterior de las reglas y la nueva.
 */
object Remote {
    private const val TAG = "Remote"
    const val DEFAULT_BASE = "https://raw.githubusercontent.com/gorditabusiness-dotcom/radar-ga/main/"
    private const val CHECK_EVERY_MS = 20 * 60 * 1000L
    @Volatile private var running = false

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("remote", Context.MODE_PRIVATE)

    fun base(ctx: Context): String = prefs(ctx).getString("base", DEFAULT_BASE)!!.trimEnd('/') + "/"
    fun setBase(ctx: Context, url: String) = prefs(ctx).edit().putString("base", url.trim()).apply()
    fun rulesVersion(ctx: Context) = prefs(ctx).getInt("rulesVersion", 0)
    fun lastCheck(ctx: Context) = prefs(ctx).getLong("lastCheck", 0)
    fun lastError(ctx: Context): String? = prefs(ctx).getString("lastError", null)

    fun pendingUpdate(ctx: Context): UpdateInfo? {
        val j = prefs(ctx).getString("update", null) ?: return null
        val u = parseUpdate(JSONObject(j))
        return if (u.versionCode > BuildConfig.VERSION_CODE) u else null
    }

    /** Revisa en segundo plano si pasó el tiempo mínimo (o siempre, si force). */
    fun checkAsync(ctx: Context, force: Boolean = false, done: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        if (running) return
        if (!force && System.currentTimeMillis() - lastCheck(app) < CHECK_EVERY_MS) return
        running = true
        Thread {
            try { check(app) } finally { running = false; done?.invoke() }
        }.start()
    }

    fun check(ctx: Context) {
        val p = prefs(ctx)
        var err: String? = null
        try {
            val rules = JSONObject(get(base(ctx) + "rules.json"))
            applyRules(ctx, rules)
        } catch (e: Exception) { err = "Reglas: ${e.javaClass.simpleName}"; Log.w(TAG, "rules", e) }
        try {
            val upd = JSONObject(get(base(ctx) + "update.json"))
            p.edit().putString("update", upd.toString()).apply()
        } catch (e: Exception) { if (err == null) err = "Versión: ${e.javaClass.simpleName}"; Log.w(TAG, "update", e) }
        p.edit().putLong("lastCheck", System.currentTimeMillis()).putString("lastError", err).apply()
        pendingUpdate(ctx)?.let { u ->
            if (p.getInt("notified", 0) < u.versionCode) {
                p.edit().putInt("notified", u.versionCode).apply()
                com.gorditaancha.radar.alert.Alerts.showUpdate(ctx, u.versionName, u.notes)
            }
        }
    }

    private fun get(url: String): String {
        val c = URL("$url?t=${System.currentTimeMillis() / 60000}").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000; c.useCaches = false
        if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().readText()
    }

    private fun parseUpdate(j: JSONObject) = UpdateInfo(
        j.optInt("versionCode"), j.optString("versionName"), j.optString("apkUrl"), j.optString("notes"))

    private fun setOf(arr: JSONArray?): Set<String> =
        if (arr == null) emptySet() else (0 until arr.length()).map { arr.getString(it).trim().lowercase() }.filter { it.isNotBlank() }.toSet()

    /** Lo que vino en la versión anterior de las reglas (o la lista de fábrica). */
    private fun previousRemote(ctx: Context): Map<Category, Set<String>> {
        val saved = prefs(ctx).getString("remoteKeywords", null)
        if (saved == null) return DefaultKeywords.all().groupBy { it.category }.mapValues { e -> e.value.map { it.term }.toSet() }
        val j = JSONObject(saved)
        return Category.entries.associateWith { setOf(j.optJSONArray(it.name)) }
    }

    fun applyRules(ctx: Context, rules: JSONObject) {
        val version = rules.optInt("version", 0)
        if (version <= rulesVersion(ctx)) return
        val kw = rules.optJSONObject("keywords") ?: return
        val db = RadarDb.get(ctx)
        val old = previousRemote(ctx)
        for (cat in Category.entries) {
            if (!kw.has(cat.name)) continue
            val newSet = setOf(kw.optJSONArray(cat.name))
            val oldSet = old[cat] ?: emptySet()
            val merged = com.gorditaancha.radar.engine.mergeRemote(db.keywords(cat).toSet(), oldSet, newSet)
            db.replaceKeywords(cat, merged.toList())
        }
        rules.optJSONObject("thresholds")?.let {
            Prefs(ctx).thresholds = Thresholds(it.optInt("alta", 65), it.optInt("media", 40), it.optInt("baja", 25))
        }
        prefs(ctx).edit().putString("remoteKeywords", kw.toString()).putInt("rulesVersion", version)
            .putString("rulesNote", rules.optString("note")).apply()
        Radar.reload()
        Log.i(TAG, "reglas v$version aplicadas")
    }

    fun rulesNote(ctx: Context): String = prefs(ctx).getString("rulesNote", "") ?: ""
}
