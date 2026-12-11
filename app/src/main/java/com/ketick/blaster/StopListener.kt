package com.ketick.blaster

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Bila pelanggan balas STOP dalam WhatsApp, masukkan nombor dia ke senarai opt-out. */
class StopListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != "com.whatsapp" && sbn.packageName != "com.whatsapp.w4b") return
        val ex = sbn.notification.extras
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()?.uppercase() ?: return
        if (text !in STOP_WORDS) return

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return
        val db = Db.get(this)
        val phone = Phone.normalize(title) ?: db.phoneByName(title) ?: return
        db.optOut(phone)
    }

    companion object {
        private val STOP_WORDS = setOf("STOP", "BERHENTI", "UNSUB", "UNSUBSCRIBE")
    }
}
