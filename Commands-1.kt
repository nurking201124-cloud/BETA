package uz.beta.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Handler
import android.provider.AlarmClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.os.Looper
import android.provider.ContactsContract
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar

/** Buyruqlarni tushunish va bajarish. say() — javobni aytadi/ko'rsatadi. */
class Commands(private val ctx: Context, private val sayRaw: (String) -> Unit) {
    private var lastSaid = ""
    private fun say(m: String) { lastSaid = m; sayRaw(m) }
    private val prefs = ctx.getSharedPreferences("beta", 0)
    private val h = Handler(Looper.getMainLooper())
    private var pending: String? = null
    private var aiHinted = false
    @Volatile var convo = false
    private val hist = ArrayList<Pair<String, String>>()
    private val timers = ArrayList<Runnable>()

    private fun has(q: String, vararg w: String) = w.any { q.contains(it) }
    private fun later(ms: Long, f: () -> Unit) { h.postDelayed({ f() }, ms) }
    private fun go(i: Intent): Boolean {
        return try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (e: Exception) { false }
    }
    private fun bot() = prefs.getString("bot", "Beta") ?: "Beta"
    private fun user() = prefs.getString("user", "") ?: ""

    private val STOP = setOf("qo'ng'iroq", "qongiroq", "qo'ngiroq", "qil", "qilib", "qilgin", "qiling", "ber", "telefon", "telegram", "telegramga", "telegramda",
        "telegramdan", "kir", "kirib", "kiring", "yoz", "yozib", "yozgin", "ga", "da", "ni", "orqali", "menga", "iltimos", "bilan", "hozir", "chaqir", "call",
        "позвони", "och", "ochib", "ochgin", "va", "u", "bor", "boring", "ilovasiga", "ilovasi", "akkauntiga", "hisobiga", "profiliga",
        "shu", "insonga", "odamga", "kishiga", "shunga", "unga", "bu", "ismli", "nomli", "kontaktga", "raqamga")
    private val STEMS = listOf("telegram", "telegrm", "qo'ng'ir", "qong'ir", "qongir", "qo'ngir", "qilib", "qilgin", "qiling", "qilsin", "qilaver", "chaqir",
        "yozib", "yozgin", "yozsin", "kirib", "kiring", "kirgin", "kirsin", "kiraver", "ochib", "ochgin", "ochsin", "ochaver", "iltimos")
    private fun isStop(t: String) = t in STOP || STEMS.any { t.startsWith(it) }

