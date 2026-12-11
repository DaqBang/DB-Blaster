package com.ketick.blaster

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Calendar

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "blaster.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE contacts(" +
                "phone TEXT PRIMARY KEY, name TEXT, " +
                "status TEXT NOT NULL DEFAULT 'pending', note TEXT, sent_at INTEGER)"
        )
        db.execSQL("CREATE TABLE optout(phone TEXT PRIMARY KEY, at INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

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
