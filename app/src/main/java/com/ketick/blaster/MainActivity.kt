package com.ketick.blaster

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var db: Db
    private lateinit var prefs: Prefs
    private val h = Handler(Looper.getMainLooper())

    private lateinit var tvStatus: TextView
    private lateinit var btnA11y: Button
    private lateinit var btnNotif: Button
    private lateinit var btnImg: Button
    private lateinit var etPaste: EditText
    private lateinit var etMsg: EditText
    private lateinit var etMin: EditText
    private lateinit var etMax: EditText
    private lateinit var etCap: EditText
    private lateinit var cbFooter: CheckBox
    private lateinit var cbFast: CheckBox
    private lateinit var rbWa: RadioButton
    private lateinit var rbW4b: RadioButton

    private val pickCsv = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
        importText(text)
    }

    private val pickImg = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val dir = File(filesDir, "media").apply { mkdirs() }
        contentResolver.openInputStream(uri)?.use { input ->
            File(dir, "campaign.jpg").outputStream().use { input.copyTo(it) }
        }
        prefs.hasImage = true
        refreshImg()
    }

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        db = Db.get(this)
        prefs = Prefs(this)

        tvStatus = findViewById(R.id.tvStatus)
        btnA11y = findViewById(R.id.btnA11y)
        btnNotif = findViewById(R.id.btnNotif)
        btnImg = findViewById(R.id.btnImg)
        etPaste = findViewById(R.id.etPaste)
        etMsg = findViewById(R.id.etMsg)
        etMin = findViewById(R.id.etMin)
        etMax = findViewById(R.id.etMax)
        etCap = findViewById(R.id.etCap)
        cbFooter = findViewById(R.id.cbFooter)
        cbFast = findViewById(R.id.cbFast)
        rbWa = findViewById(R.id.rbWa)
        rbW4b = findViewById(R.id.rbW4b)

        etMsg.setText(prefs.message)
        cbFooter.isChecked = prefs.footer
        cbFast.isChecked = prefs.fast
        if (prefs.business) rbW4b.isChecked = true else rbWa.isChecked = true
        etMin.setText(prefs.minDelay.toString())
        etMax.setText(prefs.maxDelay.toString())
        etCap.setText(prefs.dailyCap.toString())

        findViewById<Button>(R.id.btnDirect).setOnClickListener {
            saveSettings(); startActivity(Intent(this, DirectMessageActivity::class.java))
        }
        findViewById<Button>(R.id.btnBot).setOnClickListener {
            startActivity(Intent(this, ChatbotActivity::class.java))
        }
        findViewById<Button>(R.id.btnWeb).setOnClickListener {
            saveSettings(); startActivity(Intent(this, WebWhatsappActivity::class.java))
        }
        btnA11y.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Pilih 'DB Blaster' dan hidupkan")
        }
        btnNotif.setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }
        findViewById<Button>(R.id.btnCsv).setOnClickListener {
            pickCsv.launch(arrayOf("text/*", "application/vnd.ms-excel", "application/octet-stream"))
        }
        findViewById<Button>(R.id.btnPaste).setOnClickListener {
            importText(etPaste.text.toString())
            etPaste.setText("")
        }
        btnImg.setOnClickListener {
            if (prefs.hasImage) {
                AlertDialog.Builder(this)
                    .setMessage("Buang gambar kempen?")
                    .setPositiveButton("Buang") { _, _ ->
                        File(filesDir, "media/campaign.jpg").delete()
                        prefs.hasImage = false
                        refreshImg()
                    }
                    .setNeutralButton("Tukar") { _, _ -> pickImg.launch(arrayOf("image/*")) }
                    .setNegativeButton("Batal", null)
                    .show()
            } else pickImg.launch(arrayOf("image/*"))
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener { startCampaign() }
        findViewById<Button>(R.id.btnStop).setOnClickListener {
            AutoSendService.instance?.stop("Dihentikan oleh anda")
            refresh()
        }
        findViewById<Button>(R.id.btnReport).setOnClickListener { showReport() }
        findViewById<Button>(R.id.btnRetry).setOnClickListener {
            db.resetFailed(); refresh(); toast("Yang gagal dimasukkan semula ke giliran")
        }
        findViewById<Button>(R.id.btnClear).setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Padam semua kenalan dan laporan? Senarai STOP dikekalkan.")
                .setPositiveButton("Padam") { _, _ -> db.clearContacts(); refresh() }
                .setNegativeButton("Batal", null)
                .show()
        }

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        refreshImg()
    }

    override fun onResume() {
        super.onResume()
        h.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(ticker)
        saveSettings()
    }

    private fun saveSettings() {
        prefs.message = etMsg.text.toString()
        prefs.footer = cbFooter.isChecked
        prefs.fast = cbFast.isChecked
        prefs.business = rbW4b.isChecked
        prefs.minDelay = etMin.text.toString().toIntOrNull() ?: 25
        prefs.maxDelay = etMax.text.toString().toIntOrNull() ?: 60
        prefs.dailyCap = etCap.text.toString().toIntOrNull() ?: 150
    }

    private fun startCampaign() {
        saveSettings()
        val svc = AutoSendService.instance
        when {
            svc == null -> toast("Hidupkan Accessibility dulu")
            prefs.message.isBlank() -> toast("Tulis mesej dulu")
            db.count("pending") == 0 -> toast("Tiada kenalan dalam giliran")
            !isInstalled(prefs.pkg) -> toast("${if (prefs.business) "WA Business" else "WhatsApp"} tiada di telefon ini")
            else -> {
                svc.start()
                toast("Kempen bermula. Biarkan skrin hidup dan jangan sentuh telefon.")
            }
        }
        refresh()
    }

    private fun importText(text: String) {
        val rows = Phone.parseLines(text)
        var added = 0
        for ((phone, name) in rows) if (db.add(phone, name)) added++
        toast("Ditambah $added kenalan baru (${rows.size - added} duplikat)")
        refresh()
    }

    private fun showReport() {
        val rows = db.report()
        AlertDialog.Builder(this)
            .setTitle("Laporan (${rows.size})")
            .setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, rows), null)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun refresh() {
        val on = AutoSendService.instance != null
        btnA11y.text = if (on) "✓ Accessibility hidup" else "1. Hidupkan Accessibility (wajib)"
        btnNotif.text = if (notifListenerOn()) "✓ Pengesan STOP & Chatbot hidup" else "2. Hidupkan pengesan STOP & Chatbot"

        val state = when {
            AutoSendService.isRunning -> "▶ BERJALAN"
            else -> "■ Berhenti"
        }
        tvStatus.text = buildString {
            append("$state\n")
            append("Giliran ${db.count("pending")} · Dihantar ${db.count("sent")} · Gagal ${db.count("failed")}\n")
            append("Hari ini ${db.sentToday()}/${prefs.dailyCap} · STOP ${db.optOutCount()}")
            val s = AutoSendService.status
            if (s.isNotBlank()) append("\n$s")
        }
    }

    private fun refreshImg() {
        btnImg.text = if (prefs.hasImage) "✓ Gambar dilampirkan (tekan untuk ubah)" else "Lampirkan gambar (pilihan)"
    }

    private fun notifListenerOn(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, ReplyListener::class.java).flattenToString()
        return flat.split(':').any { it == me }
    }

    private fun isInstalled(pkg: String): Boolean = try {
        packageManager.getPackageInfo(pkg, 0); true
    } catch (_: Exception) {
        false
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
