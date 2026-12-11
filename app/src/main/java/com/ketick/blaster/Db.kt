package com.ketick.blaster

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Calendar

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "blaster.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE contacts(" +
                "phone TEXT PRIMARY KEY, name TEXT, " +
                "status TEXT NOT NULL DEFAULT 'pending', note TEXT, sent_at INTEGER)"
        )
        db.execSQL("CREATE TABLE optout(phone TEXT PRIMARY KEY, at INTEGER)")
        createV2(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createV2(db)
    }

    /** v2: peraturan chatbot dan senarai penghantar yang pernah dapat mesej alu-aluan. */
    private fun createV2(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS rules(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, keywords TEXT NOT NULL, " +
                "reply TEXT NOT NULL, exact INTEGER NOT NULL DEFAULT 0, enabled INTEGER NOT NULL DEFAULT 1)"
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS seen(sender TEXT PRIMARY KEY, at INTEGER)")
    }

    // ---------- chatbot ----------

    data class Rule(
        val id: Long = 0,
        val keywords: String,
        val reply: String,
        val exact: Boolean = false,
        val enabled: Boolean = true,
    ) {
        val keys get() = keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun rules(): List<Rule> {
        val out = ArrayList<Rule>()
        readableDatabase.rawQuery("SELECT id, keywords, reply, exact, enabled FROM rules ORDER BY id", null)
            .use { c ->
                while (c.moveToNext()) out.add(
                    Rule(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3) == 1, c.getInt(4) == 1)
                )
            }
        return out
    }

    fun saveRule(r: Rule) {
        val cv = ContentValues().apply {
            put("keywords", r.keywords)
            put("reply", r.reply)
            put("exact", if (r.exact) 1 else 0)
            put("enabled", if (r.enabled) 1 else 0)
        }
        if (r.id == 0L) writableDatabase.insert("rules", null, cv)
        else writableDatabase.update("rules", cv, "id=?", arrayOf(r.id.toString()))
    }

    fun deleteRule(id: Long) {
        writableDatabase.delete("rules", "id=?", arrayOf(id.toString()))
    }

    /**
     * Cari balasan untuk mesej masuk. Kata kunci "*" = balasan lalai,
     * hanya dipakai bila tiada peraturan lain yang padan.
     */
    fun matchRule(text: String): String? {
        val t = text.trim()
        var fallback: String? = null
        for (r in rules()) {
            if (!r.enabled) continue
            for (k in r.keys) {
                if (k == "*") { if (fallback == null) fallback = r.reply; continue }
                val hit = if (r.exact) t.equals(k, ignoreCase = true) else t.contains(k, ignoreCase = true)
                if (hit) return r.reply
            }
        }
        return fallback
    }

    /** Pulang true jika penghantar ini belum pernah dilihat (lalu direkod). */
    fun firstSeen(sender: String): Boolean {
        val cv = ContentValues().apply {
            put("sender", sender)
            put("at", System.currentTimeMillis())
        }
        return writableDatabase.insertWithOnConflict("seen", null, cv, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun clearSeen() {
        writableDatabase.execSQL("DELETE FROM seen")
    }

    /** Tambah kenalan. Pulang true jika baru (bukan duplikat). */
    fun add(phone: String, name: String): Boolean {
        val cv = ContentValues().apply {
            put("phone", phone)
            put("name", name)
        }
        return writableDatabase.insertWithOnConflict(
            "contacts", null, cv, SQLiteDatabase.CONFLICT_IGNORE
        ) != -1L
    }

    /** Kenalan seterusnya yang belum dihantar dan tidak opt-out. */
    fun next(): Pair<String, String>? {
        readableDatabase.rawQuery(
            "SELECT phone, name FROM contacts WHERE status='pending' " +
                "AND phone NOT IN (SELECT phone FROM optout) ORDER BY rowid LIMIT 1",
            null
        ).use { c ->
            return if (c.moveToFirst()) c.getString(0) to (c.getString(1) ?: "") else null
        }
    }

    fun mark(phone: String, status: String, note: String? = null) {
        val cv = ContentValues().apply {
            put("status", status)
            put("note", note)
            put("sent_at", System.currentTimeMillis())
        }
        writableDatabase.update("contacts", cv, "phone=?", arrayOf(phone))
    }

    fun count(status: String): Int =
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM contacts WHERE status=? " +
                (if (status == "pending") "AND phone NOT IN (SELECT phone FROM optout)" else ""),
            arrayOf(status)
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun sentToday(): Int {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM contacts WHERE status='sent' AND sent_at>=?",
            arrayOf(start.toString())
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    fun optOut(phone: String) {
        val cv = ContentValues().apply {
            put("phone", phone)
            put("at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("optout", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun optOutCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM optout", null)
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun phoneByName(name: String): String? =
        readableDatabase.rawQuery(
            "SELECT phone FROM contacts WHERE name=? COLLATE NOCASE LIMIT 1", arrayOf(name)
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    fun resetFailed() {
        writableDatabase.execSQL("UPDATE contacts SET status='pending', note=NULL WHERE status='failed'")
    }

    fun clearContacts() {
        writableDatabase.execSQL("DELETE FROM contacts")
    }

    fun report(limit: Int = 1000): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT c.phone, c.name, c.status, c.note, " +
                "(SELECT 1 FROM optout o WHERE o.phone=c.phone) FROM contacts c " +
                "ORDER BY c.rowid LIMIT $limit",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val st = if (!c.isNull(4)) "STOP" else c.getString(2)
                val note = c.getString(3)?.let { " ($it)" } ?: ""
                out.add("${c.getString(0)}  ${c.getString(1) ?: ""}\n→ $st$note")
            }
        }
        return out
    }

    companion object {
        @Volatile private var inst: Db? = null
        fun get(ctx: Context): Db =
            inst ?: synchronized(this) { inst ?: Db(ctx.applicationContext).also { inst = it } }
    }
}
