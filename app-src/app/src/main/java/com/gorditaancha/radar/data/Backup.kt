package com.gorditaancha.radar.data

import android.content.Context
import android.net.Uri
import com.gorditaancha.radar.engine.Category
import com.gorditaancha.radar.engine.Priority
import com.gorditaancha.radar.engine.Thresholds
import com.gorditaancha.radar.service.Radar
import org.json.JSONArray
import org.json.JSONObject

/**
 * Copia de seguridad de la configuración en un archivo que elegís vos
 * (Drive, Descargas, WhatsApp a vos mismo...). Sirve para no perder nada si
 * formateás o cambiás de celu.
 *
 * Incluye: palabras clave, grupos excluidos, ajustes de alertas y marcas
 * aprobadas/descartadas. NO incluye mensajes ni el token de Telegram.
 */
object Backup {

    fun export(ctx: Context): String {
        val db = RadarDb.get(ctx)
        val prefs = Prefs(ctx)
        val kw = JSONObject()
        for (cat in Category.entries) kw.put(cat.name, JSONArray(db.keywords(cat)))
        val t = prefs.thresholds
        return JSONObject()
            .put("app", "radar-ga").put("format", 1).put("exportedAt", System.currentTimeMillis())
            .put("keywords", kw)
            .put("excludedGroups", JSONArray(db.excludedGroups().sorted()))
            .put("settings", JSONObject()
                .put("minAlert", prefs.minAlert.name).put("cooldownMin", prefs.cooldownMin)
                .put("includeChats", prefs.includeChats)
                .put("thresholds", JSONObject().put("alta", t.alta).put("media", t.media).put("baja", t.baja)))
            .put("suggestions", JSONObject(db.resolvedSuggestions() as Map<*, *>))
            .put("weights", JSONObject(db.weights() as Map<*, *>))
            .toString(2)
    }

    /** Devuelve un resumen de lo importado. Tira excepción si el archivo no es de Radar GA. */
    fun import(ctx: Context, json: String): String {
        val j = JSONObject(json)
        require(j.optString("app") == "radar-ga") { "Ese archivo no es una copia de Spotter Pilchero." }
        val db = RadarDb.get(ctx)
        val prefs = Prefs(ctx)
        var words = 0
        j.optJSONObject("keywords")?.let { kw ->
            for (cat in Category.entries) {
                val arr = kw.optJSONArray(cat.name) ?: continue
                val list = (0 until arr.length()).map { arr.optString(it) }
                db.replaceKeywords(cat, list); words += list.size
            }
        }
        j.optJSONArray("excludedGroups")?.let { a -> db.setExcludedGroups((0 until a.length()).map { a.optString(it) }) }
        j.optJSONObject("settings")?.let { s ->
            runCatching { prefs.minAlert = Priority.valueOf(s.optString("minAlert", "MEDIA")) }
            prefs.cooldownMin = s.optInt("cooldownMin", prefs.cooldownMin)
            prefs.includeChats = s.optBoolean("includeChats", prefs.includeChats)
            s.optJSONObject("thresholds")?.let {
                prefs.thresholds = Thresholds(it.optInt("alta", 65), it.optInt("media", 40), it.optInt("baja", 25))
            }
        }
        j.optJSONObject("suggestions")?.let { s -> s.keys().forEach { db.setSuggestionState(it, s.optString(it)) } }
        j.optJSONObject("weights")?.let { w -> w.keys().forEach { k -> db.nudge(k, w.optInt(k) - db.weight(k)) } }
        Radar.reload()
        return "$words palabras importadas"
    }

    fun write(ctx: Context, uri: Uri) {
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(export(ctx).toByteArray()) }
    }

    fun read(ctx: Context, uri: Uri): String =
        import(ctx, ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) })
}
