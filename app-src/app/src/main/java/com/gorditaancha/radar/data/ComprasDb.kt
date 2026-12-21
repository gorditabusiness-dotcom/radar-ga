package com.gorditaancha.radar.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.gorditaancha.radar.engine.CalcInput
import com.gorditaancha.radar.engine.Pasante

/** Un paquete que viaja junto (misma guía, mismo pasante). */
data class Paquete(
    val id: Long,
    val created: Long,
    val label: String,
    val pasanteId: Long?,
    val aNombre: String,
    val guiaBs: Double,
    /** Monto del pasante cargado a mano; null = sale de la tarifa. */
    val pasanteManual: Double?,
    val envioArs: Double,
    val rate: Double,
    /** ARMANDO, ENVIADO, LLEGO, PROBLEMA */
    val status: String,
    val tracking: String,
)

data class Prenda(
    val id: Long,
    val paqueteId: Long?,
    val created: Long,
    val descr: String,
    val bs: Double,
    val venta: Double,
    /** COMPRADA, LLEGO, NO_LLEGO, VENDIDA */
    val estado: String,
    val vendida: Double?,
    val vendidaAt: Long?,
    val vendedor: String?,
    val grupo: String?,
)

/** Compras del pilchero: pasantes, paquetes y prendas. Base aparte del radar para no mezclar. */
class ComprasDb private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "compras.db", null, 1) {

    companion object {
        @Volatile private var instance: ComprasDb? = null
        fun get(ctx: Context) = instance ?: synchronized(this) {
            instance ?: ComprasDb(ctx.applicationContext).also { instance = it }
        }
        val PAQ_STATUS = listOf("ARMANDO", "ENVIADO", "LLEGO", "PROBLEMA")
        val PRENDA_ESTADO = listOf("COMPRADA", "LLEGO", "NO_LLEGO", "VENDIDA")
        fun statusLabel(s: String) = when (s) {
            "ARMANDO" -> "Armando"; "ENVIADO" -> "En camino"; "LLEGO" -> "Llegó"; "PROBLEMA" -> "Con problema"
            "COMPRADA" -> "Comprada"; "NO_LLEGO" -> "No llegó"; "VENDIDA" -> "Vendida"; else -> s
        }
    }

    override fun onConfigure(db: SQLiteDatabase) { db.enableWriteAheadLogging() }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE pasantes(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, en_bs INTEGER,
            p1 REAL, p2 REAL, p3 REAL, p4 REAL, n2 INTEGER, n3 INTEGER)""")
        db.execSQL("""CREATE TABLE paquetes(id INTEGER PRIMARY KEY AUTOINCREMENT, created INTEGER, label TEXT,
            pasante_id INTEGER, a_nombre TEXT, guia_bs REAL, pasante_manual REAL, envio_ars REAL, rate REAL,
            status TEXT, tracking TEXT)""")
        db.execSQL("""CREATE TABLE prendas(id INTEGER PRIMARY KEY AUTOINCREMENT, paquete_id INTEGER, created INTEGER,
            descr TEXT, bs REAL, venta REAL, estado TEXT, vendida REAL, vendida_at INTEGER, vendedor TEXT, grupo TEXT)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    // ---------- pasantes ----------
    fun pasantes(): List<Pasante> = readableDatabase.rawQuery(
        "SELECT id,name,en_bs,p1,p2,p3,p4,n2,n3 FROM pasantes ORDER BY name", null).use { c ->
        buildList { while (c.moveToNext()) add(readPasante(c)) }
    }

    fun pasante(id: Long?): Pasante? = if (id == null) null else readableDatabase.rawQuery(
        "SELECT id,name,en_bs,p1,p2,p3,p4,n2,n3 FROM pasantes WHERE id=?", arrayOf(id.toString())).use { c ->
        if (c.moveToNext()) readPasante(c) else null
    }

    private fun readPasante(c: Cursor) = Pasante(c.getLong(0), c.getString(1), c.getInt(2) == 1,
        c.getDouble(3), c.getDouble(4), c.getDouble(5), c.getDouble(6), c.getInt(7), c.getInt(8))

