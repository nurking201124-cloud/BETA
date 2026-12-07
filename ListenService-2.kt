package uz.beta.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class ListenService : Service(), RecognitionListener, TextToSpeech.OnInitListener {
    companion object { @Volatile var running = false }

    private val h = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var useCyr = false
    private var queued: String? = null
    private var speaking = false
    private var recognizing = false
    private var awakeUntil = 0L
    private var player: MediaPlayer? = null
    private var lastTxt = ""
    private var lastAt = 0L
    private lateinit var overlay: Overlay
    private lateinit var cmd: Commands
    private val prefs by lazy { getSharedPreferences("beta", 0) }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        overlay = Overlay(applicationContext)
        cmd = Commands(applicationContext) { msg -> h.post { speak(msg) } }
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("beta", "BETA", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "beta")
            .setContentTitle("BETA tinglayapti")
            .setContentText("«Salom, ${bot()}» deng")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n)
        running = true
        muteBeeps(true)
        h.removeCallbacks(watchdog); h.postDelayed(watchdog, 5000)
        listen()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        h.removeCallbacksAndMessages(null)
        try { sr?.destroy() } catch (e: Exception) {}
        stopPlayer()
        tts?.shutdown()
        overlay.remove()
        muteBeeps(false)
        super.onDestroy()
    }

    private fun bot() = prefs.getString("bot", "Beta") ?: "Beta"
    private fun user() = prefs.getString("user", "") ?: ""

    private fun muteBeeps(m: Boolean) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val d = if (m) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, d, 0)
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, d, 0)
        } catch (e: Exception) {}
    }

    /* ---------- Ovoz chiqarish ---------- */
    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val r = tts?.setLanguage(Locale("uz", "UZ"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            useCyr = true; tts?.setLanguage(Locale("ru", "RU"))
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { afterSpeak() }
            @Deprecated("deprecated") override fun onError(id: String?) { afterSpeak() }
        })
        ttsReady = true
        queued?.let { queued = null; speak(it) }
    }

    private fun speak(text: String) {
        overlay.show(text)
        speaking = true
        try { sr?.cancel() } catch (e: Exception) {}
        recognizing = false
        val key = Keys.el(prefs)
        if (key.isNotEmpty()) {
            stopPlayer(); tts?.stop()
            Thread {
                var err = ""
                val f = elevenFetch(text.take(600), key) { err = it }
                h.post {
                    if (!running) return@post
                    if (f != null) play(f)
                    else { Toast.makeText(applicationContext, "ElevenLabs ishlamadi: $err", Toast.LENGTH_LONG).show(); systemSpeak(text) }
                }
            }.start()
            return
        }
        systemSpeak(text)
    }

    private fun systemSpeak(text: String) {
        if (!ttsReady) { queued = text; return }
        val t = if (useCyr) toCyr(text) else text
        tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime())
    }

    private fun elevenFetch(text: String, key: String, onErr: (String) -> Unit): File? {
        val voice = Keys.voice(prefs)
        var errs = ""
        for (model in listOf("eleven_v3", "eleven_multilingual_v2")) {
            try {
                val c = URL("https://api.elevenlabs.io/v1/text-to-speech/$voice?output_format=mp3_44100_64").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10000; c.readTimeout = 30000
                c.setRequestProperty("xi-api-key", key); c.setRequestProperty("Content-Type", "application/json")
                val body = JSONObject().put("text", text).put("model_id", model)
                if (model == "eleven_v3" && !Regex("[а-яА-ЯёЁ]").containsMatchIn(text)) body.put("language_code", "uz")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                if (c.responseCode != 200) {
                    val e = (c.errorStream?.bufferedReader()?.readText() ?: "").replace(Regex("\\s+"), " ").take(150)
                    errs += "$model ${c.responseCode}: $e; "
                    if (c.responseCode == 401) break
                    continue
                }
                val f = File(cacheDir, "s" + System.nanoTime() + ".mp3")
                c.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                prefs.edit().remove("err_el").apply()
                return f
            } catch (e: Exception) { errs += "$model ${e.javaClass.simpleName}; " }
        }
        prefs.edit().putString("err_el", errs).apply()
        onErr(errs.take(120))
        return null
    }

    private fun play(f: File) {
        try {
            stopPlayer()
            val mp = MediaPlayer(); player = mp
            mp.setDataSource(f.absolutePath)
            mp.setOnCompletionListener { m -> try { m.release() } catch (e: Exception) {}; player = null; f.delete(); afterSpeak() }
            mp.setOnErrorListener { m, _, _ -> try { m.release() } catch (e: Exception) {}; player = null; f.delete(); afterSpeak(); true }
            mp.prepare(); mp.start()
        } catch (e: Exception) { afterSpeak() }
    }

    private fun stopPlayer() {
        player?.let { try { it.stop(); it.release() } catch (e: Exception) {} }
        player = null
    }

    private fun afterSpeak() = h.post {
        speaking = false
        awakeUntil = System.currentTimeMillis() + (if (cmd.convo) 30000 else 10000)
        listen()
    }

    /* ---------- Tinglash ---------- */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!running) return
            if (!speaking && !recognizing) listen()
            h.postDelayed(this, 5000)
        }
    }

    private fun listen() {
        if (!running || speaking) return
        h.post {
            try {
                sr?.destroy()
                sr = SpeechRecognizer.createSpeechRecognizer(this)
                sr?.setRecognitionListener(this)
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
                i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                recognizing = true
                sr?.startListening(i)
            } catch (e: Exception) {
                recognizing = false
                h.postDelayed({ listen() }, 2000)
            }
        }
    }

    override fun onResults(results: Bundle?) {
        recognizing = false
        val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.filter { it.isNotBlank() } ?: emptyList()
        if (alts.isEmpty()) { h.postDelayed({ listen() }, 150); return }
        val now = System.currentTimeMillis()
        if (alts[0] == lastTxt && now - lastAt < 2500) { listen(); return }
        lastTxt = alts[0]; lastAt = now
        process(alts)
    }

    override fun onError(error: Int) {
        recognizing = false
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { stopSelf(); return }
        val d = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 200L
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1200L
            else -> 800L
        }
        h.postDelayed({ listen() }, d)
    }

    override fun onReadyForSpeech(p: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(v: Float) {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(b: Bundle?) {}
    override fun onEvent(t: Int, b: Bundle?) {}

    /* ---------- "Salom, Beta" ni tanish ---------- */
    private val greetW = setOf("salom", "assalomu", "alaykum", "hey", "hello", "ey", "hoy", "привет", "здравствуй")

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val t = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = t
            }
        }
        return d[b.length]
    }

    private fun isWake(tok: String): Boolean {
        val names = HashSet<String>()
        names.add(bot().lowercase())
        names.addAll(listOf("beta", "bita", "veta", "peta", "beda", "бета", "бэта"))
        return names.any { tok == it || (it.length >= 4 && tok.length >= 3 && lev(tok, it) <= 1) }
    }

    private fun process(alts: List<String>) {
        val now = System.currentTimeMillis()
        var rest: String? = null; var hit = false
        for (a in alts) {
            val tk = a.lowercase().replace(Regex("[?!.,;]"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
            val idx = tk.indexOfFirst { isWake(it) }
            if (idx >= 0) {
                hit = true
                val r = tk.filterIndexed { i, t -> i != idx && t !in greetW }.joinToString(" ")
                if (r.isNotEmpty() && rest == null) rest = r
            }
        }
        when {
            hit && rest == null -> {
                awakeUntil = now + 10000
                val u = user()
                speak(if (u.isNotEmpty()) "Salom, $u!" else "Salom! Eshitaman.")
            }
            hit -> { awakeUntil = now + 10000; cmd.handle(rest!!) }
            now < awakeUntil -> cmd.handle(alts[0])
            else -> listen()          // menga aytilmagan gap
        }
        // buyruq jim bajarilsa (masalan chiroq) ham tinglashni davom ettirish
        h.postDelayed({ if (!speaking && !recognizing) listen() }, 1500)
    }

    /* ---------- Lotin → kirill (ru ovoz uchun zaxira) ---------- */
    private fun toCyr(s: String): String {
        var t = s.lowercase().replace(Regex("[ʻʼ’‘`´]"), "'")
        val pairs = listOf("o'" to "ў", "g'" to "ғ", "sh" to "ш", "ch" to "ч", "yo" to "ё", "yu" to "ю", "ya" to "я", "ng" to "нг", "ts" to "ц",
            "a" to "а", "b" to "б", "d" to "д", "e" to "е", "f" to "ф", "g" to "г", "h" to "ҳ", "i" to "и", "j" to "ж", "k" to "к", "l" to "л",
            "m" to "м", "n" to "н", "o" to "о", "p" to "п", "q" to "қ", "r" to "р", "s" to "с", "t" to "т", "u" to "у", "v" to "в", "x" to "х",
            "y" to "й", "z" to "з", "'" to "ъ")
        val sb = StringBuilder(); var i = 0
        while (i < t.length) {
            var done = false
            for ((l, c) in pairs) if (t.startsWith(l, i)) { sb.append(c); i += l.length; done = true; break }
            if (!done) { sb.append(t[i]); i++ }
        }
        return sb.toString()
    }
}
