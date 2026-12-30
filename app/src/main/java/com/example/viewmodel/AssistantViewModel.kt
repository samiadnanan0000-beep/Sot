package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.TextUtils
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiAgentClient
import com.example.data.SecurePreferences
import com.example.executor.ActionExecutor
import com.example.model.AgentResponse
import com.example.model.AssistantUiState
import com.example.model.ExecutionStatus
import com.example.model.LogEntry
import com.example.model.PendingConfirmation
import com.example.model.PermissionSnapshot
import com.example.model.SpeechLocaleOption
import com.example.model.ThemeMode
import com.example.model.ToolCallCommand
import com.example.service.AssistantAccessibilityService
import com.example.speech.SpeechManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * الـ ViewModel الرئيسي لتطبيق "مساعدي الذكي".
 * يدير حالة الاستماع الصوتي، التفريغ الفوري، استدعاء Gemini Function Calling،
 * وتنفيذ الأوامر أو طلب التأكيد قبل إرسال الرسائل.
 */
class AssistantViewModel(application: Application) : AndroidViewModel(application) {

    private val securePrefs = SecurePreferences(application)
    private val geminiClient = GeminiAgentClient()
    private val actionExecutor = ActionExecutor(application)

    private val _uiState = MutableStateFlow(
        AssistantUiState(
            hasApiKey = securePrefs.getEffectiveApiKey().isNotBlank(),
            selectedModel = securePrefs.modelName,
            confirmBeforeSending = securePrefs.confirmBeforeSending,
            speakReplies = securePrefs.speakReplies,
            speechLocale = securePrefs.speechLocale,
            themeMode = securePrefs.themeMode
        )
    )
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    private val speechManager = SpeechManager(application) { finalTranscript ->
        processUserCommand(finalTranscript)
    }

    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false

    init {
        initTextToSpeech(application)
        observeSpeechState()
        observeAccessibilityState()
        refreshPermissions()
    }

    private fun initTextToSpeech(application: Application) {
        try {
            tts = TextToSpeech(application) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val result = tts?.setLanguage(Locale.forLanguageTag("ar"))
                    ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TTS initialization failed", e)
        }
    }

    private fun observeSpeechState() {
        viewModelScope.launch {
            speechManager.isListening.collect { listening ->
                _uiState.update { it.copy(isListening = listening) }
            }
        }
        viewModelScope.launch {
            speechManager.partialText.collect { text ->
                _uiState.update { it.copy(liveTranscript = text) }
            }
        }
        viewModelScope.launch {
            speechManager.rmsLevel.collect { rms ->
                _uiState.update { it.copy(rmsLevel = rms) }
            }
        }
        viewModelScope.launch {
            speechManager.errorMessage.collect { error ->
                _uiState.update { it.copy(speechError = error) }
            }
        }
    }

    private fun observeAccessibilityState() {
        viewModelScope.launch {
            AssistantAccessibilityService.isConnected.collect {
                refreshPermissions()
            }
        }
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val contacts = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        val call = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val a11y = AssistantAccessibilityService.isConnected.value || isAccessibilityEnabledInSettings()

        _uiState.update {
            it.copy(
                permissions = PermissionSnapshot(
                    micGranted = mic,
                    contactsGranted = contacts,
                    callGranted = call,
                    accessibilityEnabled = a11y
                )
            )
        }
    }