    fun savePasante(p: Pasante): Long {
        val v = ContentValues().apply {
            put("name", p.name); put("en_bs", if (p.enBs) 1 else 0)
            put("p1", p.p1); put("p2", p.p2); put("p3", p.p3); put("p4", p.p4); put("n2", p.n2); put("n3", p.n3)
        }
        return if (p.id == 0L) writableDatabase.insert("pasantes", null, v)
        else { writableDatabase.update("pasantes", v, "id=?", arrayOf(p.id.toString())); p.id }
    }

    fun deletePasante(id: Long) {
        writableDatabase.delete("pasantes", "id=?", arrayOf(id.toString()))
        writableDatabase.execSQL("UPDATE paquetes SET pasante_id=NULL WHERE pasante_id=?", arrayOf(id))
    }

    // ---------- paquetes ----------
    private val PAQ = "id,created,label,pasante_id,a_nombre,guia_bs,pasante_manual,envio_ars,rate,status,tracking"

    private fun readPaquete(c: Cursor) = Paquete(c.getLong(0), c.getLong(1), c.getString(2) ?: "",
        if (c.isNull(3)) null else c.getLong(3), c.getString(4) ?: "", c.getDouble(5),
        if (c.isNull(6)) null else c.getDouble(6), c.getDouble(7), c.getDouble(8), c.getString(9) ?: "ARMANDO", c.getString(10) ?: "")

    fun paquetes(): List<Paquete> = readableDatabase.rawQuery(
        "SELECT $PAQ FROM paquetes ORDER BY CASE status WHEN 'ARMANDO' THEN 0 WHEN 'ENVIADO' THEN 1 WHEN 'PROBLEMA' THEN 2 ELSE 3 END, created DESC",
        null).use { c -> buildList { while (c.moveToNext()) add(readPaquete(c)) } }

    fun paquete(id: Long): Paquete? = readableDatabase.rawQuery("SELECT $PAQ FROM paquetes WHERE id=?", arrayOf(id.toString()))
        .use { c -> if (c.moveToNext()) readPaquete(c) else null }

    fun savePaquete(p: Paquete): Long {
        val v = ContentValues().apply {
            put("created", p.created); put("label", p.label)
            if (p.pasanteId == null) putNull("pasante_id") else put("pasante_id", p.pasanteId)
            put("a_nombre", p.aNombre); put("guia_bs", p.guiaBs)
            if (p.pasanteManual == null) putNull("pasante_manual") else put("pasante_manual", p.pasanteManual)
            put("envio_ars", p.envioArs); put("rate", p.rate); put("status", p.status); put("tracking", p.tracking)
        }
        return if (p.id == 0L) writableDatabase.insert("paquetes", null, v)
        else { writableDatabase.update("paquetes", v, "id=?", arrayOf(p.id.toString())); p.id }
    }

    fun deletePaquete(id: Long) {
        writableDatabase.delete("prendas", "paquete_id=?", arrayOf(id.toString()))
        writableDatabase.delete("paquetes", "id=?", arrayOf(id.toString()))
    }

    // ---------- prendas ----------
    private val PR = "id,paquete_id,created,descr,bs,venta,estado,vendida,vendida_at,vendedor,grupo"

    private fun readPrenda(c: Cursor) = Prenda(c.getLong(0), if (c.isNull(1)) null else c.getLong(1), c.getLong(2),
        c.getString(3) ?: "", c.getDouble(4), c.getDouble(5), c.getString(6) ?: "COMPRADA",
        if (c.isNull(7)) null else c.getDouble(7), if (c.isNull(8)) null else c.getLong(8), c.getString(9), c.getString(10))

    fun prendas(paqueteId: Long): List<Prenda> = readableDatabase.rawQuery(
        "SELECT $PR FROM prendas WHERE paquete_id=? ORDER BY created", arrayOf(paqueteId.toString()))
        .use { c -> buildList { while (c.moveToNext()) add(readPrenda(c)) } }

    fun allPrendas(): List<Prenda> = readableDatabase.rawQuery("SELECT $PR FROM prendas", null)
        .use { c -> buildList { while (c.moveToNext()) add(readPrenda(c)) } }

