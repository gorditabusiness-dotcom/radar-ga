package com.gorditaancha.radar.data

import android.content.Context
import com.gorditaancha.radar.engine.Priority
import com.gorditaancha.radar.engine.Thresholds

/**
 * Ajustes de la app. Se guardan en el almacenamiento privado de la app:
 * ninguna otra app puede leerlos y no se suben a copias de seguridad
 * (allowBackup=false en el manifiesto).
 */
class Prefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("radar", Context.MODE_PRIVATE)

    var paused: Boolean
        get() = p.getBoolean("paused", false)
        set(v) = p.edit().putBoolean("paused", v).apply()

    /** Desde qué prioridad suena una alerta (las demás quedan en el historial). */
    var minAlert: Priority
        get() = Priority.valueOf(p.getString("minAlert", Priority.MEDIA.name)!!)
        set(v) = p.edit().putString("minAlert", v.name).apply()

    var cooldownMin: Int
        get() = p.getInt("cooldownMin", 30)
        set(v) = p.edit().putInt("cooldownMin", v).apply()

    var thresholds: Thresholds
        get() = Thresholds(p.getInt("tAlta", 65), p.getInt("tMedia", 40), p.getInt("tBaja", 25))
        set(v) = p.edit().putInt("tAlta", v.alta).putInt("tMedia", v.media).putInt("tBaja", v.baja).apply()

    /** También analizar chats individuales (no solo grupos). */
    var includeChats: Boolean
        get() = p.getBoolean("includeChats", false)
        set(v) = p.edit().putBoolean("includeChats", v).apply()

    var telegramToken: String
        get() = p.getString("tgToken", "")!!
        set(v) = p.edit().putString("tgToken", v.trim()).apply()

    var telegramChatId: String
        get() = p.getString("tgChat", "")!!
        set(v) = p.edit().putString("tgChat", v.trim()).apply()

    val telegramReady get() = telegramToken.isNotBlank() && telegramChatId.isNotBlank()

    /** Último mensaje recibido de WhatsApp (para saber si el radar está vivo). */
    var lastSeenAt: Long
        get() = p.getLong("lastSeenAt", 0)
        set(v) = p.edit().putLong("lastSeenAt", v).apply()

    var lastWatchdogProblem: String
        get() = p.getString("wdProblem", "")!!
        set(v) = p.edit().putString("wdProblem", v).apply()

    var lastWatchdogAt: Long
        get() = p.getLong("wdAt", 0)
        set(v) = p.edit().putLong("wdAt", v).apply()

    /** Cuántos mensajes de WhatsApp leyó hoy el radar (para el tablero). */
    /** Una sola escritura: última vez que vio un mensaje + cuántos leyó hoy. */
    fun flushSeen(now: Long, reads: Int) {
        val day = now / 86_400_000L
        val same = p.getLong("readDay", -1) == day
        p.edit().putLong("lastSeenAt", now).putLong("readDay", day)
            .putInt("readToday", (if (same) p.getInt("readToday", 0) else 0) + reads).apply()
    }

    fun countRead(now: Long = System.currentTimeMillis()) {
        val day = now / 86_400_000L
        val same = p.getLong("readDay", -1) == day
        p.edit().putLong("readDay", day).putInt("readToday", if (same) p.getInt("readToday", 0) + 1 else 1).apply()
    }
    fun readToday(now: Long = System.currentTimeMillis()): Int =
        if (p.getLong("readDay", -1) == now / 86_400_000L) p.getInt("readToday", 0) else 0

    /** Cuántas veces vio/usó el deslizar (para dejar de mostrar el tip). */
    var swipeHintShown: Int
        get() = p.getInt("swipeHint", 0)
        set(v) = p.edit().putInt("swipeHint", v).apply()

    /** Nombres de grupos vistos últimamente, para elegir cuáles excluir. */
    fun rememberGroup(name: String) {
        val set = p.getStringSet("groups", emptySet())!!
        if (name in set) return
        p.edit().putStringSet("groups", (set + name).toList().takeLast(400).toSet()).apply()
    }
    /** Aviso automático antes de cada drop con hora (minutos antes; -1 apagado). */
    var dropRemind: Int
        get() = p.getInt("dropRemind", 15)
        set(v) = p.edit().putInt("dropRemind", v).apply()

    /** Avisar cuando un grupo se pone a dropear (ráfaga de mensajes). */
    var dropBurst: Boolean
        get() = p.getBoolean("dropBurst", true)
        set(v) = p.edit().putBoolean("dropBurst", v).apply()

    fun knownGroups(): List<String> = p.getStringSet("groups", emptySet())!!.sorted()
}
