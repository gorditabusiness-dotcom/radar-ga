package com.gorditaancha.radar.alert

import com.gorditaancha.radar.data.Opportunity
import com.gorditaancha.radar.data.Prefs
import com.gorditaancha.radar.engine.Priority
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Copia opcional de las alertas en un bot de Telegram (tuyo, privado).
 * Sirve para tener el historial en otro lado y verlo desde la compu.
 * La app solo ENVÍA mensajes a tu propio chat con el bot. Nunca escribe a vendedores.
 */
object Telegram {

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun format(o: Opportunity, p: Priority): String = buildString {
        append("🚨 <b>NUEVA OPORTUNIDAD DE COMPRA</b>\n\n")
        append("<b>Grupo:</b> ").append(esc(o.group)).append('\n')
        o.sender?.let { append("<b>Vendedor:</b> ").append(esc(it)).append('\n') }
        append("<b>Fecha:</b> ").append(Alerts.time(o.time)).append("\n\n")
        append("<b>Mensaje:</b> \"").append(esc(o.text.take(700))).append("\"\n\n")
        append("<b>Detectado:</b> ").append(esc(o.detected)).append('\n')
        append("<b>Prioridad:</b> ").append(p.emoji).append(' ').append(p.label).append(" (").append(o.score).append(" pts)\n")
        append("<b>Motivo:</b>\n").append(esc(o.reasons))
    }

    fun sendOpportunity(prefs: Prefs, o: Opportunity, p: Priority) {
        Thread { send(prefs.telegramToken, prefs.telegramChatId, format(o, p)) }.start()
    }

    /** Devuelve null si salió bien, o el error en castellano. */
    fun send(token: String, chatId: String, html: String): String? {
        var last: String? = null
        repeat(3) { attempt ->
            try {
                val body = "chat_id=" + URLEncoder.encode(chatId, "UTF-8") +
                    "&parse_mode=HTML&disable_web_page_preview=true&text=" + URLEncoder.encode(html, "UTF-8")
                val c = URL("https://api.telegram.org/bot$token/sendMessage").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 10_000
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write(body.toByteArray()) }
                val code = c.responseCode
                if (code == 200) return null
                last = "Telegram respondió $code. Revisá el token y el chat."
                if (code in 400..499) return last
            } catch (e: Exception) {
                last = "Sin conexión con Telegram (${e.javaClass.simpleName})."
            }
            Thread.sleep(2000L * (attempt + 1))
        }
        return last
    }

    /**
     * Busca el chat de la persona que le escribió /start al bot.
     * Devuelve el id del chat o null.
     */
    fun findChatId(token: String): String? = try {
        val c = URL("https://api.telegram.org/bot$token/getUpdates").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        val json = JSONObject(c.inputStream.bufferedReader().readText())
        val arr = json.getJSONArray("result")
        var id: String? = null
        for (i in 0 until arr.length()) {
            val msg = arr.getJSONObject(i).optJSONObject("message") ?: continue
            id = msg.getJSONObject("chat").get("id").toString()
        }
        id
    } catch (e: Exception) { null }
}
