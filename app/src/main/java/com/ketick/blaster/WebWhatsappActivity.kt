package com.ketick.blaster

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * WhatsApp Web dalam app. Boleh guna biasa, atau jalankan kempen teks
 * dari senarai yang sama tanpa app WhatsApp (sesuai untuk tablet / telefon kedua).
 */
class WebWhatsappActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var db: Db
    private lateinit var prefs: Prefs
    private val h = Handler(Looper.getMainLooper())

    private var running = false
    private var current: String? = null
    private var waited = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "WA Web"
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        db = Db.get(this)
        prefs = Prefs(this)

        status = TextView(this).apply {
            setPadding(24, 12, 24, 12)
            textSize = 13f
            text = "Log masuk: di WA Web pilih 'Log masuk dengan nombor telefon' jika tak boleh imbas QR."
        }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.userAgentString = DESKTOP_UA
            webViewClient = WebViewClient()
        }
        CookieManager.getInstance().setAcceptCookie(true)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(status)
        root.addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        if (savedInstanceState == null) web.loadUrl(HOME) else web.restoreState(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Mula kempen").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(0, 2, 0, "Henti").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(0, 3, 0, "Muat semula")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> start()
            2 -> stop("Dihentikan")
            3 -> web.loadUrl(HOME)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!running && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        stop("Ditutup")
        web.destroy()
        super.onDestroy()
    }

    // ---------- kempen melalui WA Web (teks sahaja) ----------

    private fun start() {
        if (running) return
        if (prefs.message.isBlank()) { say("Tulis mesej di skrin utama dulu"); return }
        if (AutoSendService.isRunning) { say("Kempen Accessibility sedang berjalan. Hentikan dulu."); return }
        running = true
        step()
    }

    private fun stop(reason: String) {
        running = false
        current = null
        h.removeCallbacksAndMessages(null)
        say(reason)
    }

    private fun step() {
        if (!running) return
        if (db.sentToday() >= prefs.dailyCap) { stop("Had harian ${prefs.dailyCap} dicapai"); return }
        val next = db.next() ?: run { stop("Selesai. Semua kenalan telah diproses."); return }
        val (phone, name) = next
        var text = Template.render(prefs.message, name)
        if (prefs.footer) text += Prefs.FOOTER

        current = phone
        waited = 0
        say("Menghantar ke $phone · baki ${db.count("pending")}")
        web.loadUrl("https://web.whatsapp.com/send?phone=$phone&text=${Uri.encode(text)}")
        h.postDelayed({ poll() }, 3000)
    }

    /** Semak setiap saat: butang Send ada → klik. Dialog nombor tak sah → gagal. */
    private fun poll() {
        val ph = current ?: return
        web.evaluateJavascript(JS_SEND) { raw ->
            if (!running || current != ph) return@evaluateJavascript
            when (raw?.trim('"')) {
                "sent" -> {
                    db.mark(ph, "sent")
                    current = null
                    next()
                }
                "invalid" -> {
                    db.mark(ph, "failed", "bukan pengguna WhatsApp")
                    current = null
                    next()
                }
                else -> {
                    waited++
                    if (waited > 45) {
                        db.mark(ph, "failed", "timeout")
                        current = null
                        next()
                    } else h.postDelayed({ poll() }, 1000)
                }
            }
        }
    }

    private fun next() {
        val ms = prefs.randomDelayMs() + 2000   // +2s supaya mesej sempat keluar sebelum muat halaman baru
        say("Dihantar ${db.count("sent")} · Gagal ${db.count("failed")} · jeda ${ms / 1000}s")
        h.postDelayed({ step() }, ms)
    }

    private fun say(s: String) { status.text = s }

    companion object {
        private const val HOME = "https://web.whatsapp.com/"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val JS_SEND = """
            (function(){
              var d = document.querySelector('[role="dialog"]');
              if (d && /invalid|tidak sah|not on WhatsApp/i.test(d.innerText)) {
                var ok = d.querySelector('button'); if (ok) ok.click();
                return 'invalid';
              }
              var b = document.querySelector('button[aria-label="Send"]')
                   || document.querySelector('button[aria-label="Hantar"]')
                   || document.querySelector('[data-icon="send"]')
                   || document.querySelector('[data-icon="wds-ic-send-filled"]');
              if (b) { (b.closest('button') || b).click(); return 'sent'; }
              return 'wait';
            })();
        """.trimIndent()
    }
}
