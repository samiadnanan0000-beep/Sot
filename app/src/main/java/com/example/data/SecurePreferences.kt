package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.BuildConfig
import com.example.model.SpeechLocaleOption
import com.example.model.ThemeMode

/**
 * تخزين آمن محلي لإعدادات المستخدم ومفتاح Gemini API باستخدام EncryptedSharedPreferences.
 * عند عدم إدخال مفتاح يدوياً داخل التطبيق، يتم الرجوع بأمان إلى BuildConfig.GEMINI_API_KEY
 * المحقون وقت البناء من متغيرات البيئة الآمنة (.env / Secrets).
 */
class SecurePreferences(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    var apiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "").orEmpty().trim()
        set(value) {
            prefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()
        }

    fun getBuildConfigApiKey(): String {
        val raw = BuildConfig.GEMINI_API_KEY.trim()
        return if (raw.isEmpty() || raw == PLACEHOLDER_API_KEY) "" else raw
    }

    fun getEffectiveApiKey(): String {
        return apiKey.ifBlank { getBuildConfigApiKey() }
    }

    fun isUsingBuildConfigKey(): Boolean {
        return apiKey.isBlank() && getBuildConfigApiKey().isNotBlank()
    }

    var modelName: String
        get() = prefs.getString(KEY_GEMINI_MODEL, DEFAULT_MODEL).orEmpty()
            .ifBlank { DEFAULT_MODEL }
        set(value) {
            prefs.edit().putString(KEY_GEMINI_MODEL, value.trim().ifBlank { DEFAULT_MODEL }).apply()
        }

    var confirmBeforeSending: Boolean
        get() = prefs.getBoolean(KEY_CONFIRM_BEFORE_SEND, true)
        set(value) {
            prefs.edit().putBoolean(KEY_CONFIRM_BEFORE_SEND, value).apply()
        }

    var speakReplies: Boolean
        get() = prefs.getBoolean(KEY_SPEAK_REPLIES, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SPEAK_REPLIES, value).apply()
        }

    var speechLocale: SpeechLocaleOption
        get() = SpeechLocaleOption.fromTag(prefs.getString(KEY_SPEECH_LOCALE, SpeechLocaleOption.SA.tag))
        set(value) {
            prefs.edit().putString(KEY_SPEECH_LOCALE, value.tag).apply()
        }

    var themeMode: ThemeMode
        get() = ThemeMode.fromStorage(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue))
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value.storageValue).apply()
        }

    fun clearApiKey() {
        prefs.edit().remove(KEY_GEMINI_API_KEY).apply()
    }

    private fun createEncryptedPrefs(appContext: Context): SharedPreferences {
        return try {
            buildEncrypted(appContext)
        } catch (e: Exception) {
            // معالجة آمنة في حال تلف مفاتيح Android Keystore بعد استعادة النظام أو تحديثه
            Log.w(TAG, "EncryptedSharedPreferences init failed; resetting encrypted file", e)
            try {
                appContext.deleteSharedPreferences(PREFS_FILE_NAME)
                buildEncrypted(appContext)
            } catch (retryError: Exception) {
                Log.e(TAG, "Keystore unavailable; falling back to private prefs", retryError)
                appContext.getSharedPreferences(FALLBACK_PREFS_FILE_NAME, Context.MODE_PRIVATE)
            }
        }
    }

    private fun buildEncrypted(appContext: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    companion object {
        private const val TAG = "SecurePreferences"
        private const val PREFS_FILE_NAME = "secure_assistant_prefs"
        private const val FALLBACK_PREFS_FILE_NAME = "assistant_prefs_fallback"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model_name"
        private const val KEY_CONFIRM_BEFORE_SEND = "confirm_before_send"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_SPEECH_LOCALE = "speech_locale"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val PLACEHOLDER_API_KEY = "MY_GEMINI_API_KEY"
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}
