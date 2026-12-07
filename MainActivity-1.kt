package uz.beta.app

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("beta", 0) }
    private lateinit var bigBtn: TextView
    private lateinit var hint: TextView
    private lateinit var etUser: EditText
    private lateinit var etBot: EditText
    private lateinit var etCity: EditText
    private lateinit var etEl: EditText
    private lateinit var etVoice: EditText
    private lateinit var etAi: EditText
    private lateinit var elInfo: TextView
    private class Row(val tv: TextView, val title: String, val ok: () -> Boolean)
    private val rows = ArrayList<Row>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun title(t: String) = TextView(this).apply {
        text = t; setTextColor(0xFF8F9ABF.toInt()); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(4), dp(22), 0, dp(8))
    }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = bg(0xFF151929.toInt(), 18); setPadding(dp(14), dp(10), dp(14), dp(14))
    }
    private fun small(t: String) = TextView(this).apply { text = t; setTextColor(0xFF8F9ABF.toInt()); textSize = 12f; setPadding(0, dp(10), 0, dp(4)) }
    private fun input(hintText: String, value: String, secret: Boolean = false) = EditText(this).apply {
        hint = hintText; setText(value); setTextColor(Color.WHITE); setHintTextColor(0xFF59627F.toInt()); textSize = 15f
        background = bg(0xFF202640.toInt(), 12); setPadding(dp(12), dp(11), dp(12), dp(11)); setSingleLine(true)
        inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
    }
    private fun keyRow(et: EditText) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(et, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(context).apply {
            text = "Qo'yish"; setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            background = bg(0xFF3D5AFE.toInt(), 12); setPadding(dp(14), dp(11), dp(14), dp(11))
            setOnClickListener {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val t = cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
                if (t.isNullOrEmpty()) Toast.makeText(context, "Nusxa olingan matn yo'q", Toast.LENGTH_SHORT).show() else et.setText(t)
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
    }
    private fun permRow(parent: LinearLayout, name: String, ok: () -> Boolean, action: () -> Unit) {
        val tv = TextView(this).apply { textSize = 15f; setTextColor(Color.WHITE); setPadding(dp(4), dp(13), dp(4), dp(13)); setOnClickListener { action() } }
        parent.addView(tv); rows.add(Row(tv, name, ok))
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(28), dp(18), dp(40)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(0xFF0B0D17.toInt()); addView(col) })

        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply { setImageResource(R.mipmap.ic_launcher) }, LinearLayout.LayoutParams(dp(56), dp(56)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0)
                addView(TextView(context).apply { text = "BETA"; setTextColor(Color.WHITE); textSize = 28f; typeface = Typeface.DEFAULT_BOLD })
                addView(TextView(context).apply { text = "Ovozli yordamchi"; setTextColor(0xFF8F9ABF.toInt()); textSize = 14f })
            })
        })

        bigBtn = TextView(this).apply {
            gravity = Gravity.CENTER; textSize = 20f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            setPadding(dp(16), dp(26), dp(16), dp(26)); setOnClickListener { toggle() }
        }
        col.addView(bigBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })
        hint = TextView(this).apply { textSize = 13f; setTextColor(0xFF8F9ABF.toInt()); gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        col.addView(hint)

        col.addView(title("RUXSATLAR  (bosib yoqing)"))
        val perms = card(); col.addView(perms)
        permRow(perms, "Mikrofon, kontaktlar, qo'ng'iroq, joylashuv",
            { has(Manifest.permission.RECORD_AUDIO) && has(Manifest.permission.READ_CONTACTS) && has(Manifest.permission.CALL_PHONE) }) { askPerms() }
        permRow(perms, "Boshqa ilovalar ustida ko'rsatish", { Settings.canDrawOverlays(this) }) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permRow(perms, "Telefonni boshqarish (Maxsus imkoniyatlar → BETA)", { BetaAccess.instance != null }) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        permRow(perms, "Fonda to'xtab qolmasligi (batareya cheklovi)", {
            (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
        }) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }

        col.addView(title("PROFIL"))
        val prof = card(); col.addView(prof)
        prof.addView(small("Sizning ismingiz"))
        etUser = input("Masalan: Alisher", prefs.getString("user", "") ?: ""); prof.addView(etUser)
        prof.addView(small("Yordamchi ismi"))
        etBot = input("Beta", prefs.getString("bot", "Beta") ?: "Beta"); prof.addView(etBot)
        prof.addView(small("Shahringiz (joylashuv topilmasa)"))
        etCity = input("Masalan: Samarqand", prefs.getString("city", "") ?: ""); prof.addView(etCity)

        val adv = card(); adv.visibility = View.VISIBLE
        col.addView(TextView(this).apply {
            text = "QO'SHIMCHA: ovoz va AI kalitlari  ▾"; setTextColor(0xFF8F9ABF.toInt()); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(24), 0, dp(8))
            setOnClickListener { adv.visibility = if (adv.visibility == View.GONE) View.VISIBLE else View.GONE }
        })
        col.addView(adv)
        elInfo = TextView(this).apply { textSize = 13f; setTextColor(0xFFB8C0E0.toInt()); setPadding(0, dp(4), 0, dp(4)) }
        adv.addView(elInfo)
        adv.addView(small("ElevenLabs kaliti (chiroyli ovoz)"))
        etEl = input("sk_...", prefs.getString("el", "") ?: "", true); adv.addView(keyRow(etEl))
        adv.addView(small("ElevenLabs Voice ID (ixtiyoriy)"))
        etVoice = input("JBFqnCBsd6RMkjVDRZzb", prefs.getString("voice", "") ?: ""); adv.addView(etVoice)
        adv.addView(small("Gemini AI kaliti (savollarga javob)"))
        etAi = input("AIza...", prefs.getString("ai", "") ?: "", true); adv.addView(keyRow(etAi))

        col.addView(title("BUYRUQ NAMUNALARI"))
        col.addView(card().apply {
            addView(TextView(context).apply {
                text = "«Salom Beta»\n«chiroqni yoq» / «o'chir»\n«akamga qo'ng'iroq qil»\n«telegramga kir»\n«ob-havo»  ·  «soat nechi»\n«5 daqiqaga taymer qo'y»\n«budilnik 7 30 ga qo'y»\n«orqaga qayt» · «ekranni qulfla»\n«namoz vaqti» · «dollar kursi»\n«Toshkent qaysi davlat poytaxti?»"
                setTextColor(0xFFB8C0E0.toInt()); textSize = 14f; setLineSpacing(0f, 1.25f); setPadding(0, dp(6), 0, 0)
            })
        })
    }

    private fun save() {
        prefs.edit().putString("user", etUser.text.toString().trim())
            .putString("bot", etBot.text.toString().trim().ifEmpty { "Beta" })
            .putString("city", etCity.text.toString().trim().lowercase())
            .putString("el", etEl.text.toString().trim())
            .putString("voice", etVoice.text.toString().trim())
            .putString("ai", etAi.text.toString().trim()).apply()
    }

    private fun askPerms() {
        val l = arrayListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE,
            Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) l.add("android.permission.POST_NOTIFICATIONS")
        requestPermissions(l.toTypedArray(), 1)
    }

    private fun toggle() {
        save()
        if (ListenService.running) {
            stopService(Intent(this, ListenService::class.java))
        } else {
            if (!has(Manifest.permission.RECORD_AUDIO)) { askPerms(); return }
            startForegroundService(Intent(this, ListenService::class.java))
        }
        bigBtn.postDelayed({ refresh() }, 800)
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onPause() { save(); super.onPause() }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { refresh() }

    private fun refresh() {
        val on = ListenService.running
        bigBtn.text = if (on) "●  Beta tinglayapti\n(to'xtatish uchun bosing)" else "▶  Beta'ni yoqish"
        bigBtn.background = bg(if (on) 0xFF1FA463.toInt() else 0xFF3D5AFE.toInt(), 22)
        hint.text = if (on) "«Salom, ${prefs.getString("bot", "Beta")}» deb gapiring" else "Avval ruxsatlarni bering, keyin yoqing"
        for (r in rows) r.tv.text = (if (r.ok()) "✅  " else "⚠️  ") + r.title
        val el = Keys.el(prefs); val ai = Keys.ai(prefs)
        elInfo.text = "ElevenLabs kaliti: " + (if (el.isEmpty()) "❌ yo'q" else if (prefs.getString("el", "").isNullOrEmpty()) "✅ ilova ichida" else "✅ kiritilgan") + "\n" +
            "Gemini kaliti: " + (if (ai.isEmpty()) "❌ yo'q" else if (prefs.getString("ai", "").isNullOrEmpty()) "✅ ilova ichida" else "✅ kiritilgan") +
            (prefs.getString("err_el", "").orEmpty().let { if (it.isEmpty()) "" else "\n⚠️ Oxirgi ElevenLabs xatosi: $it" }) +
            (prefs.getString("err_ai", "").orEmpty().let { if (it.isEmpty()) "" else "\n⚠️ Oxirgi AI xatosi: $it" })
        elInfo.visibility = if (elInfo.text.isEmpty()) View.GONE else View.VISIBLE
    }
}
