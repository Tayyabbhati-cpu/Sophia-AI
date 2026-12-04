package com.example.sophia.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.AvatarAnimationState
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.SophiaCyanGlow
import com.example.ui.theme.SophiaSkyBlue
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 3D Animated Female Virtual Character for Sophia AI supporting all 10 live expressions/animations:
 * IDLE, GREETING, LISTENING, SPEAKING (lip-sync waveform), THINKING, WORKING (laptop),
 * SEARCHING, SUCCESS, ERROR, and GOODBYE.
 */
@Composable
fun SophiaAnimatedAvatar(
    avatarState: AvatarAnimationState,
    language: AppLanguage,
    rmsLevel: Float,
    onAvatarClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 204.dp
) {
    val infinite = rememberInfiniteTransition(label = "sophia_avatar_anim")

    val breathingScale by infinite.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.025f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (avatarState) {
                    AvatarAnimationState.LISTENING -> 620
                    AvatarAnimationState.SPEAKING -> 460
                    AvatarAnimationState.WORKING, AvatarAnimationState.SEARCHING -> 900
                    else -> 2200
                }
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "avatar_breathing"
    )

    val floatOffsetDp by infinite.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "avatar_float"
    )

    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "avatar_orbit"
    )

    val lipSyncPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 560, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "avatar_lip_sync"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(120),
        label = "avatar_rms"
    )

    val portraitRes: Int = when (avatarState) {
        AvatarAnimationState.WORKING,
        AvatarAnimationState.SEARCHING -> R.drawable.img_sophia_avatar_laptop_1796300038453

        AvatarAnimationState.GREETING,
        AvatarAnimationState.GOODBYE,
        AvatarAnimationState.SUCCESS -> R.drawable.img_sophia_avatar_wave_1796300035544

        AvatarAnimationState.IDLE,
        AvatarAnimationState.LISTENING,
        AvatarAnimationState.SPEAKING,
        AvatarAnimationState.THINKING,
        AvatarAnimationState.ERROR -> R.drawable.img_sophia_avatar_idle_1796300045299
    }

    val accentColor = when (avatarState) {
        AvatarAnimationState.LISTENING -> SophiaCyanGlow
        AvatarAnimationState.SPEAKING -> SophiaViolet
        AvatarAnimationState.THINKING -> StatusWarning
        AvatarAnimationState.WORKING, AvatarAnimationState.SEARCHING -> SophiaSkyBlue
        AvatarAnimationState.SUCCESS, AvatarAnimationState.GREETING -> StatusSuccess
        AvatarAnimationState.ERROR -> StatusError
        AvatarAnimationState.GOODBYE, AvatarAnimationState.IDLE -> SophiaViolet
    }

    val stateIcon = when (avatarState) {
        AvatarAnimationState.IDLE -> Icons.Default.AutoAwesome
        AvatarAnimationState.GREETING -> Icons.Default.WavingHand
        AvatarAnimationState.LISTENING -> Icons.Default.Mic
        AvatarAnimationState.SPEAKING -> Icons.Default.GraphicEq
        AvatarAnimationState.THINKING -> Icons.Default.Psychology
        AvatarAnimationState.WORKING -> Icons.Default.LaptopMac
        AvatarAnimationState.SEARCHING -> Icons.Default.Search
        AvatarAnimationState.SUCCESS -> Icons.Default.CheckCircle
        AvatarAnimationState.ERROR -> Icons.Default.ErrorOutline
        AvatarAnimationState.GOODBYE -> Icons.Default.WavingHand
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .testTag("sophia_animated_avatar")
        ) {
            // Dynamic Aura & Orbiting Rings Canvas
            Canvas(modifier = Modifier.fillMaxSize()) {
                val minDim = this.size.minDimension
                val baseRadius = minDim * 0.39f
                val voiceBoost = when (avatarState) {
                    AvatarAnimationState.LISTENING -> smoothedRms * 22f
                    AvatarAnimationState.SPEAKING -> ((sin(lipSyncPhase) + 1f) * 0.5f) * 10f
                    else -> 0f
                }
                val outerRadius = (baseRadius * breathingScale) + voiceBoost

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.24f),
                            accentColor.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = minDim * 0.50f
                    )
                )

                drawCircle(
                    color = accentColor.copy(alpha = 0.30f),
                    radius = outerRadius + 8f,
                    style = Stroke(width = 2.dp.toPx())
                )

                if (avatarState == AvatarAnimationState.THINKING ||
                    avatarState == AvatarAnimationState.WORKING ||
                    avatarState == AvatarAnimationState.SEARCHING ||
                    avatarState == AvatarAnimationState.LISTENING
                ) {
                    val arcInset = (minDim - (outerRadius * 2f)) / 2f
                    drawArc(
                        color = accentColor,
                        startAngle = sweepAngle,
                        sweepAngle = if (avatarState == AvatarAnimationState.SEARCHING) 115f else 78f,
                        useCenter = false,
                        topLeft = Offset(arcInset, arcInset),
                        size = Size(outerRadius * 2f, outerRadius * 2f),
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // 3D Sophia Portrait with Smooth Crossfade & Subtle Living Motion
            val portraitSize = size * 0.72f
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier
                    .size(portraitSize)
                    .offset { IntOffset(0, floatOffsetDp.roundToInt()) }
                    .scale(
                        if (avatarState == AvatarAnimationState.GREETING || avatarState == AvatarAnimationState.SUCCESS) {
                            breathingScale * 1.02f
                        } else {
                            breathingScale
                        }
                    )
                    .clip(CircleShape)
                    .background(ObsidianSurfaceHigh)
                    .border(
                        width = 2.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(accentColor, SophiaSkyBlue)
                        ),
                        shape = CircleShape
                    )
                    .clickable(onClick = onAvatarClick)
            ) {
                Crossfade<Int>(
                    targetState = portraitRes,
                    animationSpec = tween(durationMillis = 420),
                    label = "sophia_portrait_crossfade"
                ) { resId ->
                    Image(
                        painter = painterResource(id = resId),
                        contentDescription = stringResource(R.string.cd_sophia_orb),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Speaking Lip-Sync Voice Bar Overlay at the bottom edge of portrait
                if (avatarState == AvatarAnimationState.SPEAKING) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ObsidianBackground.copy(alpha = 0.78f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        repeat(5) { idx ->
                            val barFactor = ((sin(lipSyncPhase + idx * 1.15f) + 1f) * 0.5f)
                            val barHeight = (4f + barFactor * 10f).dp
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(SophiaCyanGlow)
                            )
                        }
                    }
                }
            }

            // State Indicator Badge at bottom-right of avatar frame
            Surface(
                shape = CircleShape,
                color = ObsidianSurfaceHigh,
                border = BorderStroke(1.5.dp, accentColor),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 14.dp)
                    .size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = stateIcon,
                        contentDescription = avatarState.localizedLabel(language),
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Active Avatar Animation State Chip
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = ObsidianSurfaceHigh,
            border = BorderStroke(1.dp, ObsidianOutline)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = avatarState.localizedLabel(language),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
