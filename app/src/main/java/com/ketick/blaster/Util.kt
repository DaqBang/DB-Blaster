package com.ketick.blaster

import android.content.Context
import kotlin.random.Random

object Phone {
    /** 012-345 6789 / +6012... / 12345678 → 60123456789. Null jika tidak sah. */
    fun normalize(raw: String): String? {
        var d = raw.filter { it.isDigit() }
        if (d.startsWith("00")) d = d.drop(2)
        if (d.startsWith("0")) d = "6$d"
        else if (d.startsWith("1") && d.length in 9..10) d = "60$d"
        return if (d.length in 10..15) d else null
    }

    /**
     * Baca baris "nama, nombor" atau "nombor, nama" (koma, ; atau tab).
     * Baris tanpa nombor sah (cth. header) diabaikan.
     */
    fun parseLines(text: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (line in text.lineSequence()) {
            val cells = line.split(',', ';', '\t').map { it.trim().trim('"') }.filter { it.isNotEmpty() }
            if (cells.isEmpty()) continue
            val idx = cells.indexOfFirst { c -> c.count { it.isDigit() } >= 8 && normalize(c) != null }
            if (idx < 0) continue
            val phone = normalize(cells[idx]) ?: continue
            val name = cells.filterIndexed { i, _ -> i != idx }.firstOrNull() ?: ""
            out.add(phone to name)
        }
        return out
    }
}

object Template {
    private val spin = Regex("\\{([^{}]*\\|[^{}]*)\\}")

    /** {nama} → nama pelanggan. {Hai|Salam|Hello} → pilih satu secara rawak. */
    fun render(template: String, name: String): String {
        var s = template.replace("{nama}", name.ifBlank { "tuan/puan" }, ignoreCase = true)
        s = spin.replace(s) { m -> m.groupValues[1].split('|').random() }
        return s
    }
}

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("blaster", Context.MODE_PRIVATE)

    var message: String
        get() = p.getString("msg", "") ?: ""
        set(v) = p.edit().putString("msg", v).apply()
    var footer: Boolean
        get() = p.getBoolean("footer", true)
        set(v) = p.edit().putBoolean("footer", v).apply()
    var business: Boolean
        get() = p.getBoolean("w4b", true)
        set(v) = p.edit().putBoolean("w4b", v).apply()
    var minDelay: Int
        get() = p.getInt("min", 25)
        set(v) = p.edit().putInt("min", v).apply()
    var maxDelay: Int
        get() = p.getInt("max", 60)
        set(v) = p.edit().putInt("max", v).apply()
    var dailyCap: Int
        get() = p.getInt("cap", 150)
        set(v) = p.edit().putInt("cap", v).apply()
    var hasImage: Boolean
        get() = p.getBoolean("img", false)
        set(v) = p.edit().putBoolean("img", v).apply()

    var fast: Boolean
        get() = p.getBoolean("fast", false)
        set(v) = p.edit().putBoolean("fast", v).apply()
    var botOn: Boolean
        get() = p.getBoolean("bot", false)
        set(v) = p.edit().putBoolean("bot", v).apply()
    var welcomeOn: Boolean
        get() = p.getBoolean("welcome_on", false)
        set(v) = p.edit().putBoolean("welcome_on", v).apply()
    var welcomeMsg: String
        get() = p.getString("welcome", "") ?: ""
        set(v) = p.edit().putString("welcome", v).apply()

    val pkg get() = if (business) "com.whatsapp.w4b" else "com.whatsapp"

    /** Mod Laju: jeda tetap 3-8 s, abaikan tetapan min/max. */
    fun randomDelayMs(): Long {
        if (fast) return Random.nextLong(3_000L, 8_001L)
        val lo = minDelay.coerceAtLeast(5)
        val hi = maxDelay.coerceAtLeast(lo)
        return Random.nextLong(lo * 1000L, hi * 1000L + 1)
    }

    companion object {
        const val FOOTER = "\n\n_Balas STOP untuk berhenti terima mesej._"
    }
}
