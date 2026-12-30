package com.example.ai

import android.util.Log
import com.example.model.AgentResponse
import com.example.model.ToolCallCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * عميل Gemini API المباشر مع دعم Function Calling (Tools)
 * يحوّل الأوامر الصوتية العربية (الفصحى واللهجات) إلى أوامر برمجية منظمة قابلة للتنفيذ.
 */
class GeminiAgentClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    suspend fun interpretCommand(
        userText: String,
        apiKey: String,
        modelName: String
    ): AgentResponse = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext AgentResponse.Error(
                "لم يتم إدخال مفتاح Gemini API بعد. افتح الإعدادات وأضف المفتاح لتفعيل الفهم الذكي."
            )
        }

        val cleanModel = modelName.trim().ifBlank { "gemini-2.5-flash" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"

        val payload = buildRequestPayload(userText)
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", cleanKey)
            .addHeader("Content-Type", "application/json; charset=utf-8")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Log.e(TAG, "Gemini HTTP ${response.code}: $rawBody")
                    return@withContext AgentResponse.Error(mapHttpError(response.code, rawBody))
                }
                parseGeminiResponse(rawBody)
            }
        } catch (e: IOException) {
            Log.e(TAG, "Network error calling Gemini API", e)
            AgentResponse.Error("تعذر الاتصال بخادم Gemini. تأكد من اتصال الإنترنت ثم أعد المحاولة.")
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error parsing Gemini response", e)
            AgentResponse.Error("حدث خطأ أثناء معالجة استجابة الذكاء الاصطناعي: ${e.localizedMessage ?: "خطأ غير معروف"}")
        }
    }

    private fun buildRequestPayload(userText: String): JSONObject {
        val systemInstruction = JSONObject().put(
            "parts",
            JSONArray().put(
                JSONObject().put("text", SYSTEM_PROMPT_AR)
            )
        )

        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", userText))
                )
        )

        val toolDeclarations = JSONArray().apply {
            put(
                declareFunction(
                    name = "open_app",
                    description = "فتح أي تطبيق مثبت على هاتف المستخدم مثل واتساب، تيليجرام، يوتيوب، الكاميرا، الإعدادات، الخرائط، الهاتف، الحاسبة.",
                    properties = JSONObject().put(
                        "app_name",
                        prop("STRING", "اسم التطبيق بالعربية أو الإنجليزية كما قاله المستخدم")
                    ),
                    required = listOf("app_name")
                )
            )
            put(
                declareFunction(
                    name = "send_sms_or_message",
                    description = "البحث عن جهة اتصال وتجهيز أو إرسال رسالة نصية SMS أو عبر واتساب أو تيليجرام.",
                    properties = JSONObject()
                        .put("app_name", prop("STRING", "اسم التطبيق: whatsapp أو telegram أو sms"))
                        .put("contact_name", prop("STRING", "اسم جهة الاتصال أو رقم الهاتف"))
                        .put("message_text", prop("STRING", "نص الرسالة المراد إرسالها")),
                    required = listOf("app_name", "contact_name", "message_text")
                )
            )
            put(
                declareFunction(
                    name = "make_call",
                    description = "إجراء مكالمة هاتفية بجهة اتصال أو رقم هاتف.",
                    properties = JSONObject().put(
                        "contact_name",
                        prop("STRING", "اسم جهة الاتصال أو رقم الهاتف")
                    ),
                    required = listOf("contact_name")
                )
            )
            put(
                declareFunction(
                    name = "set_alarm",
                    description = "ضبط منبه في الهاتف بنظام 24 ساعة.",
                    properties = JSONObject()
                        .put("hour", prop("INTEGER", "الساعة من 0 إلى 23"))
                        .put("minute", prop("INTEGER", "الدقيقة من 0 إلى 59"))
                        .put("label", prop("STRING", "عنوان أو وصف المنبه")),
                    required = listOf("hour", "minute", "label")
                )
            )
            put(
                declareFunction(
                    name = "search_web",
                    description = "البحث في المتصفح أو يوتيوب عن موضوع معين. إذا طلب المستخدم يوتيوب فأدرج كلمة يوتيوب في بداية الاستعلام أو نص واضح.",
                    properties = JSONObject().put(
                        "query",
                        prop("STRING", "عبارة البحث")
                    ),
                    required = listOf("query")
                )
            )
            put(
                declareFunction(
                    name = "ui_action",
                    description = "التفاعل المباشر مع عناصر الشاشة المفتوحة حالياً عبر خدمة إمكانية الوصول.",
                    properties = JSONObject()
                        .put(
                            "action_type",
                            prop("STRING", "نوع الإجراء: click أو scroll_down أو scroll_up أو input أو back أو home أو recents")
                        )
                        .put("target_text", prop("STRING", "النص الظاهر على الزر أو الحقل المستهدف"))
                        .put("input_text", prop("STRING", "النص المراد كتابته عند اختيار action_type = input", nullable = true)),
                    required = listOf("action_type", "target_text")
                )
            )
        }

        val tools = JSONArray().put(
            JSONObject().put("functionDeclarations", toolDeclarations)
        )

        val toolConfig = JSONObject().put(
            "functionCallingConfig",
            JSONObject().put("mode", "AUTO")
        )

        return JSONObject()
            .put("systemInstruction", systemInstruction)
            .put("contents", contents)
            .put("tools", tools)
            .put("toolConfig", toolConfig)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.1)
            )
    }

    private fun parseGeminiResponse(rawBody: String): AgentResponse {
        val root = JSONObject(rawBody)
        val candidates = root.optJSONArray("candidates")
            ?: return AgentResponse.Error("لم يُرجِع النموذج أي استجابة.")

        if (candidates.length() == 0) {
            return AgentResponse.Error("لم يُرجِع النموذج نتائج لهذا الأمر.")
        }

        val parts = candidates.getJSONObject(0)
            .optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return AgentResponse.Error("محتوى الاستجابة غير مكتمل.")

        val commands = mutableListOf<ToolCallCommand>()
        val textNotes = mutableListOf<String>()

        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val functionCall = part.optJSONObject("functionCall")
            if (functionCall != null) {
                parseFunctionCall(functionCall)?.let { commands.add(it) }
            }
            val text = part.optString("text", "").trim()
            if (text.isNotEmpty()) {
                textNotes.add(text)
            }
        }

        return when {
            commands.isNotEmpty() -> AgentResponse.ToolCalls(
                calls = commands,
                modelNote = textNotes.joinToString("\n").ifBlank { null }
            )
            textNotes.isNotEmpty() -> AgentResponse.TextReply(textNotes.joinToString("\n"))
            else -> AgentResponse.Error("لم أتمكن من استخراج إجراء واضح من هذا الأمر.")
        }
    }

    private fun parseFunctionCall(fc: JSONObject): ToolCallCommand? {
        val name = fc.optString("name", "")
        val args = fc.optJSONObject("args") ?: JSONObject()

        return when (name) {
            "open_app" -> ToolCallCommand.OpenApp(
                appName = args.optString("app_name", "").trim()
            )
            "send_sms_or_message" -> ToolCallCommand.SendMessage(
                appName = args.optString("app_name", "sms").trim(),
                contactName = args.optString("contact_name", "").trim(),
                messageText = args.optString("message_text", "").trim()
            )
            "make_call" -> ToolCallCommand.MakeCall(
                contactName = args.optString("contact_name", "").trim()
            )
            "set_alarm" -> ToolCallCommand.SetAlarm(
                hour = args.optInt("hour", 7).coerceIn(0, 23),
                minute = args.optInt("minute", 0).coerceIn(0, 59),
                label = args.optString("label", "منبه").trim().ifBlank { "منبه" }
            )
            "search_web" -> ToolCallCommand.SearchWeb(
                query = args.optString("query", "").trim()
            )
            "ui_action" -> {
                val inputVal = if (args.isNull("input_text")) null else args.optString("input_text", "").ifBlank { null }
                ToolCallCommand.UiAction(
                    actionType = args.optString("action_type", "click").trim(),
                    targetText = args.optString("target_text", "").trim(),
                    inputText = inputVal
                )
            }
            else -> {
                Log.w(TAG, "Unknown function call from Gemini: $name")
                null
            }
        }
    }

    private fun declareFunction(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject = JSONObject()
        .put("name", name)
        .put("description", description)
        .put(
            "parameters",
            JSONObject()
                .put("type", "OBJECT")
                .put("properties", properties)
                .put("required", JSONArray(required))
        )

    private fun prop(type: String, description: String, nullable: Boolean = false): JSONObject =
        JSONObject()
            .put("type", type)
            .put("description", description)
            .apply {
                if (nullable) put("nullable", true)
            }

    private fun mapHttpError(code: Int, rawBody: String): String {
        val apiMessage = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")

        return when (code) {
            400 -> if (apiMessage.contains("API key", ignoreCase = true)) {
                "مفتاح Gemini API غير صالح. تأكد من نسخه بشكل صحيح في الإعدادات."
            } else {
                "تعذر قبول الطلب من النموذج (400). تحقق من اسم النموذج في الإعدادات."
            }
            401, 403 -> "مفتاح Gemini API غير مصرح به أو مقيّد. تحقق من المفتاح في الإعدادات."
            404 -> "النموذج المحدد غير متاح. جرّب اختيار gemini-2.5-flash من الإعدادات."
            429 -> "تم تجاوز حد الطلبات المؤقت (429). انتظر قليلاً ثم أعد المحاولة."
            in 500..599 -> "خادم Gemini يواجه ضغطاً حالياً ($code). أعد المحاولة بعد لحظات."
            else -> "فشل الاتصال بـ Gemini (HTTP $code)."
        }
    }

    companion object {
        private const val TAG = "GeminiAgentClient"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private const val SYSTEM_PROMPT_AR = """
أنت وكيل ذكاء اصطناعي صوتي لأجهزة أندرويد باسم "مساعدي الذكي".
مهمتك فهم الأوامر العربية بالفصحى وجميع اللهجات العامية (اليمنية، الخليجية، السعودية، المصرية، الشامية، المغاربية) وتحويلها فوراً إلى استدعاء الأداة (Function Call) المناسبة.

أمثلة للتوجيه:
- "افتح لي واتساب" / "شغل يوتيوب" / "افتح الكاميرا" -> open_app
- "ارسل رسالة لأحمد في الواتس قله أنا وصلت" / "راسل محمد على تيليجرام" / "ارسل اس ام اس لأبي" -> send_sms_or_message
- "دق على سالم" / "اتصل بأمي" / "كلم خالد" -> make_call
- "ضبط لي منبه الساعة سبعة الصبح" / "صحني الساعة 6 ونص" -> set_alarm (حوّل الأوقات دائماً لنظام 24 ساعة)
- "ابحث في يوتيوب عن تلاوة" / "دور في جوجل عن الطقس" -> search_web
- "اضغط على زر إرسال" / "انزل تحت" / "اطلع فوق" / "ارجع ورا" / "اكتب مرحبا في البحث" -> ui_action

قواعد مهمة:
1. إذا كان الأمر يطلب تنفيذ مهمة على الهاتف، استدعِ الأداة المناسبة مباشرةً دون كلام زائد.
2. إذا كان الأمر مجرد سؤال عام أو تحية لا تحتاج لتنفيذ أداة على الهاتف، أجب بإيجاز ولطف باللغة العربية.
3. بالنسبة لـ ui_action استخدم action_type من القيم: click, input, scroll_down, scroll_up, back, home, recents.
"""
    }
}