    private fun norm(s: String) = s.lowercase().replace(Regex("[ʻʼ’‘`´]"), "'").replace(Regex("[?!.,;:]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun toks(q: String) = q.split(" ").filter { it.isNotEmpty() }

    fun handle(raw: String) {
        val q = norm(raw)
        if (q.isEmpty()) return
        val p = pending
        if (p != null) {
            pending = null
            if (p == "call") { doCall(q); return }
            if (p == "tg") { doTelegram(q); return }
        }

        convo = false
        // Uzun, erkin gaplar — suhbat: to'g'ridan-to'g'ri AI'ga
        if (Keys.ai(prefs).isNotEmpty() && toks(q).size > 8 && !has(q, "qo'ng'iroq", "qongiroq", "telegram", "taymer", "budilnik", "chiroq", "eslatma", "uyg'ot")) { askAI(raw); return }
        if (Keys.ai(prefs).isNotEmpty() && has(q, "gaplash", "suhbatlash", "hikoya", "ertak", "tushuntir", "maslahat", "nima uchun", "nega", "qanday qilib")) { askAI(raw); return }
        // 1. Chiroq
        if (has(q, "chiroq", "fonar", "фонар", "yoritgich")) {
            val off = has(q, "o'chir", "ochir", "o'chiq", "yop", "выключ")
            torch(!off); return
        }
        // 2. Tizim amallari (Maxsus imkoniyatlar orqali)
        if (has(q, "orqaga qayt", "orqaga bos", "ortga qayt", "назад")) { sys(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK, "Orqaga qaytdim"); return }
        if (has(q, "bosh ekran", "uyga qayt", "asosiy ekran", "домой")) { sys(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME, "Bosh ekran"); return }
        if (has(q, "qulfla", "ekranni o'chir", "блокир")) { sys(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Ekran qulflandi"); return }
        if (has(q, "bildirishnoma", "xabarnoma")) { sys(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Bildirishnomalar"); return }
        if (has(q, "oxirgi ilovalar", "ochiq ilovalar", "so'nggi ilovalar")) { sys(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS, "Oxirgi ilovalar"); return }
        // 3. Ovoz balandligi
        if (has(q, "ovozni") && has(q, "ko'tar", "oshir", "baland", "kuchaytir")) { vol(true); return }
        if (has(q, "ovozni") && has(q, "pasaytir", "kamaytir", "past", "sekin")) { vol(false); return }
        // 3b. Yangi funksiyalar
        if (has(q, "qayta ayt", "yana ayt", "takrorla", "nima dedin")) { say(if (lastSaid.isEmpty()) "Hali hech narsa demadim." else lastSaid); return }
        if (has(q, "budilnik", "uyg'ot", "будильник") && !has(q, "keyin", "taymer", "bekor")) { alarm(q); return }
        if (has(q, "wifi", "wi-fi", "vayfay", "internet sozlama")) { say("Wi-Fi sozlamalari ochilmoqda."); later(800) { go(Intent(Settings.ACTION_WIFI_SETTINGS)) }; return }
        if (has(q, "bluetooth", "blyutuz", "bluetuz")) { say("Bluetooth sozlamalari ochilmoqda."); later(800) { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }; return }
        if (has(q, "samolyot rejimi", "parvoz rejimi")) { say("Samolyot rejimi sozlamalari ochilmoqda."); later(800) { go(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }; return }
        if (has(q, "skrinshot", "ekran rasmi", "ekranni suratga", "screenshot")) { sys(9, "Ekran rasmga olinmoqda."); return }
        if (has(q, "qayerdaman", "qaysi shahardaman", "joylashuvim")) { where(); return }
        if (has(q, "namoz", "bomdod", "peshin vaqti", "xufton", "намаз")) { prayer(q); return }
        if (has(q, "dollar", "yevro", "rubl", "valyuta", "kurs", "доллар")) { currency(q); return }
        // 4. Taymer
        if (has(q, "taymer", "таймер", "uyg'ot", "eslat", "budilnik") && has(q, "bekor", "o'chir")) { cancelTimers(); return }
        val unit = when { has(q, "soniya", "sekund") -> 1L; has(q, "daqiqa", "minut") -> 60L; has(q, "soat") && has(q, "taymer", "keyin", "uyg'ot", "eslat") -> 3600L; else -> 0L }
        val num = parseNum(q)
        if (unit > 0 && num != null && has(q, "taymer", "keyin", "uyg'ot", "eslat", "таймер")) { timer(num, unit, q); return }
        // 5. Qo'ng'iroq / Telegram
        val tg = has(q, "telegram", "telegrm", "телеграм")
        if (!tg && has(q, "qo'ng'iroq", "qongiroq", "qo'ngiroq", "telefon qil", "chaqir", "позвони", "call")) { doCall(q); return }
        if (tg) { doTelegram(q); return }
        // 6. Eslatma / yozuv
        Regex("^(?:eslatma|yozib qo'y|yodda saqla|yozib qo'ying|yod ol)\\s*(.{2,})$").find(q)?.let {
            val a = prefs.getString("notes", "") ?: ""
            prefs.edit().putString("notes", if (a.isEmpty()) it.groupValues[1] else a + "\n" + it.groupValues[1]).apply()
            say("Yozib qo'ydim."); return
        }
        if (has(q, "eslatmalar", "yozganlarim", "yozuvlarim")) {
            if (has(q, "o'chir")) { prefs.edit().remove("notes").apply(); say("Eslatmalar o'chirildi."); return }
            val a = prefs.getString("notes", "") ?: ""
            say(if (a.isEmpty()) "Hali eslatma yo'q." else "Eslatmalaringiz: " + a.split("\n").takeLast(5).joinToString(". ")); return
        }
        // 7. Kalkulyator
        calc(q)?.let { say(it); return }
        // 8. Ob-havo, vaqt, sana, batareya
        if (has(q, "ob-havo", "ob havo", "obhavo", "havo qanday", "harorat", "погода")) { weather(q); return }
        if ((has(q, "soat") && has(q, "nech", "ayt", "qancha", "bo'ldi", "necha")) || has(q, "vaqt qancha", "hozir vaqt", "qancha vaqt", "который час")) {
            val c = Calendar.getInstance(); val hh = c.get(Calendar.HOUR_OF_DAY); val mm = c.get(Calendar.MINUTE)
            say(if (mm == 0) "Hozir soat $hh roppa-rosa." else "Hozir soat $hh dan $mm daqiqa o'tdi."); return
        }
        if (has(q, "bugun nechanchi", "bugun qaysi", "sana", "bugun hafta", "qanaqa kun", "bugungi kun", "какое число")) {
            val c = Calendar.getInstance()
            val mo = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr")
            val wd = listOf("yakshanba", "dushanba", "seshanba", "chorshanba", "payshanba", "juma", "shanba")
            say("Bugun ${c.get(Calendar.DAY_OF_MONTH)} ${mo[c.get(Calendar.MONTH)]}, ${wd[c.get(Calendar.DAY_OF_WEEK) - 1]}, ${c.get(Calendar.YEAR)} yil."); return
        }
        if (has(q, "batareya", "zaryad", "батаре")) { battery(); return }
        // 9. Musiqa / qidiruv
        if (has(q, "qo'shiq", "musiqa", "ashula", "музык")) {
            val term = q.replace(Regex("qo'shiq\\w*|musiqa\\w*|ashula\\w*|qo'y\\w*|youtube\\w*|yutub\\w*|ber\\w*|menga|ayt\\w*|chal\\w*|eshit\\w*"), "").trim()
            if (term.isEmpty()) { say("Qaysi qo'shiqni qo'yay?"); return }
            say("$term qidirilmoqda."); later(900) { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(term)))) }; return
        }
        if (has(q, "qidir", "izla", "google", "найди")) {
            val term = q.replace(Regex("qidir\\w*|izla\\w*|google\\w*|menga|haqida|bo'yicha|ber\\w*|найди"), "").trim()
            if (term.isEmpty()) { say("Nimani qidiray?"); return }
            say("$term bo'yicha qidiryapman."); later(900) { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(term)))) }; return
        }
        if (has(q, "xarita", "yo'l ko'rsat", "navigator", "karta") ) {
            val term = q.replace(Regex("xarita\\w*|yo'l ko'rsat\\w*|navigator\\w*|karta\\w*|och\\w*|ko'rsat\\w*|menga"), "").trim()
            say("Xarita ochilmoqda."); later(900) { go(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(term.ifEmpty { "yaqin atrofda" })))) }; return
        }
        // 10. Ilova ochish
        if (has(q, "och", "kir", "ishga tushir", "open", "запусти", "открой")) {
            val app = findApp(q)
            if (app != null) { say("${app.first} ochilmoqda."); later(700) { go(app.second) }; return }
        }
        // 11. Hazil, tanga, zar, o'zi haqida
        if (has(q, "latifa", "hazil", "anekdot", "kuldir")) {
            if (Keys.ai(prefs).isNotEmpty()) { askAI("Menga bitta yangi, qisqa va kulgili hazil yoki latifa ayt."); return }
            say(listOf("Programmist do'konga boribdi. Xotini: non ol, tuxum bo'lsa o'nta ol. U o'nta non olib kelibdi. Tuxum bor ekan.",
                "O'qituvchi: besh olmadan ikkitasini yesangiz nechta qoladi? Bola: qorin og'rig'i.",
                "Telefon zaryadi bir foiz bo'lganda hamma olimpiada chempionidan tez yuguradi.").random()); return
        }
        if (has(q, "tanga tashla")) { say(if (Math.random() < 0.5) "Gerb tushdi." else "Raqam tushdi."); return }
        if (has(q, "zar tashla")) { say("Zar: ${1 + (Math.random() * 6).toInt()}."); return }
        if (has(q, "tasodifiy")) {
            val ns = Regex("\\d+").findAll(q).map { it.value.toInt() }.toList()
            val a = if (ns.size >= 2) minOf(ns[0], ns[1]) else 1; val b = if (ns.size >= 2) maxOf(ns[0], ns[1]) else if (ns.size == 1) ns[0] else 100
            say("Tasodifiy son: ${a + (Math.random() * (b - a + 1)).toInt()}."); return
        }
        if (has(q, "sen kimsan", "isming nima", "kim san")) { say("Men ${bot()}man, sizning ovozli yordamchingiz."); return }
        if (has(q, "qalaysan", "ahvol", "nima gap")) { say("Yaxshi, rahmat! Sizga qanday yordam bera olaman?"); return }
        if (has(q, "rahmat", "спасибо")) { say("Marhamat!"); return }
        if (has(q, "nima qila olasan", "nimalar qila olasan", "yordam ber")) {
            say("Chiroqni yoqaman, qo'ng'iroq qilaman, Telegram va boshqa ilovalarni ochaman, ob-havo, taymer, eslatma, kalkulyator, musiqa qidirish, orqaga qaytish, ekranni qulflash va savollaringizga javob beraman."); return
        }
        // 12. Qolgani — AI
        askAI(raw)
    }

    /* ---------- Chiroq ---------- */
    private fun torch(on: Boolean) {
        try {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            if (id == null) { say("Telefonda chiroq topilmadi."); return }
            cm.setTorchMode(id, on)
            say(if (on) "Chiroq yoqildi." else "Chiroq o'chirildi.")
        } catch (e: Exception) { say("Chiroqni boshqara olmadim.") }
    }

    private fun sys(action: Int, ok: String) {
        val s = BetaAccess.instance
        if (s == null) { say("Avval Maxsus imkoniyatlarda BETA'ni yoqing."); return }
        say(ok); later(500) { s.performGlobalAction(action) }
    }

    private fun vol(up: Boolean) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
        say(if (up) "Ovoz ko'tarildi." else "Ovoz pasaytirildi.")
    }

    private fun battery() {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val p = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val st = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val chg = st?.getIntExtra(BatteryManager.EXTRA_STATUS, -1).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL }
        say("Batareya $p foiz" + if (chg) ", zaryadlanmoqda." else ".")
    }

    /* ---------- Taymer ---------- */
    private val NW = mapOf("bir" to 1, "ikki" to 2, "uch" to 3, "to'rt" to 4, "besh" to 5, "olti" to 6, "yetti" to 7, "sakkiz" to 8, "to'qqiz" to 9,
        "o'n" to 10, "yigirma" to 20, "o'ttiz" to 30, "qirq" to 40, "ellik" to 50, "oltmish" to 60)
    private fun parseNum(q: String): Int? {
        Regex("\\d+").find(q)?.let { return it.value.toInt() }
        var sum = 0; var any = false
        for (t in toks(q)) NW[t]?.let { sum += it; any = true }
        return if (any) sum else null
    }
    private fun timer(n: Int, unit: Long, q: String) {
        val r = Runnable { say("Vaqt tugadi!") }
        timers.add(r); h.postDelayed(r, n * unit * 1000)
        val u = if (unit == 1L) "soniya" else if (unit == 60L) "daqiqa" else "soat"
        say("$n $u ga taymer qo'ydim.")
    }
    private fun cancelTimers() { timers.forEach { h.removeCallbacks(it) }; val had = timers.isNotEmpty(); timers.clear(); say(if (had) "Taymer bekor qilindi." else "Faol taymer yo'q.") }

    /* ---------- Kalkulyator ---------- */
    private fun calc(q: String): String? {
        val m = Regex("(\\d+(?:[.,]\\d+)?)\\s*(\\+|-|\\*|x|×|/|÷|qo'sh\\w*|ayir\\w*|ko'paytir\\w*|bo'l\\w*|plyus|minus)\\s*(\\d+(?:[.,]\\d+)?)").find(q) ?: return null
        val a = m.groupValues[1].replace(',', '.').toDouble(); val b = m.groupValues[3].replace(',', '.').toDouble(); val o = m.groupValues[2]
        val r = when {
            o == "+" || o.startsWith("qo'sh") || o == "plyus" -> a + b
            o == "-" || o.startsWith("ayir") || o == "minus" -> a - b
            o == "*" || o == "x" || o == "×" || o.startsWith("ko'paytir") -> a * b
            else -> if (b == 0.0) return "Nolga bo'lib bo'lmaydi." else a / b
        }
        val s = if (r == Math.floor(r) && Math.abs(r) < 1e12) r.toLong().toString() else String.format(java.util.Locale.US, "%.4f", r).trimEnd('0').trimEnd('.')
        return "Javob: $s"
    }

    /* ---------- Kontaktlar ---------- */
    private fun contacts(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return out
        try {
            ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                while (c.moveToNext()) out.add(Pair(c.getString(0) ?: "", c.getString(1) ?: ""))
            }
        } catch (e: Exception) {}
        return out
    }
    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { var prev = d[0]; d[0] = i
            for (j in 1..b.length) { val t = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1); prev = t } }
        return d[b.length]
    }
    private fun findContact(name: String): Pair<String, String>? {
        val qt = toks(name); var best: Pair<String, String>? = null; var bs = 0
        for (c in contacts()) {
            var s = 0
            for (ct in toks(norm(latin(c.first)))) for (t in qt) {
                s += when {
                    t == ct -> 3
                    ct.length >= 3 && t.startsWith(ct) -> 2
                    t.length >= 4 && ct.length >= 4 && lev(t, ct) <= 1 -> 1
                    else -> 0
                }
            }
            if (s > bs) { bs = s; best = c }
        }
        return best
    }
    private fun latin(s: String): String {
        val m = mapOf('а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo", 'ж' to "j", 'з' to "z", 'и' to "i", 'й' to "y",
            'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "x",
            'ц' to "s", 'ч' to "ch", 'ш' to "sh", 'ъ' to "'", 'ы' to "i", 'э' to "e", 'ю' to "yu", 'я' to "ya", 'қ' to "q", 'ғ' to "g'", 'ҳ' to "h", 'ў' to "o'")
        val sb = StringBuilder()
        for (ch in s) sb.append(m[ch.lowercaseChar()] ?: ch.toString())
        return sb.toString()
    }
    private fun intl(n: String): String {
        val d = n.replace(Regex("[^0-9]"), "")
        return if (n.trim().startsWith("+")) d else if (d.length == 9) "998$d" else d
    }

    private fun doCall(q: String) {
        val rest = toks(q).filter { !isStop(it) }
        if (rest.isEmpty()) { pending = "call"; say("Kimga qo'ng'iroq qilay?"); return }
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) { say("Kontaktlarga ruxsat berilmagan. Ilovada birinchi tugmani bosib ruxsat bering."); return }
        val c = findContact(rest.joinToString(" "))
        if (c == null) { say("${rest.joinToString(" ")} ismli kontaktni topa olmadim."); return }
        say("${c.first}ga qo'ng'iroq qilyapman.")
        val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val num = c.second.replace(Regex("[^0-9+*#]"), "")
        later(1300) {
            if (!granted) { go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)))) }
            else try { (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).placeCall(Uri.fromParts("tel", num, null), null) }
            catch (e: Exception) { go(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num)))) }
        }
    }

    private fun doTelegram(q: String) {
        val rest = toks(q).filter { !isStop(it) }
        if (rest.isEmpty()) {
            say("Telegram ochilmoqda.")
            later(900) { if (!go(Intent(Intent.ACTION_VIEW, Uri.parse("tg://")))) say("Telegram o'rnatilmagan ko'rinadi.") }
            return
        }
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) { say("Kontaktlarga ruxsat berilmagan. Ilovada birinchi tugmani bosib ruxsat bering."); return }
        val c = findContact(rest.joinToString(" "))
        if (c == null) {
            say("${rest.joinToString(" ")} ismli kontaktni topa olmadim, Telegramni ochaman.")
            later(1500) { go(Intent(Intent.ACTION_VIEW, Uri.parse("tg://"))) }; return
        }
        say("Telegramda ${c.first} ochilmoqda.")
        later(1000) { go(Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?phone=" + intl(c.second)))) }
    }

    /* ---------- Ilovalarni topish ---------- */
    private val ALIAS = listOf(
        listOf("whatsapp", "vatsap", "ватсап") to listOf("whatsapp"),
        listOf("instagram", "instagramga") to listOf("instagram"),
        listOf("youtube", "yutub", "ютуб") to listOf("youtube"),
        listOf("facebook", "feysbuk") to listOf("facebook"),
        listOf("tiktok", "tik tok") to listOf("tiktok"),
        listOf("chrome", "brauzer", "xrom") to listOf("chrome"),
        listOf("kamera", "camera") to listOf("camera", "kamera"),
        listOf("sozlama", "settings") to listOf("settings", "sozlama"),
        listOf("kalkulyator", "calculator") to listOf("calc", "kalkul"),
        listOf("gmail", "pochta") to listOf("gmail"),
        listOf("spotify") to listOf("spotify"),
        listOf("play market", "play store") to listOf("play"),
        listOf("galereya", "gallery", "rasmlar") to listOf("gallery", "galer", "photos"),
        listOf("xarita", "maps") to listOf("maps")
    )
    private fun findApp(q: String): Pair<String, Intent>? {
        val pm = ctx.packageManager
        val li = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
        fun intentOf(pkg: String) = pm.getLaunchIntentForPackage(pkg)
        for ((keys, hints) in ALIAS) if (keys.any { q.contains(it) }) {
            li.firstOrNull { r -> val l = r.loadLabel(pm).toString().lowercase(); hints.any { l.contains(it) } }?.let { r ->
                intentOf(r.activityInfo.packageName)?.let { return Pair(r.loadLabel(pm).toString(), it) }
            }
        }
        val qt = toks(q)
        li.firstOrNull { r -> val l = r.loadLabel(pm).toString().lowercase(); l.length >= 3 && (q.contains(l) || qt.any { t -> t.length >= 4 && l.startsWith(t.take(5)) }) }?.let { r ->
            intentOf(r.activityInfo.packageName)?.let { return Pair(r.loadLabel(pm).toString(), it) }
        }
        return null
    }

    /* ---------- Ob-havo ---------- */
    private val CITIES = listOf("toshkent" to (41.2995 to 69.2401), "samarqand" to (39.627 to 66.975), "buxoro" to (39.7747 to 64.4286),
        "namangan" to (41.0011 to 71.6726), "andijon" to (40.7821 to 72.3442), "farg'ona" to (40.3842 to 71.7843), "nukus" to (42.4531 to 59.6103),
        "qarshi" to (38.8606 to 65.7891), "termiz" to (37.2242 to 67.2783), "urganch" to (41.5506 to 60.6311), "jizzax" to (40.1158 to 67.8422),
        "guliston" to (40.4897 to 68.7842), "navoiy" to (40.0844 to 65.3792))
    private fun wdesc(c: Int) = when (c) {
        0 -> "ochiq osmon"; 1, 2 -> "biroz bulutli"; 3 -> "bulutli"; 45, 48 -> "tumanli"; in 51..57 -> "mayda yomg'ir"; in 61..67 -> "yomg'irli"
        in 71..77 -> "qor yog'yapti"; in 80..82 -> "jala"; 85, 86 -> "qor"; in 95..99 -> "momaqaldiroq"; else -> "o'zgaruvchan"
    }
    private fun hasLoc() = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun myLoc(): Pair<Double, Double>? {
        if (!hasLoc()) return null
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var best: android.location.Location? = null
            for (p in lm.getProviders(true)) { val l = lm.getLastKnownLocation(p) ?: continue; if (best == null || l.time > best.time) best = l }
            best?.let { Pair(it.latitude, it.longitude) }
        } catch (e: Exception) { null }
    }

    @Suppress("DEPRECATION")
    private fun cityName(lat: Double, lon: Double): String? = try {
        Geocoder(ctx, java.util.Locale("uz")).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
    } catch (e: Exception) { null }

    /** So'ralgan shahar → saqlangan shahar → joriy joylashuv → Toshkent (Thread ichida chaqiring) */
    private fun place(q: String): Triple<Double, Double, String> {
        CITIES.firstOrNull { q.contains(it.first) }?.let { return Triple(it.second.first, it.second.second, it.first.replaceFirstChar { c -> c.uppercase() }) }
        myLoc()?.let { return Triple(it.first, it.second, cityName(it.first, it.second) ?: "Joylashuvingiz") }
        val saved = prefs.getString("city", "") ?: ""
        CITIES.firstOrNull { saved.isNotEmpty() && saved.contains(it.first.take(5)) }?.let { return Triple(it.second.first, it.second.second, it.first.replaceFirstChar { c -> c.uppercase() }) }
        return Triple(CITIES[0].second.first, CITIES[0].second.second, "Toshkent")
    }

    private fun weather(q: String) {
        Thread {
            try {
                val pl = place(q)
                val u = "https://api.open-meteo.com/v1/forecast?latitude=${pl.first}&longitude=${pl.second}&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&timezone=auto"
                val j = JSONObject(http(u, null, null)).getJSONObject("current")
                val t = Math.round(j.getDouble("temperature_2m")).toInt(); val f = Math.round(j.getDouble("apparent_temperature")).toInt()
                val ts = if (t < 0) "minus ${-t}" else "$t"
                say("${pl.third} uchun ob-havo: hozir $ts daraja, ${wdesc(j.getInt("weather_code"))}. His qilinishi $f daraja.")
            } catch (e: Exception) { say("Ob-havoni ololmadim, internetni tekshiring.") }
        }.start()
    }

    private fun where() {
        Thread {
            val l = myLoc()
            if (l == null) say("Joylashuvni aniqlay olmadim. Joylashuv ruxsatini bering va telefonda joylashuvni yoqing.")
            else say("Siz ${cityName(l.first, l.second) ?: "noma'lum joy"} atrofidasiz.")
        }.start()
    }

    private fun prayer(q: String) {
        Thread {
            try {
                val pl = place(q)
                val j = JSONObject(http("https://api.aladhan.com/v1/timings?latitude=${pl.first}&longitude=${pl.second}&method=3&school=1", null, null)).getJSONObject("data").getJSONObject("timings")
                fun t(k: String) = j.getString(k).take(5)
                say("${pl.third} uchun namoz vaqtlari, taxminiy: bomdod ${t("Fajr")}, peshin ${t("Dhuhr")}, asr ${t("Asr")}, shom ${t("Maghrib")}, xufton ${t("Isha")}.")
            } catch (e: Exception) { say("Namoz vaqtini ololmadim, internetni tekshiring.") }
        }.start()
    }

    private fun currency(q: String) {
        val cur = if (has(q, "yevro", "euro", "евро")) "EUR" else if (has(q, "rubl", "рубл")) "RUB" else "USD"
        Thread {
            try {
                val v = JSONObject(http("https://open.er-api.com/v6/latest/$cur", null, null)).getJSONObject("rates").getDouble("UZS")
                val unit = if (cur == "RUB") 100 else 1
                say("$unit $cur taxminan ${Math.round(v * unit)} so'm. Bu bozor kursi, bank kursidan farq qilishi mumkin.")
            } catch (e: Exception) { say("Kursni ololmadim, internetni tekshiring.") }
        }.start()
    }

    private fun alarm(q: String) {
        val ns = Regex("\\d+").findAll(q).map { it.value.toInt() }.toList()
        if (ns.isEmpty()) { say("Vaqtni raqam bilan ayting, masalan: budilnik 7 30 ga qo'y."); return }
        var hh = ns[0]; val mi = if (ns.size > 1) ns[1] else 0
        if (hh < 12 && has(q, "kechqurun", "tushdan keyin", "kechasi")) hh += 12
        if (hh > 23 || mi > 59) { say("Vaqtni tushunmadim."); return }
        say("Budilnik $hh soat $mi daqiqaga qo'yildi.")
        later(1200) { go(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hh).putExtra(AlarmClock.EXTRA_MINUTES, mi).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) }
    }

    private fun http(url: String, body: String?, key: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 25000
        if (key != null) c.setRequestProperty("x-goog-api-key", key)
        if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val s = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) {
            val m = try { JSONObject(s).getJSONObject("error").getString("message") } catch (e: Exception) { s }
            throw RuntimeException("$code ${m.take(110)}")
        }
        return s
    }

    /* ---------- Savollarga javob (Gemini) ---------- */
    private val MODELS = listOf("gemini-flash-latest", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-2.5-flash")
    private fun askAI(text: String) {
        val key = Keys.ai(prefs)
        if (key.isEmpty()) {
            say(if (aiHinted) "Tushunmadim." else "Tushunmadim. Savollarga javob berishim uchun ilovada AI kalitini kiriting.")
            aiHinted = true; return
        }
        Thread {
            val sys = "Sen ${bot()} ismli, ${user()}ning telefonidagi ovozli yordamchisan va do'stona suhbatdoshisan, xuddi ChatGPT kabi har qanday mavzuda gaplashasan: savollarga javob berasan, maslahat berasan, hazil qilasan, hikoya aytasan. " +
                "Javobing og'zaki nutqqa mos, tabiiy va iliq bo'lsin, odatda 2-4 gap; foydalanuvchi uzunroq so'rasa kengroq ayt. Markdown, yulduzcha, ro'yxat va emoji ishlatma. " +
                "Foydalanuvchi o'zbekcha so'rasa, DOIM o'zbek tilida (lotin yozuvida) javob ber, hech qachon ruschaga yoki inglizchaga o'tma. Faqat foydalanuvchi boshqa tilda so'rasagina o'sha tilda javob ber. Oxirida ba'zan qisqa savol berib suhbatni davom ettir."
            val contents = JSONArray()
            hist.takeLast(12).forEach { contents.put(JSONObject().put("role", it.first).put("parts", JSONArray().put(JSONObject().put("text", it.second)))) }
            contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", text))))
            val body = JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys)))).put("contents", contents).toString()
            var lastErr = ""
            for (m in MODELS) {
                try {
                    val r = JSONObject(http("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent", body, key))
                    val a = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").replace("*", "").replace("#", "").trim()
                    hist.add(Pair("user", text)); hist.add(Pair("model", a))
                    prefs.edit().remove("err_ai").apply()
                    convo = true
                    say(a); return@Thread
                } catch (e: Exception) {
                    lastErr = "$m: ${e.message}"
                    val msg = e.message ?: ""
                    if (msg.startsWith("400") || msg.startsWith("401") || msg.startsWith("403") && msg.contains("API key", true)) break   // kalit noto'g'ri — boshqa model yordam bermaydi
                }
            }
            prefs.edit().putString("err_ai", lastErr).apply()
            val code = lastErr.substringAfter(": ").take(3)
            say(when (code) {
                "400", "401", "403" -> "AI kaliti noto'g'ri yoki ruxsat yo'q. Kalitni tekshiring."
                "429" -> "AI limiti tugadi, birozdan keyin urinib ko'ring."
                else -> "AI javob bermadi. Internetni tekshiring."
            })
        }.start()
    }
}
