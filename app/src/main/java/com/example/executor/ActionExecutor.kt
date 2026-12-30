package com.example.executor

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.model.ActionOutcome
import com.example.model.ToolCallCommand
import com.example.model.normalizeArabic
import com.example.service.AssistantAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * منفّذ الأوامر الفعلية على الهاتف باستخدام Android Intents
 * وبالتعاون مع خدمة AssistantAccessibilityService للأوامر داخل التطبيقات الأخرى.
 */
class ActionExecutor(private val context: Context) {

    suspend fun execute(command: ToolCallCommand): ActionOutcome = withContext(Dispatchers.IO) {
        try {
            when (command) {
                is ToolCallCommand.OpenApp -> openApp(command.appName)
                is ToolCallCommand.SendMessage -> sendMessage(
                    appName = command.appName,
                    contactName = command.contactName,
                    messageText = command.messageText
                )
                is ToolCallCommand.MakeCall -> makeCall(command.contactName)
                is ToolCallCommand.SetAlarm -> setAlarm(command.hour, command.minute, command.label)
                is ToolCallCommand.SearchWeb -> searchWeb(command.query)
                is ToolCallCommand.UiAction -> executeUiAction(
                    actionType = command.actionType,
                    targetText = command.targetText,
                    inputText = command.inputText
                )
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing permission while executing ${command.toolName}", e)
            ActionOutcome(false, "الصلاحية المطلوبة غير مفعلة لهذا الإجراء.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to execute ${command.toolName}", e)
            ActionOutcome(false, "حدث خطأ أثناء تنفيذ الأمر: ${e.localizedMessage ?: "خطأ غير معروف"}")
        }
    }

    private fun openApp(rawAppName: String): ActionOutcome {
        val target = rawAppName.normalizeArabic()
        if (target.isEmpty()) {
            return ActionOutcome(false, "لم يتم تحديد اسم التطبيق المراد فتحه.")
        }

        // 1) إجراءات نظام مباشرة لبعض التطبيقات الأساسية
        when {
            target.contains("اعداد") || target.contains("settings") -> {
                return startActivitySafe(Intent(Settings.ACTION_SETTINGS)) toMsg "تم فتح الإعدادات."
            }
            target.contains("كاميرا") || target.contains("camera") || target.contains("صورني") -> {
                val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                if (startActivitySafe(camIntent)) {
                    return ActionOutcome(true, "تم فتح الكاميرا.")
                }
            }
            target.contains("منبه") || target.contains("ساعه") || target.contains("clock") || target.contains("alarm") -> {
                val clockIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
                if (startActivitySafe(clockIntent)) {
                    return ActionOutcome(true, "تم فتح تطبيق الساعة والمنبه.")
                }
            }
        }

        // 2) مطابقة سريعة عبر القاموس العربي/الإنجليزي للحزم الشهيرة
        val aliasPackages = APP_ALIASES.entries
            .firstOrNull { (key, _) -> target.contains(key) || key.contains(target) }
            ?.value
            .orEmpty()

        val pm = context.packageManager
        for (pkg in aliasPackages) {
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null && startActivitySafe(launch)) {
                return ActionOutcome(true, "تم فتح تطبيق «$rawAppName» بنجاح.")
            }
        }

        // 3) البحث الذكي في جميع التطبيقات المثبتة عبر Launcher Intent
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchables = pm.queryIntentActivities(mainIntent, 0)
        val bestMatch = launchables.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().normalizeArabic()
            label == target
        } ?: launchables.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().normalizeArabic()
            label.contains(target) || target.contains(label)
        }

        if (bestMatch != null) {
            val launchIntent = pm.getLaunchIntentForPackage(bestMatch.activityInfo.packageName)
            if (launchIntent != null && startActivitySafe(launchIntent)) {
                val appLabel = bestMatch.loadLabel(pm).toString()
                return ActionOutcome(true, "تم فتح تطبيق «$appLabel» بنجاح.")
            }
        }

        return ActionOutcome(false, "لم أجد تطبيق «$rawAppName» مثبتاً على هذا الجهاز.")
    }

    private suspend fun sendMessage(
        appName: String,
        contactName: String,
        messageText: String
    ): ActionOutcome {
        val channel = appName.normalizeArabic()
        val resolvedPhone = resolvePhoneNumber(contactName)
        val encodedText = URLEncoder.encode(messageText, "UTF-8")

        return when {
            channel.contains("واتس") || channel.contains("whatsapp") -> {
                val waPackage = listOf("com.whatsapp", "com.whatsapp.w4b")
                    .firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }
                    ?: return ActionOutcome(false, "تطبيق واتساب غير مثبت على هذا الجهاز.")

                val intent = if (!resolvedPhone.isNullOrBlank()) {
                    val digitsOnly = resolvedPhone.filter { it.isDigit() }
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://api.whatsapp.com/send?phone=$digitsOnly&text=$encodedText")
                    ).setPackage(waPackage)
                } else {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        setPackage(waPackage)
                        putExtra(Intent.EXTRA_TEXT, messageText)
                    }
                }

                if (!startActivitySafe(intent)) {
                    return ActionOutcome(false, "تعذر فتح واتساب لإرسال الرسالة.")
                }

                // إذا كانت خدمة إمكانية الوصول مفعّلة، نحاول النقر على زر الإرسال بعد فتح المحادثة
                val a11y = AssistantAccessibilityService.getInstance()
                if (a11y != null && !resolvedPhone.isNullOrBlank()) {
                    delay(1400L)
                    val autoSent = a11y.clickWhatsAppSendButton()
                    if (autoSent) {
                        return ActionOutcome(true, "تم إرسال رسالة واتساب إلى «$contactName» تلقائياً.")
                    }
                }

                val hint = if (resolvedPhone.isNullOrBlank()) {
                    "تم تجهيز الرسالة في واتساب — اختر «$contactName» واضغط إرسال."
                } else {
                    "تم فتح محادثة «$contactName» في واتساب وتجهيز الرسالة."
                }
                ActionOutcome(true, hint)
            }

            channel.contains("تيليجرام") || channel.contains("تليجرام") || channel.contains("telegram") -> {
                val tgInstalled = context.packageManager.getLaunchIntentForPackage("org.telegram.messenger") != null
                if (!tgInstalled) {
                    return ActionOutcome(false, "تطبيق تيليجرام غير مثبت على هذا الجهاز.")
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage("org.telegram.messenger")
                    putExtra(Intent.EXTRA_TEXT, messageText)
                }
                if (startActivitySafe(intent)) {
                    ActionOutcome(true, "تم فتح تيليجرام وتجهيز الرسالة — اختر «$contactName» للإرسال.")
                } else {
                    ActionOutcome(false, "تعذر فتح تيليجرام لتجهيز الرسالة.")
                }
            }

            else -> {
                // رسالة نصية SMS
                val smsUri = if (!resolvedPhone.isNullOrBlank()) {
                    Uri.parse("smsto:$resolvedPhone")
                } else {
                    Uri.parse("smsto:")
                }
                val smsIntent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
                    putExtra("sms_body", messageText)
                }
                if (startActivitySafe(smsIntent)) {
                    val info = if (!resolvedPhone.isNullOrBlank()) {
                        "تم تجهيز رسالة نصية إلى «$contactName» ($resolvedPhone)."
                    } else {
                        "تم فتح تطبيق الرسائل وتجهيز النص — اختر «$contactName» لإرسالها."
                    }
                    ActionOutcome(true, info)
                } else {
                    ActionOutcome(false, "لا يوجد تطبيق رسائل متاح على هذا الجهاز.")
                }
            }
        }
    }

    private fun makeCall(contactName: String): ActionOutcome {
        val number = resolvePhoneNumber(contactName)
            ?: return ActionOutcome(
                false,
                if (hasPermission(Manifest.permission.READ_CONTACTS)) {
                    "لم يتم العثور على رقم لـ «$contactName» في جهات الاتصال."
                } else {
                    "لم يُمنح إذن قراءة جهات الاتصال للبحث عن «$contactName»."
                }
            )

        val uri = Uri.parse("tel:$number")
        val canCallDirectly = hasPermission(Manifest.permission.CALL_PHONE)
        val intent = Intent(
            if (canCallDirectly) Intent.ACTION_CALL else Intent.ACTION_DIAL,
            uri
        )
        return if (startActivitySafe(intent)) {
            if (canCallDirectly) {
                ActionOutcome(true, "جاري الاتصال بـ «$contactName» ($number).")
            } else {
                ActionOutcome(true, "تم فتح لوحة الاتصال بالرقم $number لـ «$contactName».")
            }
        } else {
            ActionOutcome(false, "لا يوجد تطبيق اتصال متاح على هذا الجهاز.")
        }
    }

    private fun setAlarm(hour: Int, minute: Int, label: String): ActionOutcome {
        val alarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "منبه مساعدي الذكي" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        val hh = hour.coerceIn(0, 23).toString().padStart(2, '0')
        val mm = minute.coerceIn(0, 59).toString().padStart(2, '0')
        return if (startActivitySafe(alarmIntent)) {
            ActionOutcome(true, "تم ضبط المنبه الساعة $hh:$mm ($label).")
        } else {
            ActionOutcome(false, "تعذر العثور على تطبيق الساعة لضبط المنبه.")
        }
    }

    private fun searchWeb(query: String): ActionOutcome {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return ActionOutcome(false, "عبارة البحث فارغة.")
        }

        val normalized = cleanQuery.normalizeArabic()
        val isYouTube = normalized.contains("يوتيوب") || normalized.contains("youtube")
        val effectiveQuery = cleanQuery
            .replace(Regex("(في يوتيوب|على يوتيوب|باليوتيوب|يوتيوب|on youtube|youtube)", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { cleanQuery }
        val encoded = URLEncoder.encode(effectiveQuery, "UTF-8")

        val url = if (isYouTube) {
            "https://www.youtube.com/results?search_query=$encoded"
        } else {
            "https://www.google.com/search?q=$encoded"
        }

        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return if (startActivitySafe(viewIntent)) {
            val dest = if (isYouTube) "يوتيوب" else "الويب"
            ActionOutcome(true, "تم فتح البحث في $dest عن: «$effectiveQuery».")
        } else {
            ActionOutcome(false, "لا يوجد متصفح متاح لتنفيذ البحث.")
        }
    }

    private fun executeUiAction(
        actionType: String,
        targetText: String,
        inputText: String?
    ): ActionOutcome {
        val service = AssistantAccessibilityService.getInstance()
            ?: return ActionOutcome(
                false,
                "خدمة إمكانية الوصول غير مفعّلة. فعّلها من الإعدادات لتنفيذ النقر والكتابة والتمرير داخل التطبيقات."
            )

        return when (val type = actionType.normalizeArabic()) {
            "click", "tap", "press", "اضغط", "انقر", "دوس" -> service.clickByText(targetText)
            "input", "type", "write", "اكتب", "ادخل" -> {
                val text = inputText.orEmpty()
                if (text.isBlank()) {
                    ActionOutcome(false, "لم يتم تحديد النص المطلوب كتابته.")
                } else {
                    service.inputText(targetText, text)
                }
            }
            "scroll_down", "scrolldown", "down", "انزل", "اسفل", "تحت" -> service.scroll(scrollDown = true)
            "scroll_up", "scrollup", "up", "اطلع", "اعلي", "فوق" -> service.scroll(scrollDown = false)
            "back", "home", "recents", "notifications", "رجوع", "خلف", "ارجع", "الرئيسيه", "الحديثه", "الاشعارات" -> {
                service.executeGlobalNavigation(type)
            }
            else -> service.clickByText(targetText.ifBlank { actionType })
        }
    }

    private fun resolvePhoneNumber(contactNameOrNumber: String): String? {
        val trimmed = contactNameOrNumber.trim()
        if (trimmed.isEmpty()) return null

        // إذا كان المدخل رقم هاتف مباشرةً
        val digitsOnly = trimmed.filter { it.isDigit() || it == '+' }
        if (digitsOnly.count { it.isDigit() } >= 6 && trimmed.none { it.isLetter() }) {
            return digitsOnly
        }

        if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
            return null
        }

        val normalizedQuery = trimmed.normalizeArabic()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                var partialNumber: String? = null

                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIndex).orEmpty().normalizeArabic()
                    val number = cursor.getString(numberIndex).orEmpty().trim()
                    if (number.isBlank()) continue

                    if (name == normalizedQuery) {
                        return@use number
                    }
                    if (partialNumber == null &&
                        (name.contains(normalizedQuery) || normalizedQuery.contains(name))
                    ) {
                        partialNumber = number
                    }
                }
                partialNumber
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying contacts", e)
            null
        }
    }

    private fun startActivitySafe(intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No activity found for intent: ${intent.action} / ${intent.data}")
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed launching intent", e)
            false
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private infix fun Boolean.toMsg(successMsg: String): ActionOutcome =
        if (this) ActionOutcome(true, successMsg)
        else ActionOutcome(false, "تعذر فتح الشاشة المطلوبة.")

    companion object {
        private const val TAG = "ActionExecutor"

        private val APP_ALIASES = linkedMapOf(
            "واتس" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "تيليجرام" to listOf("org.telegram.messenger", "org.thunderdog.challegram"),
            "تليجرام" to listOf("org.telegram.messenger"),
            "telegram" to listOf("org.telegram.messenger"),
            "يوتيوب" to listOf("com.google.android.youtube"),
            "youtube" to listOf("com.google.android.youtube"),
            "انست" to listOf("com.instagram.android"),
            "instagram" to listOf("com.instagram.android"),
            "فيس" to listOf("com.facebook.katana"),
            "facebook" to listOf("com.facebook.katana"),
            "سناب" to listOf("com.snapchat.android"),
            "snapchat" to listOf("com.snapchat.android"),
            "تيك" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
            "tiktok" to listOf("com.zhiliaoapp.musically"),
            "تويتر" to listOf("com.twitter.android"),
            "خرايط" to listOf("com.google.android.apps.maps"),
            "maps" to listOf("com.google.android.apps.maps"),
            "كروم" to listOf("com.android.chrome"),
            "chrome" to listOf("com.android.chrome"),
            "متصفح" to listOf("com.android.chrome"),
            "جيميل" to listOf("com.google.android.gm"),
            "gmail" to listOf("com.google.android.gm")
        )
    }
}
