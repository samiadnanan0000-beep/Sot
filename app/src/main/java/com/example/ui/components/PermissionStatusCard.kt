package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.PermissionSnapshot

/**
 * بطاقة حالة الصلاحيات في أعلى الشاشة الرئيسية.
 * تنبه المستخدم لأي صلاحية ناقصة (إمكانية الوصول، الميكروفون، جهات الاتصال، الاتصال)
 * مع زر مباشر لفتح صفحة التفعيل في النظام أو طلب الإذن فوراً.
 */
@Composable
fun PermissionStatusCard(
    permissions: PermissionSnapshot,
    onRequestMic: () -> Unit,
    onRequestContacts: () -> Unit,
    onRequestCall: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (permissions.allEssentialReady) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag("permissions_ready_banner"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "الصلاحيات مفعلة",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "جميع الصلاحيات الأساسية وخدمة إمكانية الوصول جاهزة",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                if (!permissions.callGranted) {
                    FilledTonalButton(
                        onClick = onRequestCall,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("grant_call_button"),
                        contentPadding = ButtonDefaults.TextButtonContentPadding
                    ) {
                        Text(
                            text = "إذن الاتصال",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
        return
    }

    AnimatedVisibility(visible = true, modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("permissions_alert_card"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = "تنبيه صلاحيات",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "صلاحيات مطلوبة لتنفيذ الأوامر بالكامل",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                if (!permissions.accessibilityEnabled) {
                    PermissionRowItem(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "خدمة إمكانية الوصول",
                        subtitle = "للنقر والكتابة وإرسال الرسائل داخل التطبيقات",
                        buttonText = "تفعيل",
                        testTag = "enable_accessibility_button",
                        onClick = onOpenAccessibilitySettings
                    )
                }
                if (!permissions.micGranted) {
                    PermissionRowItem(
                        icon = Icons.Rounded.Mic,
                        title = "الميكروفون",
                        subtitle = "للاستماع إلى أوامرك الصوتية مباشرةً",
                        buttonText = "سماح",
                        testTag = "grant_mic_button",
                        onClick = onRequestMic
                    )
                }
                if (!permissions.contactsGranted) {
                    PermissionRowItem(
                        icon = Icons.Rounded.Contacts,
                        title = "جهات الاتصال",
                        subtitle = "للبحث عن الأرقام عند الاتصال أو المراسلة",
                        buttonText = "سماح",
                        testTag = "grant_contacts_button",
                        onClick = onRequestContacts
                    )
                }
                if (!permissions.callGranted) {
                    PermissionRowItem(
                        icon = Icons.Rounded.Phone,
                        title = "إجراء المكالمات (اختياري)",
                        subtitle = "للاتصال المباشر بدلاً من فتح لوحة الأرقام فقط",
                        buttonText = "سماح",
                        testTag = "grant_call_button",
                        onClick = onRequestCall
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    buttonText: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        FilledTonalButton(
            onClick = onClick,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag(testTag),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary
            )
        ) {
            Text(text = buttonText, style = MaterialTheme.typography.labelLarge)
        }
    }
}
