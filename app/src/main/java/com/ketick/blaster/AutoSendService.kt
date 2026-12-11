package com.ketick.blaster

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import java.io.File

/**
 * Enjin kempen. Buka chat WhatsApp untuk setiap kenalan, tunggu butang Send
 * muncul, tekan, kembali ke Home, tunggu jeda rawak, ulang.
 */
class AutoSendService : AccessibilityService() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var db: Db
    private lateinit var prefs: Prefs

    private var running = false
    private var awaiting: String? = null   // nombor yang sedang menunggu klik Send
    private var oneShot = false            // true = Hantar Terus (satu mesej, bukan kempen)
    private var lastMsg = ""

    private val timeout = Runnable {
        val ph = awaiting ?: return@Runnable
        awaiting = null
        if (oneShot) {
            oneShot = false
            lastMsg = "Hantar Terus: butang Send tidak dijumpai"
            return@Runnable
        }
        db.mark(ph, "failed", "timeout")
        performGlobalAction(GLOBAL_ACTION_HOME)
        scheduleNext()
    }

    override fun onServiceConnected() {
        db = Db.get(this)
        prefs = Prefs(this)
        instance = this
        makeChannel()
    }

    override fun onDestroy() {
        if (::db.isInitialized) stop("Accessibility dimatikan")
        instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    // ---------- kawalan ----------

    fun start() {
        if (running) return
        running = true
        lastMsg = "Kempen bermula"
        step()
    }

    /** Hantar Terus: buka chat satu nombor dan tekan Send. Pulang false jika kempen sedang berjalan. */
    fun sendOne(phone: String, text: String): Boolean {
        if (running || awaiting != null) return false
        try {
            startActivity(buildIntent(phone, text, withImage = false))
        } catch (e: Exception) {
            lastMsg = "Gagal buka ${prefs.pkg}: ${e.message}"
            return false
        }
        oneShot = true
        awaiting = phone
        h.postDelayed(timeout, 25_000)
        return true
    }

    fun stop(reason: String) {
        running = false
        oneShot = false
        awaiting = null
        h.removeCallbacksAndMessages(null)
        lastMsg = reason
        notifyProgress(reason, ongoing = false)
    }

    private fun step() {
        if (!running) return
        if (db.sentToday() >= prefs.dailyCap) {
            stop("Had harian ${prefs.dailyCap} dicapai. Sambung esok.")
            return
        }
        val next = db.next()
        if (next == null) {
            stop("Selesai. Semua kenalan telah diproses.")
            return
        }
        val (phone, name) = next
        var text = Template.render(prefs.message, name)
        if (prefs.footer) text += Prefs.FOOTER

        try {
            startActivity(buildIntent(phone, text))
        } catch (e: Exception) {
            db.mark(phone, "failed", "WhatsApp tiada")
            stop("Gagal buka ${prefs.pkg}: ${e.message}")
            return
        }
        awaiting = phone
        h.postDelayed(timeout, 25_000)
        notifyProgress("Menghantar ke $phone", ongoing = true)
    }

    private fun scheduleNext() {
        if (!running) return
        val ms = prefs.randomDelayMs()
        notifyProgress("Jeda ${ms / 1000}s sebelum seterusnya", ongoing = true)
        h.postDelayed({ step() }, ms)
    }

    private fun buildIntent(phone: String, text: String, withImage: Boolean = true): Intent {
        val img = File(filesDir, "media/campaign.jpg")
        return if (withImage && prefs.hasImage && img.exists()) {
            val uri = FileProvider.getUriForFile(this, "$packageName.files", img)
            Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                setPackage(prefs.pkg)
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra("jid", "$phone@s.whatsapp.net")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val url = "https://api.whatsapp.com/send?phone=$phone&text=${Uri.encode(text)}"
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(prefs.pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    // ---------- automasi skrin WhatsApp ----------

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val ph = awaiting ?: return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return

        // Nombor tiada WhatsApp → dialog ralat
        if (hasAnyText(root, NOT_ON_WA)) {
            awaiting = null
            h.removeCallbacks(timeout)
            if (oneShot) {
                oneShot = false
                lastMsg = "Hantar Terus: $ph bukan pengguna WhatsApp"
                root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull()?.let { click(it) }
                return
            }
            db.mark(ph, "failed", "bukan pengguna WhatsApp")
            root.findAccessibilityNodeInfosByViewId("android:id/button1")
                .firstOrNull()?.let { click(it) }
            h.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 700)
            scheduleNext()
            return
        }

        if (findSend(root) == null) return

        // Butang Send ada. Tunggu sekejap (macam manusia), cari semula, tekan.
        awaiting = null
        h.removeCallbacks(timeout)

        if (oneShot) {
            oneShot = false
            h.postDelayed({
                val btn = rootInActiveWindow?.let { findSend(it) }
                lastMsg = if (btn != null && click(btn)) "Hantar Terus: dihantar ke $ph"
                else "Hantar Terus: gagal tekan Send"
            }, 500)
            return
        }

        val clickDelay = if (prefs.fast) 300L else 900L
        h.postDelayed({
            val btn = rootInActiveWindow?.let { findSend(it) }
            if (btn != null && click(btn)) db.mark(ph, "sent")
            else db.mark(ph, "failed", "butang Send hilang")
            h.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 1500)
            scheduleNext()
        }, clickDelay)
    }

    private fun findSend(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val pkg = root.packageName
        for (id in SEND_IDS) {
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id")
                .firstOrNull { it.isVisibleToUser && it.isEnabled }
                ?.let { return it }
        }
        return findByDesc(root)
    }

    private fun findByDesc(n: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (n == null || depth > 40) return null
        val d = n.contentDescription?.toString()?.trim()
        if (d != null && SEND_DESC.any { it.equals(d, ignoreCase = true) } && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) findByDesc(n.getChild(i), depth + 1)?.let { return it }
        return null
    }

    private fun hasAnyText(root: AccessibilityNodeInfo, needles: List<String>): Boolean =
        needles.any { root.findAccessibilityNodeInfosByText(it).isNotEmpty() }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null) {
            if (n.isClickable) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            n = n.parent
        }
        return false
    }

    // ---------- notifikasi ----------

    private fun makeChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH, "Kempen", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun notifyProgress(line: String, ongoing: Boolean) {
        lastMsg = line
        val sent = db.count("sent")
        val fail = db.count("failed")
        val left = db.count("pending")
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CH)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle("Dihantar $sent · Gagal $fail · Baki $left")
            .setContentText(line)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(1, n)
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val CH = "kempen"
        private val SEND_IDS = listOf("send", "send_btn", "send_media_btn")
        private val SEND_DESC = listOf("Send", "Hantar", "Kirim")
        private val NOT_ON_WA = listOf(
            "isn't on WhatsApp", "is not on WhatsApp", "not on WhatsApp",
            "tidak menggunakan WhatsApp", "tiada di WhatsApp"
        )

        @Volatile var instance: AutoSendService? = null
            private set

        val isRunning get() = instance?.running == true
        val status get() = instance?.lastMsg ?: ""
    }
}
