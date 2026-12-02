package uz.beta.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var sw: Switch
    private lateinit var etUser: EditText
    private lateinit var etBot: EditText
    private lateinit var etKey: EditText
    private val prefs by lazy { getSharedPreferences("beta", 0) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String) = TextView(this).apply { text = t; setTextColor(0xFF9AA3C0.toInt()); textSize = 13f; setPadding(0, dp(14), 0, dp(4)) }
    private fun field(hint: String, value: String, pw: Boolean = false) = EditText(this).apply {
        setHint(hint); setText(value); setTextColor(Color.WHITE); setHintTextColor(0xFF5A6280.toInt())
        inputType = if (pw) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
        setSingleLine(true)
    }
    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(40)) }
        val sc = ScrollView(this).apply { setBackgroundColor(0xFF0B0D17.toInt()); addView(col) }
        setContentView(sc)

        col.addView(TextView(this).apply { text = "BETA"; setTextColor(Color.WHITE); textSize = 34f; typeface = android.graphics.Typeface.DEFAULT_BOLD })
        status = TextView(this).apply { setTextColor(0xFFB8C0E0.toInt()); textSize = 14f; setPadding(0, dp(8), 0, dp(8)) }
        col.addView(status)

        sw = Switch(this).apply { text = "Beta tinglasin  "; setTextColor(Color.WHITE); textSize = 18f; setPadding(0, dp(8), 0, dp(8)) }
        sw.setOnCheckedChangeListener { _, on -> toggle(on) }
        col.addView(sw)

        col.addView(label("Sizning ismingiz"))
        etUser = field("Masalan: Alisher", prefs.getString("user", "") ?: ""); col.addView(etUser)
        col.addView(label("Yordamchi ismi (shuni aytsangiz javob beradi)"))
        etBot = field("Beta", prefs.getString("bot", "Beta") ?: "Beta"); col.addView(etBot)
        col.addView(label("Gemini AI kaliti (savollarga javob uchun, ixtiyoriy)"))
        etKey = field("AIza...", prefs.getString("ai", "") ?: "", true); col.addView(etKey)
        col.addView(btn("Saqlash") { save(); Toast.makeText(this, "Saqlandi", Toast.LENGTH_SHORT).show() })

        col.addView(label("Ruxsatlar (hammasini bir martadan bering)"))
        col.addView(btn("1. Mikrofon, kontaktlar, qo'ng'iroq ruxsati") { askPerms() })
        col.addView(btn("2. Boshqa ilovalar ustida ko'rsatish") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        col.addView(btn("3. Telefonni boshqarish (Maxsus imkoniyatlar → BETA)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        col.addView(btn("4. Batareya cheklovini o'chirish (fonda ishlashi uchun)") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })
        col.addView(label("Buyruq namunalari: «Salom Beta», «chiroqni yoq», «akamga qo'ng'iroq qil», «telegramga kir», «ob-havo», «5 daqiqaga taymer qo'y», «orqaga qayt», «ekranni qulfla», «Toshkent qaysi davlat poytaxti?»"))
    }

    private fun save() {
        prefs.edit().putString("user", etUser.text.toString().trim())
            .putString("bot", etBot.text.toString().trim().ifEmpty { "Beta" })
            .putString("ai", etKey.text.toString().trim()).apply()
    }

    private fun askPerms() {
        val l = arrayListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        if (Build.VERSION.SDK_INT >= 33) l.add("android.permission.POST_NOTIFICATIONS")
        requestPermissions(l.toTypedArray(), 1)
    }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun toggle(on: Boolean) {
        save()
        if (on) {
            if (!has(Manifest.permission.RECORD_AUDIO)) { sw.isChecked = false; askPerms(); return }
            startForegroundService(Intent(this, ListenService::class.java))
        } else stopService(Intent(this, ListenService::class.java))
        prefs.edit().putBoolean("on", on).apply()
        sw.postDelayed({ refresh() }, 800)
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { refresh() }

    private fun refresh() {
        fun m(b: Boolean) = if (b) "✅" else "❌"
        status.text = "${m(has(Manifest.permission.RECORD_AUDIO))} Mikrofon   ${m(has(Manifest.permission.READ_CONTACTS))} Kontaktlar   ${m(has(Manifest.permission.CALL_PHONE))} Qo'ng'iroq\n" +
            "${m(Settings.canDrawOverlays(this))} Ilovalar ustida   ${m(BetaAccess.instance != null)} Telefonni boshqarish"
        sw.setOnCheckedChangeListener(null)
        sw.isChecked = ListenService.running
        sw.setOnCheckedChangeListener { _, on -> toggle(on) }
    }
}