    private fun isAccessibilityEnabledInSettings(): Boolean {
        val ctx = getApplication<Application>()
        return try {
            val enabled = Settings.Secure.getInt(
                ctx.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0
            )
            if (enabled != 1) return false

            val expected = ComponentName(ctx, AssistantAccessibilityService::class.java)
            val settingValue = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(settingValue)
            while (splitter.hasNext()) {
                val componentName = ComponentName.unflattenFromString(splitter.next())
                if (componentName == expected) return true
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read accessibility settings", e)
            false
        }
    }

    fun toggleListening() {
        if (_uiState.value.isListening) {
            speechManager.stopListening()
        } else {
            tts?.stop()
            speechManager.startListening(_uiState.value.speechLocale.tag)
        }
    }

    fun submitTextCommand(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        speechManager.cancel()
        _uiState.update { it.copy(liveTranscript = trimmed, speechError = null) }
        processUserCommand(trimmed)
    }

    fun clearSpeechError() {
        speechManager.clearError()
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList(), liveTranscript = "") }
        speechManager.clearTranscript()
    }

    private fun processUserCommand(commandText: String) {
        val trimmed = commandText.trim()
        if (trimmed.isEmpty()) return

        val entry = LogEntry(
            userCommand = trimmed,
            aiUnderstanding = "جاري تحليل الأمر عبر Gemini...",
            status = ExecutionStatus.ANALYZING
        )
        _uiState.update {
            it.copy(
                isProcessing = true,
                logs = listOf(entry) + it.logs
            )
        }

        viewModelScope.launch {
            val response = geminiClient.interpretCommand(
                userText = trimmed,
                apiKey = securePrefs.getEffectiveApiKey(),
                modelName = securePrefs.modelName
            )

            when (response) {
                is AgentResponse.Error -> {
                    updateLog(entry.id) {
                        it.copy(
                            aiUnderstanding = "تعذر فهم الأمر",
                            status = ExecutionStatus.FAILED,
                            resultMessage = response.messageAr
                        )
                    }
                    speakIfEnabled(response.messageAr)
                }

                is AgentResponse.TextReply -> {
                    updateLog(entry.id) {
                        it.copy(
                            aiUnderstanding = "رد محادثة مباشر",
                            status = ExecutionStatus.SUCCESS,
                            resultMessage = response.text
                        )
                    }
                    speakIfEnabled(response.text)
                }

                is AgentResponse.ToolCalls -> {
                    val primary = response.calls.first()
                    handleToolCall(entry.id, primary)
                    // تنفيذ أي أدوات إضافية إن أرجع النموذج أكثر من أداة واحدة في نفس الطلب
                    response.calls.drop(1).forEach { extraTool ->
                        val extraEntry = LogEntry(
                            userCommand = "أمر متسلسل: ${extraTool.arabicLabel}",
                            aiUnderstanding = extraTool.summaryArabic(),
                            toolName = extraTool.toolName,
                            toolParams = extraTool.parametersJsonDisplay(),
                            status = ExecutionStatus.IN_PROGRESS
                        )
                        _uiState.update { state -> state.copy(logs = listOf(extraEntry) + state.logs) }
                        handleToolCall(extraEntry.id, extraTool)
                    }
                }
            }

            _uiState.update { it.copy(isProcessing = false) }
        }
    }

    private suspend fun handleToolCall(logId: String, command: ToolCallCommand) {
        updateLog(logId) {
            it.copy(
                aiUnderstanding = command.summaryArabic(),
                toolName = command.toolName,
                toolParams = command.parametersJsonDisplay(),
                status = ExecutionStatus.IN_PROGRESS
            )
        }

        // خيار طلب التأكيد قبل إرسال الرسائل إذا كان مفعلاً من الإعدادات
        if (command is ToolCallCommand.SendMessage && securePrefs.confirmBeforeSending) {
            updateLog(logId) {
                it.copy(
                    status = ExecutionStatus.AWAITING_CONFIRMATION,
                    resultMessage = "بانتظار تأكيدك قبل إرسال الرسالة."
                )
            }
            _uiState.update {
                it.copy(pendingConfirmation = PendingConfirmation(logId = logId, command = command))
            }
            speakIfEnabled("هل تريد تأكيد إرسال الرسالة إلى ${command.contactName}؟")
            return
        }

        executeAndRecord(logId, command)
    }

    fun confirmPendingMessage() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        viewModelScope.launch {
            updateLog(pending.logId) {
                it.copy(status = ExecutionStatus.IN_PROGRESS, resultMessage = "جاري الإرسال...")
            }
            executeAndRecord(pending.logId, pending.command)
        }
    }

    fun cancelPendingMessage() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        updateLog(pending.logId) {
            it.copy(
                status = ExecutionStatus.CANCELLED,
                resultMessage = "تم إلغاء إرسال الرسالة بناءً على طلبك."
            )
        }
    }

    private suspend fun executeAndRecord(logId: String, command: ToolCallCommand) {
        val outcome = actionExecutor.execute(command)
        updateLog(logId) {
            it.copy(
                status = if (outcome.success) ExecutionStatus.SUCCESS else ExecutionStatus.FAILED,
                resultMessage = outcome.message
            )
        }
        speakIfEnabled(outcome.message)
    }

    private fun updateLog(logId: String, transform: (LogEntry) -> LogEntry) {
        _uiState.update { state ->
            state.copy(
                logs = state.logs.map { item -> if (item.id == logId) transform(item) else item }
            )
        }
    }

    private fun speakIfEnabled(message: String) {
        if (!securePrefs.speakReplies || !ttsReady || message.isBlank()) return
        try {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply_${System.currentTimeMillis()}")
        } catch (e: Exception) {
            Log.w(TAG, "TTS speak failed", e)
        }
    }

    // --- دوال الإعدادات ---

    fun getCurrentApiKey(): String = securePrefs.apiKey

    fun saveApiKey(newKey: String) {
        securePrefs.apiKey = newKey
        _uiState.update {
            it.copy(
                hasApiKey = securePrefs.getEffectiveApiKey().isNotBlank(),
                snackbarMessage = if (newKey.isNotBlank()) {
                    "تم حفظ مفتاح Gemini API بأمان."
                } else {
                    "تم مسح المفتاح المخصص."
                }
            )
        }
    }

    fun clearApiKey() {
        securePrefs.clearApiKey()
        _uiState.update {
            it.copy(
                hasApiKey = securePrefs.getEffectiveApiKey().isNotBlank(),
                snackbarMessage = if (securePrefs.isUsingBuildConfigKey()) {
                    "تم حذف المفتاح المخصص والرجوع إلى المفتاح المدمج عبر BuildConfig."
                } else {
                    "تم حذف مفتاح Gemini API من التخزين الآمن."
                }
            )
        }
    }

    fun saveModelName(model: String) {
        securePrefs.modelName = model
        _uiState.update {
            it.copy(selectedModel = securePrefs.modelName)
        }
    }

    fun setConfirmBeforeSending(enabled: Boolean) {
        securePrefs.confirmBeforeSending = enabled
        _uiState.update { it.copy(confirmBeforeSending = enabled) }
    }

    fun setSpeakReplies(enabled: Boolean) {
        securePrefs.speakReplies = enabled
        _uiState.update { it.copy(speakReplies = enabled) }
    }

    fun setSpeechLocale(option: SpeechLocaleOption) {
        securePrefs.speechLocale = option
        _uiState.update { it.copy(speechLocale = option) }
    }

    fun setThemeMode(mode: ThemeMode) {
        securePrefs.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    override fun onCleared() {
        speechManager.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onCleared()
    }

    companion object {
        private const val TAG = "AssistantViewModel"
    }
}
