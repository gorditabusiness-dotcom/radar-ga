package com.gorditaancha.radar.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.gorditaancha.radar.engine.Category
import com.gorditaancha.radar.engine.DefaultKeywords
import com.gorditaancha.radar.engine.Keyword
import com.gorditaancha.radar.engine.SeenStore

data class Opportunity(
    val id: Long,
    val time: Long,
    val group: String,
    val sender: String?,
    val text: String,
    val score: Int,
    val priority: String,
    val detected: String,
    val reasons: String,
    val status: String,   // NUEVA, REVISADA, INTERESA, DESCARTADA
    val alerted: Boolean,
)

data class Suggestion(val term: String, val count: Int, val lastSeen: Long, val example: String)

/**
 * Base de datos local (SQLite, dentro del celular).
 *
 * Qué se guarda y qué no:
 *  - opportunities: solo los mensajes que el radar marcó como oportunidad.
 *  - seen: huellas (hashes) para no repetir alertas. No contienen texto.
 *  - term_counts: cuántas veces apareció cada posible marca nueva y UN ejemplo corto.
 *  - keywords: tus palabras clave.
 * El resto de los mensajes de los grupos NO se guarda.
 */
class RadarDb private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx, "radar.db", null, 1), SeenStore {

    companion object {
        @Volatile private var instance: RadarDb? = null
        fun get(ctx: Context) = instance ?: synchronized(this) {
            instance ?: RadarDb(ctx.applicationContext).also { instance = it }
        }
        const val SUGGEST_MIN = 3
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE keywords(id INTEGER PRIMARY KEY AUTOINCREMENT,
            category TEXT NOT NULL, term TEXT NOT NULL, UNIQUE(category, term))""")
        db.execSQL("""CREATE TABLE opportunities(id INTEGER PRIMARY KEY AUTOINCREMENT,
            time INTEGER, grp TEXT, sender TEXT, text TEXT, score INTEGER, priority TEXT,
            detected TEXT, reasons TEXT, status TEXT DEFAULT 'NUEVA', alerted INTEGER)""")
        db.execSQL("CREATE TABLE seen(k TEXT PRIMARY KEY, t INTEGER)")
        db.execSQL("""CREATE TABLE term_counts(term TEXT PRIMARY KEY, n INTEGER, last INTEGER,
            example TEXT, state TEXT DEFAULT 'PENDIENTE')""")
        db.execSQL("CREATE TABLE excluded_groups(name TEXT PRIMARY KEY)")
        db.beginTransaction()
        try {
            for (k in DefaultKeywords.all()) {
                db.insertWithOnConflict("keywords", null, ContentValues().apply {
                    put("category", k.category.name); put("term", k.term)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    // ---------- palabras clave ----------
    fun keywords(): List<Keyword> = readableDatabase.rawQuery(
        "SELECT category, term FROM keywords ORDER BY category, term", null).use { c ->
        buildList { while (c.moveToNext()) Category.fromName(c.getString(0))?.let { add(Keyword(it, c.getString(1))) } }
    }

    fun keywords(cat: Category): List<String> = keywords().filter { it.category == cat }.map { it.term }

    fun replaceKeywords(cat: Category, terms: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("keywords", "category=?", arrayOf(cat.name))
            terms.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().forEach {
                db.insertWithOnConflict("keywords", null, ContentValues().apply {
                    put("category", cat.name); put("term", it)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun addKeyword(cat: Category, term: String) {
        writableDatabase.insertWithOnConflict("keywords", null, ContentValues().apply {
            put("category", cat.name); put("term", term.trim().lowercase())
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    // ---------- oportunidades ----------
    fun insertOpportunity(o: Opportunity): Long = writableDatabase.insert("opportunities", null, ContentValues().apply {
        put("time", o.time); put("grp", o.group); put("sender", o.sender); put("text", o.text.take(1500))
        put("score", o.score); put("priority", o.priority); put("detected", o.detected)
        put("reasons", o.reasons); put("status", o.status); put("alerted", if (o.alerted) 1 else 0)
    })

    fun opportunities(limit: Int = 300, filter: String? = null): List<Opportunity> {
        val where = if (filter == null) "" else "WHERE status=?"
        val args = if (filter == null) null else arrayOf(filter)
        return readableDatabase.rawQuery(
            "SELECT id,time,grp,sender,text,score,priority,detected,reasons,status,alerted FROM opportunities $where ORDER BY time DESC LIMIT $limit",
            args).use { c ->
            buildList {
                while (c.moveToNext()) add(Opportunity(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getInt(5), c.getString(6), c.getString(7), c.getString(8), c.getString(9), c.getInt(10) == 1))
            }
        }
    }

    fun opportunity(id: Long) = opportunities(5000).firstOrNull { it.id == id }

    fun setStatus(id: Long, status: String) {
        writableDatabase.update("opportunities", ContentValues().apply { put("status", status) }, "id=?", arrayOf(id.toString()))
    }

    /** Estadísticas: cuántas por prioridad y estado, hoy y en total. */
    fun stats(since: Long): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        readableDatabase.rawQuery("SELECT priority, COUNT(*) FROM opportunities WHERE time>=? GROUP BY priority",
            arrayOf(since.toString())).use { c -> while (c.moveToNext()) out["hoy_" + c.getString(0)] = c.getInt(1) }
        readableDatabase.rawQuery("SELECT status, COUNT(*) FROM opportunities GROUP BY status", null)
            .use { c -> while (c.moveToNext()) out[c.getString(0)] = c.getInt(1) }
        readableDatabase.rawQuery("SELECT grp, COUNT(*) n FROM opportunities GROUP BY grp ORDER BY n DESC LIMIT 1", null)
            .use { c -> if (c.moveToNext()) out["top:" + c.getString(0)] = c.getInt(1) }
        return out
    }

    // ---------- deduplicación ----------
    override fun checkAndPut(key: String, now: Long, windowMs: Long): Boolean {
        val db = writableDatabase
        val prev = db.rawQuery("SELECT t FROM seen WHERE k=?", arrayOf(key)).use { if (it.moveToNext()) it.getLong(0) else null }
        if (prev != null && now - prev < windowMs) return true
        db.insertWithOnConflict("seen", null, ContentValues().apply { put("k", key); put("t", now) }, SQLiteDatabase.CONFLICT_REPLACE)
        return false
    }

    fun prune(now: Long) {
        writableDatabase.delete("seen", "t<?", arrayOf((now - 3L * 24 * 3600 * 1000).toString()))
        writableDatabase.delete("term_counts", "state='PENDIENTE' AND n<? AND last<?",
            arrayOf(SUGGEST_MIN.toString(), (now - 30L * 24 * 3600 * 1000).toString()))
    }

    // ---------- marcas nuevas ----------
    fun countTerm(term: String, now: Long, example: String) {
        val db = writableDatabase
        val updated = db.compileStatement("UPDATE term_counts SET n=n+1, last=?, example=? WHERE term=?").apply {
            bindLong(1, now); bindString(2, example.take(160)); bindString(3, term)
        }.executeUpdateDelete()
        if (updated == 0) db.insert("term_counts", null, ContentValues().apply {
            put("term", term); put("n", 1); put("last", now); put("example", example.take(160))
        })
    }

    fun suggestions(): List<Suggestion> = readableDatabase.rawQuery(
        "SELECT term,n,last,example FROM term_counts WHERE state='PENDIENTE' AND n>=? ORDER BY n DESC LIMIT 100",
        arrayOf(SUGGEST_MIN.toString())).use { c ->
        buildList { while (c.moveToNext()) add(Suggestion(c.getString(0), c.getInt(1), c.getLong(2), c.getString(3))) }
    }

    fun resolveSuggestion(term: String, approvedAs: Category?) {
        writableDatabase.update("term_counts", ContentValues().apply {
            put("state", if (approvedAs != null) "APROBADA" else "DESCARTADA")
        }, "term=?", arrayOf(term))
        if (approvedAs != null) addKeyword(approvedAs, term)
    }

    // ---------- grupos excluidos ----------
    fun excludedGroups(): Set<String> = readableDatabase.rawQuery("SELECT name FROM excluded_groups", null)
        .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    fun setExcludedGroups(names: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("excluded_groups", null, null)
            names.map { it.trim() }.filter { it.isNotBlank() }.distinct().forEach {
                db.insert("excluded_groups", null, ContentValues().apply { put("name", it) })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
