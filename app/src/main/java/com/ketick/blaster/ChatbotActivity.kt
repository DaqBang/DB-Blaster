package com.ketick.blaster

import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial

/** Senarai peraturan auto-reply + mesej alu-aluan. */
class ChatbotActivity : AppCompatActivity() {

    private lateinit var db: Db
    private lateinit var prefs: Prefs
    private lateinit var list: ListView
    private var rules: List<Db.Rule> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Chatbot"
        db = Db.get(this)
        prefs = Prefs(this)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val f = Form(this)

        f.add(SwitchMaterial(this).apply {
            text = "Chatbot aktif"
            isChecked = prefs.botOn
            setOnCheckedChangeListener { _, on -> prefs.botOn = on }
        })
        f.note("Perlu 'Pengesan STOP & Chatbot' dihidupkan di skrin utama. Balasan dihantar terus dari notifikasi WhatsApp. Chat group diabaikan.")

        f.head("Mesej alu-aluan")
        f.add(SwitchMaterial(this).apply {
            text = "Hantar kepada penghantar baru (sekali sahaja)"
            isChecked = prefs.welcomeOn
            setOnCheckedChangeListener { _, on -> prefs.welcomeOn = on }
        })
        val etWelcome = f.input("Terima kasih hubungi DB Smarthome, {nama}! ...", multi = true)
        etWelcome.setText(prefs.welcomeMsg)
        f.button("Simpan mesej alu-aluan") {
            prefs.welcomeMsg = etWelcome.text.toString()
            toast("Disimpan")
        }
        f.button("Reset senarai penghantar dikenali") {
            db.clearSeen()
            toast("Semua orang akan dapat mesej alu-aluan semula")
        }

        f.head("Peraturan balasan")
        f.note("Kata kunci dipisah koma. * = balasan lalai jika tiada yang padan. {nama} = nama penghantar.")
        f.button("+ Tambah peraturan") { edit(null) }

        list = ListView(this).apply {
            setOnItemClickListener { _, _, pos, _ -> edit(rules[pos]) }
        }
        root.addView(f.scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.2f))
        root.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        reload()
    }

    private fun reload() {
        rules = db.rules()
        val rows = rules.map { r ->
            val off = if (r.enabled) "" else " (OFF)"
            val mode = if (r.exact) "tepat" else "mengandungi"
            "${r.keywords}  [$mode]$off\n→ ${r.reply.take(80)}"
        }
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, rows)
    }

    private fun edit(rule: Db.Rule?) {
        val f = Form(this)
        val etKeys = f.input("harga, price, berapa")
        val etReply = f.input("Pakej CCTV Tiandy 4 kamera dari RM...", multi = true)
        val cbExact = f.add(CheckBox(this).apply { text = "Padan tepat (bukan 'mengandungi')" })
        val cbOn = f.add(CheckBox(this).apply { text = "Aktif"; isChecked = true })
        rule?.let {
            etKeys.setText(it.keywords); etReply.setText(it.reply)
            cbExact.isChecked = it.exact; cbOn.isChecked = it.enabled
        }

        val dlg = AlertDialog.Builder(this)
            .setTitle(if (rule == null) "Peraturan baru" else "Ubah peraturan")
            .setView(f.scroll)
            .setPositiveButton("Simpan") { _, _ ->
                val keys = etKeys.text.toString().trim()
                val reply = etReply.text.toString().trim()
                if (keys.isEmpty() || reply.isEmpty()) { toast("Kata kunci dan balasan wajib"); return@setPositiveButton }
                db.saveRule(Db.Rule(rule?.id ?: 0, keys, reply, cbExact.isChecked, cbOn.isChecked))
                reload()
            }
            .setNegativeButton("Batal", null)
        if (rule != null) dlg.setNeutralButton("Padam") { _, _ -> db.deleteRule(rule.id); reload() }
        dlg.show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
