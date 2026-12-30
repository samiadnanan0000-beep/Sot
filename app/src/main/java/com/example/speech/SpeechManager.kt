package com.example.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * محرك تحويل الصوت إلى نص باستخدام Android SpeechRecognizer
 * مع دعم البث الجزئي المباشر (Partial Results) باللغة العربية الفصحى واللهجات.
 */
class SpeechManager(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var lastBestPartial: String = ""
    private var deliveredFinal: Boolean = false

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(languageTag: String = "ar-SA") {
        mainHandler.post {
            _errorMessage.value = null
            _partialText.value = ""
            lastBestPartial = ""
            deliveredFinal = false

            if (!isAvailable()) {
                _isListening.value = false
                _errorMessage.value = "خدمة التعرف الصوتي غير متوفرة على هذا الجهاز. يمكنك كتابة الأمر في الشريط بالأسفل."
                return@post
            }

            try {
                ensureRecognizer()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                }
                _isListening.value = true
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start speech recognition", e)
                _isListening.value = false
                _rmsLevel.value = 0f
                _errorMessage.value = "تعذر تشغيل الميكروفون: ${e.localizedMessage ?: "خطأ غير معروف"}"
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping recognizer", e)
            } finally {
                _isListening.value = false
                _rmsLevel.value = 0f
            }
        }
    }

    fun cancel() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
            } catch (e: Exception) {
                Log.w(TAG, "Error cancelling recognizer", e)
            } finally {
                _isListening.value = false
                _rmsLevel.value = 0f
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun clearTranscript() {
        _partialText.value = ""
        lastBestPartial = ""
    }

    fun destroy() {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
            } catch (e: Exception) {
                Log.w(TAG, "Error destroying recognizer", e)
            } finally {
                speechRecognizer = null
                _isListening.value = false
                _rmsLevel.value = 0f
            }
        }
    }

    private fun ensureRecognizer() {
        if (speechRecognizer != null) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
            setRecognitionListener(createListener())
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
            _errorMessage.value = null
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
        }

        override fun onRmsChanged(rmsdB: Float) {
            // تحويل شدة الصوت من نطاق [-2 .. 10] تقريباً إلى قيمة طبيعية [0 .. 1] لرسم الموجة الصوتية
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _rmsLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _rmsLevel.value = 0f
            _isListening.value = false
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _rmsLevel.value = 0f

            // في حال تم التقاط نص جزئي جيد قبل خطأ الصمت، نرسله للوكيل بدلاً من ضياعه
            if (!deliveredFinal && lastBestPartial.isNotBlank() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                deliveredFinal = true
                val text = lastBestPartial
                _partialText.value = text
                onFinalTranscript(text)
                return
            }

            _errorMessage.value = mapSpeechError(error)
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _rmsLevel.value = 0f
            if (deliveredFinal) return

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val finalSentence = matches?.firstOrNull()?.trim().orEmpty()
                .ifBlank { lastBestPartial.trim() }

            if (finalSentence.isNotBlank()) {
                deliveredFinal = true
                _partialText.value = finalSentence
                onFinalTranscript(finalSentence)
            } else {
                _errorMessage.value = "لم يتم سماع أمر واضح. حاول التحدث مرة أخرى."
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotBlank()) {
                lastBestPartial = partial
                _partialText.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun mapSpeechError(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> "حدث خطأ أثناء تسجيل الصوت."
        SpeechRecognizer.ERROR_CLIENT -> "تم إيقاف جلسة التعرف الصوتي."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "يرجى منح صلاحية الميكروفون للاستماع الصوتي."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "تحقق من اتصال الإنترنت لخدمة التعرف الصوتي."
        SpeechRecognizer.ERROR_NO_MATCH -> "لم أفهم ما قيل، جرّب التحدث بوضوح أكثر."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "محرك التعرف الصوتي مشغول حالياً، انتظر لحظة."
        SpeechRecognizer.ERROR_SERVER -> "تعذر الاتصال بخادم التعرف الصوتي."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "لم ألتقط أي كلام، اضغط الميكروفون وتحدث مجدداً."
        else -> "حدث خطأ في التعرف الصوتي (رمز: $errorCode)."
    }

    companion object {
        private const val TAG = "SpeechManager"
    }
}
