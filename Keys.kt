package uz.beta.app

import android.content.SharedPreferences

/** Kalit: avval ilova sozlamasidagisi, bo'lmasa GitHub Secrets orqali qurilishga solingani */
object Keys {
    fun el(p: SharedPreferences): String = (p.getString("el", "") ?: "").ifEmpty { BuildConfig.ELEVEN_KEY }
    fun voice(p: SharedPreferences): String = (p.getString("voice", "") ?: "").ifEmpty { BuildConfig.ELEVEN_VOICE }.ifEmpty { "JBFqnCBsd6RMkjVDRZzb" }
    fun ai(p: SharedPreferences): String = (p.getString("ai", "") ?: "").ifEmpty { BuildConfig.GEMINI_KEY }
}
