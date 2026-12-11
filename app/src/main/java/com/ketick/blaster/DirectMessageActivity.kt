package com.ketick.blaster

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.CheckBox
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Hantar ke satu nombor tanpa perlu simpan kenalan. */
class DirectMessageActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Hantar Terus"
        val prefs = Prefs(this)
        val f = Form(this)

        f.head("Nombor")
        val etPhone = f.input("0123456789", number = true)
        f.head("Mesej")
        val etMsg = f.input("Tulis mesej...", multi = true)
        val cbAuto = f.add(CheckBox(this).apply {
            text = "Tekan Send secara automatik (perlu Accessibility)"
            isChecked = AutoSendService.instance != null
        })
        f.note("Guna ${if (prefs.business) "WA Business" else "WhatsApp"}. Tukar di skrin utama.")

        f.button("HANTAR") {
            val phone = Phone.normalize(etPhone.text.toString())
            val text = etMsg.text.toString()
            when {
                phone == null -> toast("Nombor tidak sah")
                cbAuto.isChecked -> {
                    val svc = AutoSendService.instance
                    if (svc == null) toast("Hidupkan Accessibility dulu")
                    else if (!svc.sendOne(phone, text)) toast("Kempen sedang berjalan. Hentikan dulu.")
                }
                else -> openChat(prefs.pkg, phone, text)
            }
        }
        setContentView(f.scroll)
    }

    private fun openChat(pkg: String, phone: String, text: String) {
        val url = "https://api.whatsapp.com/send?phone=$phone&text=${Uri.encode(text)}"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg))
        } catch (_: Exception) {
            toast("$pkg tiada di telefon ini")
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