    fun savePrenda(p: Prenda): Long {
        val v = ContentValues().apply {
            if (p.paqueteId == null) putNull("paquete_id") else put("paquete_id", p.paqueteId)
            put("created", p.created); put("descr", p.descr); put("bs", p.bs); put("venta", p.venta); put("estado", p.estado)
            if (p.vendida == null) putNull("vendida") else put("vendida", p.vendida)
            if (p.vendidaAt == null) putNull("vendida_at") else put("vendida_at", p.vendidaAt)
            put("vendedor", p.vendedor); put("grupo", p.grupo)
        }
        return if (p.id == 0L) writableDatabase.insert("prendas", null, v)
        else { writableDatabase.update("prendas", v, "id=?", arrayOf(p.id.toString())); p.id }
    }

    fun deletePrenda(id: Long) { writableDatabase.delete("prendas", "id=?", arrayOf(id.toString())) }

    // ---------- cuentas ----------
    /** Lo que cobra el pasante por este paquete: el monto a mano, o la tarifa según cuántas prendas lleva. */
    fun pasanteFee(p: Paquete, n: Int): Pair<Double, Boolean> {
        p.pasanteManual?.let { return it to (pasante(p.pasanteId)?.enBs ?: true) }
        val pas = pasante(p.pasanteId) ?: return 0.0 to true
        return pas.fee(n) to pas.enBs
    }

    /** Entrada de la calculadora para una prenda dentro de su paquete. Las que no llegaron no reparten costos. */
    fun inputFor(pr: Prenda, paq: Paquete, all: List<Prenda>, prefs: ComprasPrefs): CalcInput {
        val n = all.count { it.estado != "NO_LLEGO" }.coerceAtLeast(1)
        val (fee, enBs) = pasanteFee(paq, all.size)
        return CalcInput(bs = pr.bs, prendas = n, rate = paq.rate, guiaBs = paq.guiaBs, pasante = fee, pasanteEnBs = enBs,
            envioArs = paq.envioArs, extraArs = prefs.extraArs, venta = pr.vendida ?: pr.venta, comisionPct = prefs.comisionPct)
    }
}

data class PaqTotals(val prendas: Int, val invertido: Double, val estimada: Double, val real: Double, val vendidas: Int, val stock: Int)

/** Totales de un paquete (mismo criterio que la pantalla del paquete). */
fun ComprasDb.totals(paq: Paquete, prefs: ComprasPrefs, since: Long = 0): PaqTotals {
    val all = prendas(paq.id)
    var inv = 0.0; var est = 0.0; var real = 0.0; var vend = 0; var stock = 0
    all.forEach { pr ->
        val r = com.gorditaancha.radar.engine.Profit.calc(inputFor(pr, paq, all, prefs), emptyList())
        when (pr.estado) {
            "NO_LLEGO" -> { inv += r.prendaArs; est -= r.prendaArs; real -= r.prendaArs }
            "VENDIDA" -> { inv += r.costoArs; est += r.ganancia; if ((pr.vendidaAt ?: 0) >= since) { real += r.ganancia; vend++ } }
            else -> { inv += r.costoArs; stock++; if (pr.venta > 0) est += r.ganancia }
        }
    }
    return PaqTotals(all.size, inv, est, real, vend, stock)
}

/** Ajustes de la calculadora (lo que se usa casi siempre). */
class ComprasPrefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("compras", Context.MODE_PRIVATE)
    private fun d(k: String, def: Double) = p.getFloat(k, def.toFloat()).toDouble()
    private fun put(k: String, v: Double) = p.edit().putFloat(k, v.toFloat()).apply()

    var rate: Double get() = d("rate", 0.0065); set(v) = put("rate", v)
    var guiaBs: Double get() = d("guia", 20.0); set(v) = put("guia", v)
    var comisionPct: Double get() = d("comision", 0.0); set(v) = put("comision", v)
    var extraArs: Double get() = d("extra", 0.0); set(v) = put("extra", v)
    var objetivoPct: Double get() = d("objetivo", 100.0); set(v) = put("objetivo", v)
    var rebaja1: Int get() = p.getInt("rebaja1", 15); set(v) = p.edit().putInt("rebaja1", v).apply()
    var rebaja2: Int get() = p.getInt("rebaja2", 30); set(v) = p.edit().putInt("rebaja2", v).apply()
    var lastPasante: Long get() = p.getLong("pasante", 0); set(v) = p.edit().putLong("pasante", v).apply()
    val rebajas get() = listOf(rebaja1, rebaja2)
}
