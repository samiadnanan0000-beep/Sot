package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AssistantUiState
import com.example.ui.components.CommandLogCard
import com.example.ui.components.PermissionStatusCard
import com.example.ui.components.WaveformMicButton

private val QUICK_COMMAND_SUGGESTIONS = listOf(
    "افتح تطبيق واتساب",
    "ضبط منبه الساعة 7 الصبح",
    "ابحث في يوتيوب عن تلاوة",
    "افتح الكاميرا",
    "انزل للأسفل"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: AssistantUiState,
    onMicClick: () -> Unit,
    onSubmitTextCommand: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onClearLogs: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestContacts: () -> Unit,
    onRequestCall: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onConfirmMessage: () -> Unit,
    onCancelMessage: () -> Unit,
    onDismissSnackbar: () -> Unit,
    onDismissSpeechError: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var manualInput by remember { mutableStateOf("") }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onDismissSnackbar()
        }
    }

    LaunchedEffect(uiState.speechError) {
        val err = uiState.speechError
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            onDismissSpeechError()
        }
    }

    val backgroundGlow = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.surfaceContainerLow
        )
    )

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundGlow),
        containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_assistant_logo_1798630439041),
                            contentDescription = stringResource(R.string.app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (uiState.hasApiKey && uiState.permissions.accessibilityEnabled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.tertiary
                                            }
                                        )
                                )
                                Text(
                                    text = when {
                                        uiState.isListening -> "يستمع الآن..."
                                        uiState.isProcessing -> "ينفّذ الأمر..."
                                        !uiState.hasApiKey -> "أضف مفتاح API من الإعدادات"
                                        else -> "جاهز للأوامر الصوتية"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (uiState.logs.isNotEmpty()) {
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.clear_history_desc)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.settings_open_desc)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
            ) {
                // قسم المحتوى القابل للتمرير (حالة الصلاحيات + التفريغ المباشر + السجل)
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "permissions") {
                        PermissionStatusCard(
                            permissions = uiState.permissions,
                            onRequestMic = onRequestMic,
                            onRequestContacts = onRequestContacts,
                            onRequestCall = onRequestCall,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings
                        )
                    }

                    if (!uiState.hasApiKey) {
                        item(key = "missing_api_key") {
                            MissingApiKeyCard(onOpenSettings = onOpenSettings)
                        }
                    }

                    item(key = "live_transcript") {
                        LiveTranscriptBox(
                            isListening = uiState.isListening,
                            liveTranscript = uiState.liveTranscript
                        )
                    }

                    if (uiState.logs.isEmpty()) {
                        item(key = "empty_state") {
                            EmptyHistoryState(onSuggestionClick = onSubmitTextCommand)
                        }
                    } else {
                        item(key = "history_header") {
                            Text(
                                text = "سجل المحادثة والتنفيذ",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                            )
                        }
                        items(items = uiState.logs, key = { it.id }) { entry ->
                            CommandLogCard(entry = entry)
                        }
                    }
                }

                // لوحة التحكم السفلية: حقل أمر نصي سريع + زر الميكروفون المركزي بالموجات
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                    tonalElevation = 6.dp,
                    shadowElevation = 10.dp,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // شريط إدخال أمر سريع اختياري عند عدم استخدام الصوت أو للاختبار
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manualInput,
                                onValueChange = { manualInput = it },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("manual_command_input"),
                                placeholder = {
                                    Text(
                                        text = "أو اكتب أمراً عربياً هنا...",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (manualInput.isNotBlank()) {
                                            onSubmitTextCommand(manualInput)
                                            manualInput = ""
                                        }
                                    }
                                )
                            )
                            FilledIconButton(
                                onClick = {
                                    if (manualInput.isNotBlank()) {
                                        onSubmitTextCommand(manualInput)
                                        manualInput = ""
                                    }
                                },
                                enabled = manualInput.isNotBlank() && !uiState.isProcessing,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("send_manual_command_button"),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(R.string.send_command_desc),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // زر الميكروفون المركزي الكبير مع حركة Waveform حية
                        WaveformMicButton(
                            isListening = uiState.isListening,
                            isProcessing = uiState.isProcessing,
                            rmsLevel = uiState.rmsLevel,
                            onClick = onMicClick
                        )

                        Text(
                            text = if (uiState.isListening) {
                                "اضغط لإيقاف الاستماع"
                            } else {
                                "اضغط وتحدث باللغة العربية الفصحى أو بلهجتك"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    // نافذة تأكيد قبل إرسال الرسائل عند تفعيل خيار التأكيد من الإعدادات
    val pending = uiState.pendingConfirmation
    if (pending != null) {
        AlertDialog(
            onDismissRequest = onCancelMessage,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Message,
                    contentDescription = "تأكيد إرسال رسالة",
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "تأكيد إرسال الرسالة",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "التطبيق: ${pending.command.appName.ifBlank { "الرسائل القصيرة" }}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "المستلم: ${pending.command.contactName}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = pending.command.messageText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmMessage,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_send_button")
                ) {
                    Text("تأكيد الإرسال")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelMessage,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cancel_send_button")
                ) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun MissingApiKeyCard(onOpenSettings: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("missing_api_key_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Key,
                contentDescription = "مفتاح Gemini API",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "مفتاح Gemini API غير مُضاف",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "أضف مفتاحك في الإعدادات ليُحفظ مشفّراً على جهازك.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                )
            }
            FilledTonalButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("setup_api_key_button")
            ) {
                Text("إضافة")
            }
        }
    }
}

@Composable
private fun LiveTranscriptBox(
    isListening: Boolean,
    liveTranscript: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_transcript_box"),
        shape = RoundedCornerShape(22.dp),
        color = if (isListening) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = BorderStroke(
            width = if (isListening) 1.5.dp else 1.dp,
            color = if (isListening) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "التفريغ الصوتي المباشر",
                    tint = if (isListening) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isListening) "التفريغ الصوتي المباشر..." else "آخر نص مسموع",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isListening) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = liveTranscript.ifBlank {
                    if (isListening) "تحدث الآن وسيظهر كلامك هنا فوراً..."
                    else "اضغط على زر الميكروفون بالأسفل وقل مثلاً: «افتح واتساب» أو «ضبط منبه الساعة 7 الصبح»"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (liveTranscript.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun EmptyHistoryState(onSuggestionClick: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "اقتراحات الأوامر",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        }

        Text(
            text = "جرّب أحد الأوامر السريعة",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = "يفهم مساعدك الذكي العربية الفصحى واللهجات العامية وينفّذ المهام فعلياً على هاتفك.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QUICK_COMMAND_SUGGESTIONS.forEach { suggestion ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onSuggestionClick(suggestion) }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = false) { Spacer(Modifier.height(0.dp)) }
    }
}
