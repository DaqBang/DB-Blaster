package com.ketick.blaster

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Baca notifikasi WhatsApp sahaja.
 * 1. Balasan STOP → nombor masuk senarai opt-out.
 * 2. Chatbot → balas ikut kata kunci terus dari notifikasi (butang Reply).
 * 3. Mesej alu-aluan → dihantar sekali kepada penghantar baru.
 */
class ReplyListener : NotificationListenerService() {

    /** Mesej yang sudah diproses (elak proses dua kali bila notifikasi dikemas kini). */
    private val handled = HashMap<String, Long>()

    /** Balasan yang kita sendiri hantar (elak bot membalas dirinya sendiri). */
    private val ourReplies = HashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != "com.whatsapp" && sbn.packageName != "com.whatsapp.w4b") return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras
        if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return
        if (title.equals("WhatsApp", ignoreCase = true) || title.equals("WhatsApp Business", ignoreCase = true)) return
        val msg = lastIncoming(ex) ?: return
        val text = msg.trim()
        if (text.isEmpty()) return

        val now = System.currentTimeMillis()
        handled.entries.removeIf { now - it.value > 5 * 60_000 }
        ourReplies.entries.removeIf { now - it.value > 5 * 60_000 }
        if (ourReplies.containsKey(text)) return
        val key = "$title|$text"
        if (handled.containsKey(key)) return
        handled[key] = now

        val db = Db.get(this)

        if (text.uppercase() in STOP_WORDS) {
            val phone = Phone.normalize(title) ?: db.phoneByName(title) ?: return
            db.optOut(phone)
            return
        }

        val prefs = Prefs(this)
        if (!prefs.botOn) return

        val parts = ArrayList<String>()
        if (prefs.welcomeOn && prefs.welcomeMsg.isNotBlank() && db.firstSeen(title)) {
            parts.add(Template.render(prefs.welcomeMsg, title))
        }
        db.matchRule(text)?.let { parts.add(Template.render(it, title)) }
        if (parts.isEmpty()) return

        val reply = parts.joinToString("\n\n")
        if (sendReply(n, reply)) ourReplies[reply.trim()] = now
    }

    /**
     * Teks mesej masuk terakhir. Pulang null jika mesej terakhir dari kita sendiri
     * (MessagingStyle: sender kosong = pengguna telefon ini).
     */
    @Suppress("DEPRECATION")
    private fun lastIncoming(ex: Bundle): String? {
        val msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (msgs != null && msgs.isNotEmpty()) {
            val last = msgs.last() as? Bundle ?: return null
            val sender = last.getCharSequence("sender")
            val person = last.get("sender_person")
            if (sender == null && person == null) return null
            return last.getCharSequence("text")?.toString()
        }
        val t = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return null
        // "3 mesej baru" / "3 new messages" bukan mesej sebenar
        if (Regex("^\\d+ (new messages|mesej baharu|mesej baru)").containsMatchIn(t)) return null
        return t
    }

    private fun sendReply(n: Notification, reply: String): Boolean {
        val action = n.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true } ?: return false
        val inputs = action.remoteInputs
        val results = Bundle()
        for (ri in inputs) results.putCharSequence(ri.resultKey, reply)
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, results)
        return try {
            action.actionIntent.send(this, 0, intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private val STOP_WORDS = setOf("STOP", "BERHENTI", "UNSUB", "UNSUBSCRIBE")
    }
}
