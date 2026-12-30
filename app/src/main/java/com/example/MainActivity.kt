package com.example

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.AssistantViewModel

private enum class AssistantScreen {
    HOME,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private val viewModel: AssistantViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            var currentScreen by rememberSaveable { mutableStateOf(AssistantScreen.HOME) }

            // تحديث حالة الصلاحيات وخدمة إمكانية الوصول تلقائياً عند العودة من إعدادات النظام
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }

            val micLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                viewModel.refreshPermissions()
                if (granted) {
                    viewModel.toggleListening()
                }
            }

            val contactsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissions()
            }

            val callLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissions()
            }

            // فرض اتجاه العرض من اليمين إلى اليسار (RTL) لدعم العربية بالكامل
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MyApplicationTheme(themeMode = uiState.themeMode) {
                    when (currentScreen) {
                        AssistantScreen.HOME -> {
                            HomeScreen(
                                uiState = uiState,
                                onMicClick = {
                                    if (uiState.permissions.micGranted || uiState.isListening) {
                                        viewModel.toggleListening()
                                    } else {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                onSubmitTextCommand = viewModel::submitTextCommand,
                                onOpenSettings = { currentScreen = AssistantScreen.SETTINGS },
                                onClearLogs = viewModel::clearLogs,
                                onRequestMic = {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestContacts = {
                                    contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                                },
                                onRequestCall = {
                                    callLauncher.launch(Manifest.permission.CALL_PHONE)
                                },
                                onOpenAccessibilitySettings = ::openAccessibilitySettings,
                                onConfirmMessage = viewModel::confirmPendingMessage,
                                onCancelMessage = viewModel::cancelPendingMessage,
                                onDismissSnackbar = viewModel::clearSnackbar,
                                onDismissSpeechError = viewModel::clearSpeechError
                            )
                        }

                        AssistantScreen.SETTINGS -> {
                            SettingsScreen(
                                uiState = uiState,
                                initialApiKey = viewModel.getCurrentApiKey(),
                                onSaveApiKey = viewModel::saveApiKey,
                                onClearApiKey = viewModel::clearApiKey,
                                onSaveModelName = viewModel::saveModelName,
                                onToggleConfirmBeforeSend = viewModel::setConfirmBeforeSending,
                                onToggleSpeakReplies = viewModel::setSpeakReplies,
                                onSelectSpeechLocale = viewModel::setSpeechLocale,
                                onSelectThemeMode = viewModel::setThemeMode,
                                onOpenAccessibilitySettings = ::openAccessibilitySettings,
                                onDismissSnackbar = viewModel::clearSnackbar,
                                onBack = { currentScreen = AssistantScreen.HOME }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun openAccessibilitySettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }
}
