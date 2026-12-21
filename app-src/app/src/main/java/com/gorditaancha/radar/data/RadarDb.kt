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
    val spotter: Boolean = false,
    /** Otros grupos donde llegó el mismo mensaje reenviado (separados por \n). */
    val alsoIn: String? = null,
    /** Miniatura de la foto (ruta dentro de la app), si WhatsApp la dejó leer. */
    val photo: String? = null,
    /** Número del vendedor (formato wa.me), si WhatsApp lo pasó. */
    val phone: String? = null,
    /** Palabras clave que coincidieron, separadas por coma (para aprender gustos). */
    val terms: String? = null,
    /** Qué botones ya tocaste en esta oportunidad (para no contar dos veces). */
    val feedback: Int = 0,
    /** Lo que el vendedor mandó después de un Spotter (ver FollowUps). */
    val follow: String? = null,
)

/** Un drop anunciado en un grupo. remind: minutos antes para el aviso, -1 = sin aviso. */
data class Drop(val id: Long, val group: String, val sender: String?, val text: String, val announced: Long,
                val at: Long, val hasTime: Boolean, val remind: Int, val oppId: Long?)

data class TasteRow(val key: String, val likes: Int, val dislikes: Int)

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
class RadarDb private constructor(private val ctx: Context) :
    SQLiteOpenHelper(ctx, "radar.db", null, 7), SeenStore {

    companion object {
        @Volatile private var instance: RadarDb? = null
        fun get(ctx: Context) = instance ?: synchronized(this) {
            instance ?: RadarDb(ctx.applicationContext).also { instance = it }
        }
        const val SUGGEST_MIN = 3
        /** v0.7: drops anunciados con día y hora. remind = minutos antes para el aviso (-1 sin aviso). */
        const val DROPS_SQL = """CREATE TABLE IF NOT EXISTS drops(id INTEGER PRIMARY KEY AUTOINCREMENT, grp TEXT, sender TEXT,
            text TEXT, announced INTEGER, at INTEGER, has_time INTEGER, remind INTEGER DEFAULT -1, opp_id INTEGER)"""
    }

    /** WAL: la pantalla puede leer mientras el radar escribe (antes se esperaban y Android tiraba "no responde"). */
    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
        runCatching { db.rawQuery("PRAGMA synchronous=NORMAL", null).use { it.moveToFirst() } }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE keywords(id INTEGER PRIMARY KEY AUTOINCREMENT,
            category TEXT NOT NULL, term TEXT NOT NULL, UNIQUE(category, term))""")
        db.execSQL("""CREATE TABLE opportunities(id INTEGER PRIMARY KEY AUTOINCREMENT,
            time INTEGER, grp TEXT, sender TEXT, text TEXT, score INTEGER, priority TEXT,
            detected TEXT, reasons TEXT, status TEXT DEFAULT 'NUEVA', alerted INTEGER, spotter INTEGER DEFAULT 0,
            text_hash TEXT, also_in TEXT, photo TEXT, phone TEXT, terms TEXT, fb INTEGER DEFAULT 0, follow TEXT)""")
        db.execSQL("CREATE TABLE kw_weight(term TEXT PRIMARY KEY, pts INTEGER)")
        db.execSQL(DROPS_SQL)
        db.execSQL("CREATE TABLE taste(k TEXT PRIMARY KEY, likes INTEGER DEFAULT 0, dislikes INTEGER DEFAULT 0, last INTEGER)")
        db.execSQL("CREATE INDEX opp_hash ON opportunities(text_hash)")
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

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // v0.3: categoría Spotter
            db.execSQL("ALTER TABLE opportunities ADD COLUMN spotter INTEGER DEFAULT 0")
            // si las reglas remotas ya traían Spotter (las bajó la versión vieja, que no la conocía), cargarlas ahora
            runCatching {
                val saved = ctx.getSharedPreferences("remote", Context.MODE_PRIVATE).getString("remoteKeywords", null)
                val arr = saved?.let { org.json.JSONObject(it).optJSONArray(Category.SPOTTER.name) }
                if (arr != null) for (i in 0 until arr.length()) {
                    db.insertWithOnConflict("keywords", null, ContentValues().apply {
                        put("category", Category.SPOTTER.name); put("term", arr.optString(i).trim().lowercase())
                    }, SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
        }
        if (oldVersion < 3) {
            // v0.3.1: reenvíos en varios grupos y fotos
            db.execSQL("ALTER TABLE opportunities ADD COLUMN text_hash TEXT")
            db.execSQL("ALTER TABLE opportunities ADD COLUMN also_in TEXT")
            db.execSQL("ALTER TABLE opportunities ADD COLUMN photo TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS opp_hash ON opportunities(text_hash)")
        }
        if (oldVersion < 4) {
            // v0.4: hablarle al vendedor y gustos
            db.execSQL("ALTER TABLE opportunities ADD COLUMN phone TEXT")
            db.execSQL("ALTER TABLE opportunities ADD COLUMN terms TEXT")
            db.execSQL("ALTER TABLE opportunities ADD COLUMN fb INTEGER DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS taste(k TEXT PRIMARY KEY, likes INTEGER DEFAULT 0, dislikes INTEGER DEFAULT 0, last INTEGER)")
        }
        if (oldVersion < 5) {
            // v0.5: botones ▲ ▼ por palabra
            db.execSQL("CREATE TABLE IF NOT EXISTS kw_weight(term TEXT PRIMARY KEY, pts INTEGER)")
            // limpiar alertas viejas que eran reacciones ("Reaccionó con ❌ a: ...")
            db.execSQL("DELETE FROM opportunities WHERE text LIKE 'Reaccion%' OR text LIKE 'Reacted%' OR text LIKE 'Ha reaccionado%'")
        }
        if (oldVersion < 7) db.execSQL(DROPS_SQL)
        if (oldVersion < 6) {
            // v0.5.1: mensajes que el vendedor manda después de un Spotter
            db.execSQL("ALTER TABLE opportunities ADD COLUMN follow TEXT")
        }
    }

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

    fun removeKeyword(cat: Category, term: String) {
        writableDatabase.delete("keywords", "category=? AND term=?", arrayOf(cat.name, term))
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
        put("spotter", if (o.spotter) 1 else 0)
        put("text_hash", hashOf(o.text)); put("photo", o.photo); put("phone", o.phone); put("terms", o.terms)
    })

    /** filter: un estado (NUEVA, INTERESA...), "SPOTTER" para solo Spotter, o null para todas. */
    fun opportunities(limit: Int = 300, filter: String? = null, since: Long = 0): List<Opportunity> {
        val conds = mutableListOf("time>=?")
        val args = mutableListOf(since.toString())
        when (filter) {
            // "Todas" no muestra las descartadas: para eso está su pestaña
            null -> conds += "status!='DESCARTADA'"
            "ALL" -> {}
            "SPOTTER" -> conds += "spotter=1"
            // "P:ALTA" = sin ver de esa prioridad (sin contar Spotter), "P:SPOTTER" = Spotter sin ver
            "P:SPOTTER" -> conds += "spotter=1 AND status='NUEVA'"
            in listOf("P:ALTA", "P:MEDIA", "P:BAJA") -> { conds += "spotter=0 AND status='NUEVA' AND priority=?"; args += filter.removePrefix("P:") }
            else -> { conds += "status=?"; args += filter }
        }
        // en Spotter sube la de más puntaje; en el resto, la más nueva arriba
        val order = if (filter == "SPOTTER" || filter == "P:SPOTTER") "score DESC, time DESC" else "time DESC"
        return readableDatabase.rawQuery(
            "SELECT $COLS FROM opportunities " +
                "WHERE ${conds.joinToString(" AND ")} ORDER BY $order LIMIT $limit",
            args.toTypedArray()).use { c ->
            buildList {
                while (c.moveToNext()) add(read(c))
            }
        }
    }

    fun opportunity(id: Long): Opportunity? = readableDatabase.rawQuery(
        "SELECT $COLS FROM opportunities WHERE id=?",
        arrayOf(id.toString())).use { c ->
        if (!c.moveToNext()) null else read(c)
    }

    private val COLS = "id,time,grp,sender,text,score,priority,detected,reasons,status,alerted,spotter,also_in,photo,phone,terms,fb,follow"

    private fun read(c: android.database.Cursor) = Opportunity(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
        c.getString(4), c.getInt(5), c.getString(6), c.getString(7), c.getString(8), c.getString(9),
        c.getInt(10) == 1, c.getInt(11) == 1, c.getString(12), c.getString(13), c.getString(14), c.getString(15), c.getInt(16),
        c.getString(17))

    /** El Spotter más reciente de ese vendedor en ese grupo (sin descartar), desde [since]. */
    fun lastSpotterBy(group: String, sender: String, since: Long): Opportunity? = readableDatabase.rawQuery(
        "SELECT id FROM opportunities WHERE spotter=1 AND grp=? AND sender=? AND status!='DESCARTADA' AND time>=? ORDER BY time DESC LIMIT 1",
        arrayOf(group, sender, since.toString())).use { if (it.moveToNext()) opportunity(it.getLong(0)) else null }

    /** Cuelga un mensaje de seguido de la tarjeta; si trae más puntaje, la tarjeta sube. */
    fun addFollow(id: Long, time: Long, text: String, score: Int, terms: List<String>) {
        val o = opportunity(id) ?: return
        val allTerms = (o.terms?.split(',').orEmpty() + terms).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        writableDatabase.update("opportunities", ContentValues().apply {
            put("follow", com.gorditaancha.radar.engine.FollowUps.add(o.follow, com.gorditaancha.radar.engine.FollowUp(time, text)))
            if (score > o.score) put("score", score)
            put("terms", allTerms.joinToString(","))
        }, "id=?", arrayOf(id.toString()))
    }

    // ---------- drops ----------
    private val DROP_COLS = "id,grp,sender,text,announced,at,has_time,remind,opp_id"
    private fun readDrop(c: android.database.Cursor) = Drop(c.getLong(0), c.getString(1) ?: "", c.getString(2), c.getString(3) ?: "",
        c.getLong(4), c.getLong(5), c.getInt(6) == 1, c.getInt(7), if (c.isNull(8)) null else c.getLong(8))

    /** Drops desde [since] (por hora del drop), el más cercano primero. */
    fun drops(since: Long, until: Long = Long.MAX_VALUE): List<Drop> = readableDatabase.rawQuery(
        "SELECT $DROP_COLS FROM drops WHERE at>=? AND at<=? ORDER BY at", arrayOf(since.toString(), until.toString()))
        .use { c -> buildList { while (c.moveToNext()) add(readDrop(c)) } }

    fun drop(id: Long): Drop? = readableDatabase.rawQuery("SELECT $DROP_COLS FROM drops WHERE id=?", arrayOf(id.toString()))
        .use { c -> if (c.moveToNext()) readDrop(c) else null }

    fun dropForOpp(oppId: Long): Drop? = readableDatabase.rawQuery("SELECT $DROP_COLS FROM drops WHERE opp_id=? LIMIT 1", arrayOf(oppId.toString()))
        .use { c -> if (c.moveToNext()) readDrop(c) else null }

    /** Guarda el drop; si el mismo grupo ya anunció uno para más o menos esa hora (±3 h), lo actualiza. Devuelve (drop, esNuevo). */
    fun upsertDrop(group: String, sender: String?, text: String, announced: Long, at: Long, hasTime: Boolean): Pair<Drop, Boolean> {
        val prev = readableDatabase.rawQuery("SELECT $DROP_COLS FROM drops WHERE grp=? AND at BETWEEN ? AND ? ORDER BY at LIMIT 1",
            arrayOf(group, (at - 3 * 3_600_000L).toString(), (at + 3 * 3_600_000L).toString())).use { c -> if (c.moveToNext()) readDrop(c) else null }
        if (prev != null) {
            // si antes solo sabíamos el día y ahora dice la hora, la corregimos
            if (hasTime && !prev.hasTime) setDropTime(prev.id, at, true)
            return (drop(prev.id) ?: prev) to false
        }
        val id = writableDatabase.insert("drops", null, ContentValues().apply {
            put("grp", group); put("sender", sender); put("text", text.take(600)); put("announced", announced)
            put("at", at); put("has_time", if (hasTime) 1 else 0); put("remind", -1)
        })
        return drop(id)!! to true
    }

    fun setDropTime(id: Long, at: Long, hasTime: Boolean) {
        writableDatabase.update("drops", ContentValues().apply { put("at", at); put("has_time", if (hasTime) 1 else 0) }, "id=?", arrayOf(id.toString()))
    }
    fun setDropRemind(id: Long, minutes: Int) {
        writableDatabase.update("drops", ContentValues().apply { put("remind", minutes) }, "id=?", arrayOf(id.toString()))
    }
    fun linkDrop(id: Long, oppId: Long) {
        writableDatabase.update("drops", ContentValues().apply { put("opp_id", oppId) }, "id=?", arrayOf(id.toString()))
    }
    fun deleteDrop(id: Long) { writableDatabase.delete("drops", "id=?", arrayOf(id.toString())) }
    fun addDrop(group: String, at: Long, remind: Int): Long = writableDatabase.insert("drops", null, ContentValues().apply {
        put("grp", group); put("text", "Agendado a mano"); put("announced", System.currentTimeMillis())
        put("at", at); put("has_time", 1); put("remind", remind)
    })
    /** ¿Este grupo tiene un drop anunciado cerca de [now] (de 12 h antes a 12 h después)? */
    fun hasDropNear(group: String, now: Long): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM drops WHERE grp=? AND at BETWEEN ? AND ? LIMIT 1",
        arrayOf(group, (now - 12 * 3_600_000L).toString(), (now + 12 * 3_600_000L).toString())).use { it.moveToNext() }

    /** Huella del texto: igual para el mismo mensaje reenviado, aunque cambien emojis o espacios. */
    fun hashOf(text: String) = com.gorditaancha.radar.engine.Text.hash(com.gorditaancha.radar.engine.Text.normalize(text))

    /** La oportunidad más reciente con el mismo texto (en cualquier grupo) desde [since]. */
    fun findByText(text: String, since: Long): Opportunity? = readableDatabase.rawQuery(
        "SELECT id FROM opportunities WHERE text_hash=? AND time>=? ORDER BY time DESC LIMIT 1",
        arrayOf(hashOf(text), since.toString())).use { if (it.moveToNext()) opportunity(it.getLong(0)) else null }

    /** Anota que el mismo mensaje también llegó a otro grupo. */
    fun addAlsoIn(id: Long, group: String) {
        val o = opportunity(id) ?: return
        val groups = o.alsoIn?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        if (group == o.group || group in groups) return
        writableDatabase.update("opportunities", ContentValues().apply { put("also_in", (groups + group).joinToString("\n")) },
            "id=?", arrayOf(id.toString()))
    }

    // ---------- ajuste manual por palabra (▲ ▼) ----------
    fun weights(): Map<String, Int> = readableDatabase.rawQuery("SELECT term, pts FROM kw_weight WHERE pts!=0", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
    }

    fun weight(term: String): Int = readableDatabase.rawQuery("SELECT pts FROM kw_weight WHERE term=?", arrayOf(term))
        .use { if (it.moveToNext()) it.getInt(0) else 0 }

    /** Sube o baja de a 10 puntos, entre -40 y +40. Devuelve el valor nuevo. */
    fun nudge(term: String, delta: Int): Int {
        val v = (weight(term) + delta).coerceIn(-40, 40)
        writableDatabase.insertWithOnConflict("kw_weight", null, ContentValues().apply { put("term", term); put("pts", v) },
            SQLiteDatabase.CONFLICT_REPLACE)
        return v
    }

    // ---------- gustos ----------
    fun taste(key: String): com.gorditaancha.radar.engine.Feedback? = readableDatabase.rawQuery(
        "SELECT likes, dislikes FROM taste WHERE k=?", arrayOf(key)).use {
        if (it.moveToNext()) com.gorditaancha.radar.engine.Feedback(it.getInt(0), it.getInt(1)) else null
    }

    private fun bumpTaste(key: String, likes: Int, dislikes: Int) {
        val db = writableDatabase
        db.execSQL("INSERT OR IGNORE INTO taste(k, likes, dislikes, last) VALUES(?, 0, 0, ?)", arrayOf(key, System.currentTimeMillis()))
        db.execSQL("UPDATE taste SET likes=MAX(0, likes+?), dislikes=MAX(0, dislikes+?), last=? WHERE k=?",
            arrayOf(likes, dislikes, System.currentTimeMillis(), key))
    }

    /**
     * Aprende de un botón. kind: 1 = Me interesa, 2 = Hablarle, 4 = Descartar.
     * Cada botón cuenta una sola vez por oportunidad. Devuelve true si sumó algo nuevo.
     */
    fun feedback(id: Long, kind: Int): Boolean {
        val o = opportunity(id) ?: return false
        if (o.feedback and kind != 0) return false
        val keys = o.terms?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.map { "t:$it" }.orEmpty() +
            listOfNotNull(o.sender?.takeIf { it.isNotBlank() && it != o.group }?.let { "s:$it" })
        val (l, d) = when (kind) { 2 -> 2 to 0; 1 -> 1 to 0; else -> 0 to 1 }
        keys.forEach { bumpTaste(it, l, d) }
        // si después de descartar dice que le interesa (o al revés), se compensa
        if (kind != 4 && o.feedback and 4 != 0) keys.forEach { bumpTaste(it, 0, -1) }
        if (kind == 4 && o.feedback and 3 != 0) keys.forEach { bumpTaste(it, -1, 0) }
        writableDatabase.update("opportunities", ContentValues().apply { put("fb", o.feedback or kind) }, "id=?", arrayOf(id.toString()))
        return true
    }

    /** Deshace un descarte: vuelve a "vista" y le saca el punto negativo a sus palabras y vendedor. */
    fun undoDiscard(id: Long) {
        val o = opportunity(id) ?: return
        setStatus(id, "REVISADA")
        if (o.feedback and 4 == 0) return
        val keys = o.terms?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.map { "t:$it" }.orEmpty() +
            listOfNotNull(o.sender?.takeIf { it.isNotBlank() && it != o.group }?.let { "s:$it" })
        keys.forEach { bumpTaste(it, 0, -1) }
        writableDatabase.update("opportunities", ContentValues().apply { put("fb", o.feedback and 4.inv()) }, "id=?", arrayOf(id.toString()))
    }

    fun tasteRows(): List<TasteRow> = readableDatabase.rawQuery(
        "SELECT k, likes, dislikes FROM taste WHERE likes>0 OR dislikes>0 ORDER BY (likes-dislikes) DESC, last DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(TasteRow(c.getString(0), c.getInt(1), c.getInt(2))) }
    }

    fun clearTaste() { writableDatabase.delete("taste", null, null) }

    fun boostTerm(term: String, times: Int, now: Long, example: String) = repeat(times) { countTerm(term, now, example) }

    fun setPhone(id: Long, phone: String) {
        writableDatabase.update("opportunities", ContentValues().apply { put("phone", phone) }, "id=?", arrayOf(id.toString()))
    }

    fun setPhoto(id: Long, path: String) {
        writableDatabase.update("opportunities", ContentValues().apply { put("photo", path) }, "id=?", arrayOf(id.toString()))
    }

    /** Cuántas quedan sin ver, por tipo: SPOTTER, ALTA, MEDIA, BAJA. */
    fun unseenCounts(): Map<String, Int> {
        val out = linkedMapOf("SPOTTER" to 0, "ALTA" to 0, "MEDIA" to 0, "BAJA" to 0)
        readableDatabase.rawQuery("SELECT CASE WHEN spotter=1 THEN 'SPOTTER' ELSE priority END k, COUNT(*) FROM opportunities " +
            "WHERE status='NUEVA' GROUP BY k", null).use { c -> while (c.moveToNext()) out[c.getString(0)] = c.getInt(1) }
        return out
    }

    fun countSpotter(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM opportunities WHERE spotter=1 AND status='NUEVA'", null)
        .use { if (it.moveToNext()) it.getInt(0) else 0 }

    fun setStatus(id: Long, status: String) {
        writableDatabase.update("opportunities", ContentValues().apply { put("status", status) }, "id=?", arrayOf(id.toString()))
    }

    /** Estadísticas: cuántas por prioridad y estado, hoy y en total. */
    fun stats(since: Long): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        readableDatabase.rawQuery("SELECT priority, COUNT(*) FROM opportunities WHERE time>=? GROUP BY priority",
            arrayOf(since.toString())).use { c -> while (c.moveToNext()) out["hoy_" + c.getString(0)] = c.getInt(1) }
        readableDatabase.rawQuery("SELECT COUNT(*) FROM opportunities WHERE time>=? AND spotter=1", arrayOf(since.toString()))
            .use { c -> if (c.moveToNext()) out["hoy_SPOTTER"] = c.getInt(0) }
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

    fun resolvedSuggestions(): Map<String, String> = readableDatabase.rawQuery(
        "SELECT term,state FROM term_counts WHERE state!='PENDIENTE'", null).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
    }

    fun setSuggestionState(term: String, state: String) {
        writableDatabase.insertWithOnConflict("term_counts", null, ContentValues().apply {
            put("term", term); put("n", 0); put("last", 0); put("example", ""); put("state", state)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---------- grupos excluidos ----------
    @Volatile private var excludedCache: Set<String>? = null

    /** Se consulta en cada mensaje: se guarda en memoria y se refresca cuando la cambiás. */
    fun excludedGroups(): Set<String> = excludedCache ?: readableDatabase.rawQuery("SELECT name FROM excluded_groups", null)
        .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }.also { excludedCache = it }

    fun setExcludedGroups(names: List<String>) {
        excludedCache = null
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
