package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.abs
import kotlin.math.sin

/**
 * زر الميكروفون المركزي الكبير مع موجات نبضية وأعمدة موجة صوتية حية (Waveform Animation)
 * تتفاعل مباشرة مع شدة صوت المستخدم أثناء الاستماع.
 */
@Composable
fun WaveformMicButton(
    isListening: Boolean,
    isProcessing: Boolean,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    val smoothRms by animateFloatAsState(
        targetValue = if (isListening) rmsLevel.coerceIn(0.08f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 280f),
        label = "rms_level"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "mic_pulse")
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_phase"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val micScale by animateFloatAsState(
        targetValue = if (isListening) 1.06f + smoothRms * 0.08f else 1f,
        animationSpec = spring(stiffness = 320f),
        label = "mic_scale"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        // أعمدة موجة صوتية على الجانب الأيمن (في RTL تظهر في البداية)
        WaveformBarsCluster(
            active = isListening,
            rms = smoothRms,
            phase = wavePhase,
            barColor = primary,
            reversed = false
        )

        Box(
            modifier = Modifier.size(112.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isListening) {
                // حلقات نبضية متوسعة أثناء الاستماع
                Canvas(modifier = Modifier.size(112.dp)) {
                    val baseRadius = size.minDimension * 0.31f
                    val ring1Progress = pulsePhase
                    val ring2Progress = (pulsePhase + 0.5f) % 1f

                    drawCircle(
                        color = primary.copy(alpha = (1f - ring1Progress) * 0.38f),
                        radius = baseRadius + ring1Progress * (size.minDimension * 0.19f + smoothRms * 12f)
                    )
                    drawCircle(
                        color = secondary.copy(alpha = (1f - ring2Progress) * 0.25f),
                        radius = baseRadius + ring2Progress * (size.minDimension * 0.18f + smoothRms * 8f)
                    )
                }
            } else {
                // هالة هادئة في وضع الاستعداد
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(primary.copy(alpha = 0.10f))
                )
            }

            val buttonBrush = if (isListening) {
                Brush.linearGradient(listOf(primary, MaterialTheme.colorScheme.secondary))
            } else {
                Brush.linearGradient(listOf(primary, primary.copy(alpha = 0.85f)))
            }

            Box(
                modifier = Modifier
                    .scale(micScale)
                    .size(72.dp)
                    .shadow(
                        elevation = if (isListening) 14.dp else 8.dp,
                        shape = CircleShape,
                        ambientColor = primary.copy(alpha = 0.45f),
                        spotColor = primary.copy(alpha = 0.45f)
                    )
                    .clip(CircleShape)
                    .background(buttonBrush)
                    .testTag("mic_button")
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true, color = onPrimary),
                        onClick = onClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isProcessing && !isListening -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            color = onPrimary,
                            strokeWidth = 3.dp
                        )
                    }
                    isListening -> {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = stringResource(R.string.mic_stop_desc),
                            tint = onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.mic_listen_desc),
                            tint = onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
        }

        // أعمدة موجة صوتية على الجانب المقابل
        WaveformBarsCluster(
            active = isListening,
            rms = smoothRms,
            phase = wavePhase,
            barColor = primary,
            reversed = true
        )
    }
}

@Composable
private fun WaveformBarsCluster(
    active: Boolean,
    rms: Float,
    phase: Float,
    barColor: Color,
    reversed: Boolean
) {
    val weights = if (reversed) listOf(1.0f, 0.78f, 0.56f, 0.38f, 0.25f)
    else listOf(0.25f, 0.38f, 0.56f, 0.78f, 1.0f)

    Row(
        modifier = Modifier
            .width(68.dp)
            .height(42.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        weights.forEachIndexed { index, weight ->
            val dynamicWave = if (active) {
                val osc = abs(sin(phase + index * 0.85f))
                (6f + (30f * weight * (0.35f + 0.65f * rms) * (0.45f + 0.55f * osc))).coerceIn(6f, 38f)
            } else {
                6f + weight * 6f
            }

            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(dynamicWave.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (active) barColor.copy(alpha = 0.55f + weight * 0.45f)
                        else barColor.copy(alpha = 0.22f)
                    )
            )
        }
    }
}
