package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.model.ActionOutcome
import com.example.model.normalizeArabic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * خدمة إمكانية الوصول المسؤولة عن قراءة محتوى الشاشة الحالية وتنفيذ النقرات والكتابة والتمرير.
 *
 * طريقة الربط الآمن:
 * - يحتفظ الرفيق (companion object) بمرجع ضعيف (WeakReference) للخدمة لتجنب تسرب الذاكرة.
 * - تتحدث حالة الاتصال عبر StateFlow<Boolean> لتظهر فوراً في بطاقة الصلاحيات بالواجهة الرئيسية.
 *
 * حماية ضد الأعطال (Error Handling):
 * - جميع عمليات البحث عن العقد (AccessibilityNodeInfo) محاطة بـ try/catch وnull-checks دقيقة.
 * - إذا لم يتم العثور على الزر المطلوب، تعيد الدالة ActionOutcome(false, رسالة عربية واضحة) بدلاً من انهيار التطبيق.
 */
class AssistantAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        Log.i(TAG, "AssistantAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // يمكن استخدام الأحداث مستقبلاً لتتبع تغير النوافذ عند الحاجة
    }

    override fun onInterrupt() {
        Log.w(TAG, "AssistantAccessibilityService interrupted")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        _isConnected.value = false
        instanceRef = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _isConnected.value = false
        instanceRef = null
        super.onDestroy()
    }

    /**
     * البحث عن عنصر بالنص أو الوصف (ContentDescription) ثم الضغط عليه بأمان.
     */
    fun clickByText(targetText: String): ActionOutcome {
        val cleanTarget = targetText.normalizeArabic()
        if (cleanTarget.isEmpty()) {
            return ActionOutcome(false, "لم يتم تحديد نص الزر المطلوب الضغط عليه.")
        }

        return try {
            val root = rootInActiveWindow
                ?: return ActionOutcome(false, "لا توجد نافذة نشطة حالياً لقراءة عناصرها.")

            val targetNode = findNodeMatchingText(root, cleanTarget)
                ?: return ActionOutcome(false, "لم يتم العثور على عنصر يحتوي «$targetText» على الشاشة الحالية.")

            val clicked = performClickSafely(targetNode)
            if (clicked) {
                ActionOutcome(true, "تم الضغط على «$targetText» بنجاح.")
            } else {
                ActionOutcome(false, "تم العثور على «$targetText» لكنه لا يقبل الضغط المباشر.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error clicking node for '$targetText'", e)
            ActionOutcome(false, "تعذر تنفيذ النقر على «$targetText».")
        }
    }

    /**
     * كتابة نص داخل حقل إدخال مطابق للنص المستهدف أو داخل الحقل المركّز حالياً.
     */
    fun inputText(targetText: String, textToInput: String): ActionOutcome {
        return try {
            val root = rootInActiveWindow
                ?: return ActionOutcome(false, "لا توجد نافذة نشطة حالياً لإدخال النص.")

            val normalizedTarget = targetText.normalizeArabic()
            val editableNode = if (normalizedTarget.isNotEmpty()) {
                findEditableNode(root, normalizedTarget)
                    ?: findFocusedEditableNode(root)
                    ?: findAnyEditableNode(root)
            } else {
                findFocusedEditableNode(root) ?: findAnyEditableNode(root)
            }

            if (editableNode == null) {
                return ActionOutcome(false, "لم يتم العثور على حقل إدخال نص على الشاشة الحالية.")
            }

            editableNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val arguments = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    textToInput
                )
            }
            val success = editableNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
            if (success) {
                ActionOutcome(true, "تمت كتابة «$textToInput» داخل الحقل بنجاح.")
            } else {
                ActionOutcome(false, "لم يقبل حقل الإدخال تعيين النص تلقائياً.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting text on screen", e)
            ActionOutcome(false, "حدث خطأ أثناء كتابة النص على الشاشة.")
        }
    }

    /**
     * التمرير للأعلى أو للأسفل على الشاشة باستخدام العقدة القابلة للتمرير أو إيماءة لمس آمنة.
     */
    fun scroll(scrollDown: Boolean): ActionOutcome {
        return try {
            val root = rootInActiveWindow
            if (root != null) {
                val scrollable = findScrollableNode(root)
                if (scrollable != null) {
                    val action = if (scrollDown) {
                        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    } else {
                        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    }
                    if (scrollable.performAction(action)) {
                        val dir = if (scrollDown) "للأسفل" else "للأعلى"
                        return ActionOutcome(true, "تم التمرير $dir بنجاح.")
                    }
                }
            }
            // بديل آمن عبر إيماءة سحب (Gesture) إذا لم يُعثر على حاوية قابلة للتمرير قياسياً
            performSwipeGesture(scrollDown)
        } catch (e: Exception) {
            Log.e(TAG, "Error scrolling screen", e)
            ActionOutcome(false, "تعذر تمرير الشاشة الحالية.")
        }
    }

    /**
     * تنفيذ أوامر النظام العامة مثل الرجوع أو الرئيسية أو التطبيقات الحديثة.
     */
    fun executeGlobalNavigation(actionType: String): ActionOutcome {
        val actionId = when (actionType.normalizeArabic()) {
            "back", "رجوع", "خلف", "ارجع" -> GLOBAL_ACTION_BACK
            "home", "الرئيسيه", "رئيسيه" -> GLOBAL_ACTION_HOME
            "recents", "الحديثه", "المفتوحه" -> GLOBAL_ACTION_RECENTS
            "notifications", "الاشعارات" -> GLOBAL_ACTION_NOTIFICATIONS
            else -> return ActionOutcome(false, "إجراء تنقل غير مدعوم: $actionType")
        }
        return try {
            val ok = performGlobalAction(actionId)
            if (ok) ActionOutcome(true, "تم تنفيذ أمر التنقل بنجاح.")
            else ActionOutcome(false, "لم يتمكن النظام من تنفيذ أمر التنقل.")
        } catch (e: Exception) {
            Log.e(TAG, "Error executing global action", e)
            ActionOutcome(false, "فشل تنفيذ أمر النظام.")
        }
    }

    /**
     * البحث عن زر الإرسال في واتساب والضغط عليه بأمان دون التسبب في تعطل الخدمة.
     */
    fun clickWhatsAppSendButton(): Boolean {
        return try {
            val root = rootInActiveWindow ?: return false
            val sendById = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send")
                ?.firstOrNull()
                ?: root.findAccessibilityNodeInfosByViewId("com.whatsapp.w4b:id/send")
                    ?.firstOrNull()
            if (sendById != null && performClickSafely(sendById)) {
                return true
            }
            val fallback = findNodeMatchingText(root, "ارسال")
                ?: findNodeMatchingText(root, "send")
            fallback != null && performClickSafely(fallback)
        } catch (e: Exception) {
            Log.w(TAG, "Failed clicking WhatsApp send button", e)
            false
        }
    }

    private fun performClickSafely(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun findNodeMatchingText(
        root: AccessibilityNodeInfo,
        normalizedTarget: String
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        var partialMatch: AccessibilityNodeInfo? = null

        while (queue.isNotEmpty() && visited < MAX_NODES_TO_SCAN) {
            val node = queue.removeFirst()
            visited++

            val text = node.text?.toString().orEmpty().normalizeArabic()
            val desc = node.contentDescription?.toString().orEmpty().normalizeArabic()

            if (text == normalizedTarget || desc == normalizedTarget) {
                return node
            }
            if (partialMatch == null &&
                ((text.isNotEmpty() && text.contains(normalizedTarget)) ||
                    (desc.isNotEmpty() && desc.contains(normalizedTarget)))
            ) {
                partialMatch = node
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return partialMatch
    }

    private fun findEditableNode(
        root: AccessibilityNodeInfo,
        normalizedTarget: String
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES_TO_SCAN) {
            val node = queue.removeFirst()
            visited++
            if (node.isEditable) {
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString().orEmpty().normalizeArabic()
                } else {
                    ""
                }
                val text = node.text?.toString().orEmpty().normalizeArabic()
                val desc = node.contentDescription?.toString().orEmpty().normalizeArabic()
                if (hint.contains(normalizedTarget) ||
                    text.contains(normalizedTarget) ||
                    desc.contains(normalizedTarget)
                ) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }

    private fun findFocusedEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        return root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
    }

    private fun findAnyEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES_TO_SCAN) {
            val node = queue.removeFirst()
            visited++
            if (node.isEditable) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }

    private fun findScrollableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES_TO_SCAN) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }

    private fun performSwipeGesture(scrollDown: Boolean): ActionOutcome {
        val metrics = resources.displayMetrics
        val centerX = metrics.widthPixels * 0.5f
        val startY = metrics.heightPixels * if (scrollDown) 0.72f else 0.30f
        val endY = metrics.heightPixels * if (scrollDown) 0.28f else 0.75f

        val path = Path().apply {
            moveTo(centerX, startY)
            lineTo(centerX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 320L))
            .build()

        val dispatched = dispatchGesture(gesture, null, null)
        return if (dispatched) {
            ActionOutcome(true, if (scrollDown) "تم التمرير للأسفل." else "تم التمرير للأعلى.")
        } else {
            ActionOutcome(false, "تعذر تنفيذ إيماءة التمرير.")
        }
    }

    companion object {
        private const val TAG = "AssistantA11yService"
        private const val MAX_NODES_TO_SCAN = 450

        private var instanceRef: WeakReference<AssistantAccessibilityService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun getInstance(): AssistantAccessibilityService? = instanceRef?.get()
    }
}
