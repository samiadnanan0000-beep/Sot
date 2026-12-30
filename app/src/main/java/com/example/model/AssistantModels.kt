package com.example.model

import java.util.UUID

/**
 * خيارات المظهر في التطبيق.
 */
enum class ThemeMode(val storageValue: String, val labelAr: String) {
    SYSTEM("system", "تلقائي"),
    LIGHT("light", "نهاري"),
    DARK("dark", "داكن");

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

/**
 * خيارات اللهجة / لغة التعرف الصوتي العربية.
 */
enum class SpeechLocaleOption(val tag: String, val labelAr: String) {
    SA("ar-SA", "العربية (السعودية / الفصحى)"),
    YE("ar-YE", "العربية (اليمنية)"),
    EG("ar-EG", "العربية (المصرية)"),
    AE("ar-AE", "العربية (الخليجية)"),
    DEFAULT("ar", "العربية الافتراضية");

    companion object {
        fun fromTag(tag: String?): SpeechLocaleOption =
            entries.firstOrNull { it.tag == tag } ?: SA
    }
}

/**
 * الأوامر المنظمة (Tools) المستخرجة من Gemini Function Calling.
 */
sealed class ToolCallCommand(val toolName: String, val arabicLabel: String) {
    data class OpenApp(val appName: String) : ToolCallCommand("open_app", "فتح تطبيق")

    data class SendMessage(
        val appName: String,
        val contactName: String,
        val messageText: String
    ) : ToolCallCommand("send_sms_or_message", "إرسال رسالة")

    data class MakeCall(val contactName: String) : ToolCallCommand("make_call", "إجراء مكالمة")

    data class SetAlarm(
        val hour: Int,
        val minute: Int,
        val label: String
    ) : ToolCallCommand("set_alarm", "ضبط منبه")

    data class SearchWeb(val query: String) : ToolCallCommand("search_web", "بحث على الويب")

    data class UiAction(
        val actionType: String,
        val targetText: String,
        val inputText: String?
    ) : ToolCallCommand("ui_action", "تفاعل مع الشاشة")

    fun summaryArabic(): String = when (this) {
        is OpenApp -> "فتح تطبيق: $appName"
        is SendMessage -> {
            val channel = appName.ifBlank { "الرسائل" }
            "إرسال عبر $channel إلى «$contactName»: $messageText"
        }
        is MakeCall -> "الاتصال بـ: $contactName"
        is SetAlarm -> {
            val hh = hour.toString().padStart(2, '0')
            val mm = minute.toString().padStart(2, '0')
            val note = if (label.isNotBlank()) " ($label)" else ""
            "ضبط منبه الساعة $hh:$mm$note"
        }
        is SearchWeb -> "البحث عن: $query"
        is UiAction -> {
            val textPart = if (!inputText.isNullOrBlank()) " بالنص «$inputText»" else ""
            "إجراء [$actionType] على «$targetText»$textPart"
        }
    }

    fun parametersJsonDisplay(): String = when (this) {
        is OpenApp -> """{"app_name": "$appName"}"""
        is SendMessage -> """{"app_name": "$appName", "contact_name": "$contactName", "message_text": "$messageText"}"""
        is MakeCall -> """{"contact_name": "$contactName"}"""
        is SetAlarm -> """{"hour": $hour, "minute": $minute, "label": "$label"}"""
        is SearchWeb -> """{"query": "$query"}"""
        is UiAction -> """{"action_type": "$actionType", "target_text": "$targetText", "input_text": ${if (inputText != null) "\"$inputText\"" else "null"}}"""
    }
}

/**
 * حالة تنفيذ الأمر داخل سجل المحادثة.
 */
enum class ExecutionStatus(val labelAr: String) {
    ANALYZING("جاري الفهم..."),
    IN_PROGRESS("جاري التنفيذ"),
    AWAITING_CONFIRMATION("بانتظار التأكيد"),
    SUCCESS("تم"),
    FAILED("فشل"),
    CANCELLED("تم الإلغاء")
}

/**
 * نتيجة تنفيذ إجراء على الهاتف.
 */
data class ActionOutcome(
    val success: Boolean,
    val message: String
)

/**
 * عنصر واحد في سجل المحادثة والتنفيذ.
 */
data class LogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val userCommand: String,
    val aiUnderstanding: String = "جاري تحليل الأمر الصوتي...",
    val toolName: String? = null,
    val toolParams: String? = null,
    val status: ExecutionStatus = ExecutionStatus.ANALYZING,
    val resultMessage: String? = null
)

/**
 * حالة الصلاحيات والخدمات المطلوبة للتشغيل الكامل.
 */
data class PermissionSnapshot(
    val micGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val callGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false
) {
    val allEssentialReady: Boolean
        get() = micGranted && contactsGranted && accessibilityEnabled
}

/**
 * طلب تأكيد معلق قبل إرسال رسالة للمستخدم.
 */
data class PendingConfirmation(
    val logId: String,
    val command: ToolCallCommand.SendMessage
)

/**
 * نتيجة استدعاء Gemini Agent.
 */
sealed class AgentResponse {
    data class ToolCalls(
        val calls: List<ToolCallCommand>,
        val modelNote: String? = null
    ) : AgentResponse()

    data class TextReply(val text: String) : AgentResponse()

    data class Error(val messageAr: String) : AgentResponse()
}

/**
 * حالة الواجهة الرئيسية.
 */
data class AssistantUiState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val liveTranscript: String = "",
    val rmsLevel: Float = 0f,
    val speechError: String? = null,
    val logs: List<LogEntry> = emptyList(),
    val permissions: PermissionSnapshot = PermissionSnapshot(),
    val pendingConfirmation: PendingConfirmation? = null,
    val hasApiKey: Boolean = false,
    val selectedModel: String = "gemini-2.5-flash",
    val confirmBeforeSending: Boolean = true,
    val speakReplies: Boolean = true,
    val speechLocale: SpeechLocaleOption = SpeechLocaleOption.SA,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val snackbarMessage: String? = null
)

/**
 * تطبيع النص العربي لتحسين مطابقة أسماء التطبيقات وجهات الاتصال وعناصر الشاشة.
 */
fun String.normalizeArabic(): String {
    val withoutDiacritics = replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
    return withoutDiacritics
        .lowercase()
        .replace('أ', 'ا')
        .replace('إ', 'ا')
        .replace('آ', 'ا')
        .replace('ٱ', 'ا')
        .replace('ة', 'ه')
        .replace('ى', 'ي')
        .replace('ؤ', 'و')
        .replace('ئ', 'ي')
        .trim()
        .replace(Regex("\\s+"), " ")
}
