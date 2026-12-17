package com.example.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalHapticsEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Exact Swipe Confirmation Panel with direct-on-circle touch tracking:
 * - Above the bar: Cancel/Reject button with the EXACT same width and height as the bar.
 * - Bar below: Long horizontal pill track with a glowing circle on the RIGHT side and text next to it.
 * - Touch handling is attached directly on the parent track container with systemGestureExclusion()
 *   and a pure Box knob (no sibling Surface intercepting pointer events) so touching directly on the
 *   circle moves it instantaneously at 120Hz.
 */
@Composable
fun SwipeConfirmPanel(
    swipeLabel: String,
    cancelButtonLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    trackTestTag: String = "swipe_confirm_bar",
    cancelTestTag: String = "swipe_cancel_button",
    hapticsEnabled: Boolean = LocalHapticsEnabled.current
) {
    val barHeight = 62.dp
    val cornerRadius = 31.dp
    val knobSize = 52.dp
    val trackPadding = 5.dp

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val cancelInteraction = remember { MutableInteractionSource() }
    val isCancelPressed by cancelInteraction.collectIsPressedAsState()
    val cancelScale by animateFloatAsState(
        targetValue = if (isCancelPressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "cancel_scale"
    )
    var confirmed by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Cancel / Reject button directly above the swipe bar with the EXACT same width and height
        Button(
            onClick = {
                if (!confirmed) {
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCancel()
                }
            },
            interactionSource = cancelInteraction,
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .graphicsLayer {
                    scaleX = cancelScale
                    scaleY = cancelScale
                }
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.24f),
                    shape = RoundedCornerShape(cornerRadius)
                )
                .testTag(cancelTestTag),
            shape = RoundedCornerShape(cornerRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ),
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = cancelButtonLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Force physical LTR coordinate space inside the track so RIGHT is always maxX and LEFT is 0
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val primaryContainer = MaterialTheme.colorScheme.primaryContainer
            val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
            val confirmEmerald = Color(0xFF10B981)
            val confirmCyan = Color(0xFF38BDF8)

            // Ambient infinite animations for idle shimmer sweep and chevron wave
            val infiniteTransition = rememberInfiniteTransition(label = "swipe_ambient")
            val shimmerPhase by infiniteTransition.animateFloat(
                initialValue = 1.25f,
                targetValue = -0.35f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "shimmer_phase"
            )
            val chevronWave by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1350, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "chevron_wave"
            )
            val knobPulse by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "knob_pulse"
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .systemGestureExclusion()
                    .shadow(
                        elevation = 6.dp,
                        shape = RoundedCornerShape(cornerRadius),
                        ambientColor = primaryColor.copy(alpha = 0.25f),
                        spotColor = primaryColor.copy(alpha = 0.25f)
                    )
                    .clip(RoundedCornerShape(cornerRadius))
                    .testTag(trackTestTag)
            ) {
                val trackWidthPx = with(density) { maxWidth.toPx() }
                val trackHeightPx = with(density) { maxHeight.toPx() }
                val knobSizePx = with(density) { knobSize.toPx() }
                val paddingPx = with(density) { trackPadding.toPx() }
                val maxTravelPx = (trackWidthPx - knobSizePx - paddingPx * 2f).coerceAtLeast(1f)

                var isDragging by remember { mutableStateOf(false) }
                var rawDragProgress by remember { mutableFloatStateOf(0f) }
                val settleAnim = remember { Animatable(0f) }
                val nudgeAnim = remember { Animatable(0f) }
                val completionWave = remember { Animatable(0f) }

                LaunchedEffect(maxTravelPx) {
                    if (!confirmed && !isDragging) {
                        rawDragProgress = 0f
                        settleAnim.snapTo(0f)
                    }
                }

                val baseProgress = if (isDragging) rawDragProgress else settleAnim.value
                val effectiveProgress = (baseProgress + nudgeAnim.value).coerceIn(0f, 1f)
                val readyFactor = ((effectiveProgress - 0.72f) / 0.28f).coerceIn(0f, 1f)
                val isReadyZone = effectiveProgress >= 0.80f || confirmed

                val knobScale by animateFloatAsState(
                    targetValue = when {
                        confirmed -> 1.06f
                        isReadyZone -> 1.10f
                        isDragging -> 1.06f
                        else -> 1f
                    },
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                    label = "knob_scale"
                )

                val knobColor by animateColorAsState(
                    targetValue = when {
                        confirmed -> confirmEmerald
                        isReadyZone -> lerp(primaryColor, confirmEmerald, 0.85f)
                        else -> primaryColor
                    },
                    animationSpec = tween(durationMillis = 180),
                    label = "knob_color"
                )

                val borderColor by animateColorAsState(
                    targetValue = when {
                        confirmed || isReadyZone -> confirmEmerald.copy(alpha = 0.85f)
                        isDragging -> primaryColor.copy(alpha = 0.65f)
                        else -> primaryColor.copy(alpha = 0.32f)
                    },
                    animationSpec = tween(durationMillis = 180),
                    label = "border_color"
                )

                val knobLeftPx = paddingPx + maxTravelPx * (1f - effectiveProgress)
                val knobCenterX = knobLeftPx + knobSizePx * 0.5f

                // Outer gesture layer wraps EVERYTHING in the track so touching directly on the circle
                // OR slightly in front of it captures immediately without any sibling Surface blocking touches
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(maxTravelPx, confirmed, hapticsEnabled) {
                            if (confirmed) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val currentLeft = paddingPx + maxTravelPx * (1f - settleAnim.value)
                                val touchesKnobArea = down.position.x >= (currentLeft - knobSizePx * 0.85f)

                                val velocityTracker = VelocityTracker()
                                velocityTracker.addPosition(down.uptimeMillis, down.position)

                                var started = false
                                var thresholdTicked = settleAnim.value >= 0.80f
                                var midpointTicked = settleAnim.value >= 0.42f

                                val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                                    if (touchesKnobArea) {
                                        change.consume()
                                        started = true
                                        isDragging = true
                                        rawDragProgress = (settleAnim.value - (overSlop / maxTravelPx)).coerceIn(0f, 1f)
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        scope.launch {
                                            settleAnim.stop()
                                            nudgeAnim.snapTo(0f)
                                        }
                                        if (hapticsEnabled) triggerMicroVibration(context, 10L)
                                    }
                                }

                                if (dragStart == null && !started) {
                                    scope.launch {
                                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        nudgeAnim.animateTo(
                                            0.12f,
                                            spring(dampingRatio = 0.6f, stiffness = 600f)
                                        )
                                        nudgeAnim.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.5f, stiffness = 400f)
                                        )
                                    }
                                    return@awaitEachGesture
                                }

                                if (dragStart != null && started) {
                                    horizontalDrag(dragStart.id) { change ->
                                        val deltaX = change.positionChange().x
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                                        rawDragProgress = (rawDragProgress - deltaX / maxTravelPx).coerceIn(0f, 1f)

                                        if (rawDragProgress >= 0.42f && !midpointTicked) {
                                            midpointTicked = true
                                            if (hapticsEnabled) triggerMicroVibration(context, 10L)
                                        } else if (rawDragProgress < 0.36f) {
                                            midpointTicked = false
                                        }

                                        if (rawDragProgress >= 0.80f && !thresholdTicked) {
                                            thresholdTicked = true
                                            if (hapticsEnabled) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                triggerMicroVibration(context, 22L)
                                            }
                                        } else if (rawDragProgress < 0.76f) {
                                            thresholdTicked = false
                                        }
                                    }

                                    val velocityX = velocityTracker.calculateVelocity().x
                                    val shouldConfirm = rawDragProgress >= 0.80f ||
                                        (rawDragProgress >= 0.48f && velocityX <= -950f)

                                    scope.launch {
                                        settleAnim.snapTo(rawDragProgress)
                                        isDragging = false
                                        if (shouldConfirm && !confirmed) {
                                            confirmed = true
                                            settleAnim.animateTo(
                                                targetValue = 1f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.74f,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            )
                                            if (hapticsEnabled) {
                                                triggerConfirmVibration(context)
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                            completionWave.animateTo(
                                                targetValue = 1f,
                                                animationSpec = tween(
                                                    durationMillis = 240,
                                                    easing = FastOutSlowInEasing
                                                )
                                            )
                                            delay(40L)
                                            onConfirm()
                                        } else if (!confirmed) {
                                            settleAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.62f,
                                                    stiffness = 440f
                                                )
                                            )
                                        }
                                    }
                                } else {
                                    isDragging = false
                                }
                            }
                        }
                ) {
                    // GPU-drawn track surface, active trail, shimmer beam, animated chevrons & completion burst
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radiusPx = trackHeightPx * 0.5f

                        // 1) Base layered pill surface
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    primaryContainer.copy(alpha = 0.92f),
                                    lerp(primaryContainer, primaryColor, 0.10f)
                                )
                            ),
                            cornerRadius = CornerRadius(radiusPx, radiusPx)
                        )

                        // 2) Idle shimmer sweep moving RIGHT -> LEFT
                        if (!confirmed && effectiveProgress < 0.25f) {
                            val shimmerCenterX = shimmerPhase * trackWidthPx
                            val shimmerHalfWidth = trackWidthPx * 0.28f
                            val idleAlpha = (1f - effectiveProgress * 4f).coerceIn(0f, 1f)
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.26f * idleAlpha),
                                        confirmCyan.copy(alpha = 0.18f * idleAlpha),
                                        Color.Transparent
                                    ),
                                    startX = shimmerCenterX - shimmerHalfWidth,
                                    endX = shimmerCenterX + shimmerHalfWidth
                                ),
                                cornerRadius = CornerRadius(radiusPx, radiusPx)
                            )
                        }

                        // 3) Smooth swept liquid gradient trail from RIGHT edge to circle center
                        val trailStartX = (knobCenterX - knobSizePx * 0.35f).coerceIn(0f, trackWidthPx)
                        val trailWidth = (trackWidthPx - trailStartX).coerceAtLeast(0f)
                        if (trailWidth > 1f) {
                            val leadColor = lerp(primaryColor, confirmEmerald, readyFactor)
                            val tailColor = lerp(confirmCyan, confirmEmerald, readyFactor * 0.85f)
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        leadColor.copy(alpha = 0.88f),
                                        tailColor.copy(alpha = 0.52f + 0.36f * effectiveProgress)
                                    ),
                                    startX = trailStartX,
                                    endX = trackWidthPx
                                ),
                                topLeft = Offset(trailStartX, 0f),
                                size = Size(trailWidth, trackHeightPx),
                                cornerRadius = CornerRadius(radiusPx, radiusPx)
                            )
                        }

                        // 4) Soft radial aura behind the draggable circle
                        val auraAlpha = if (isDragging || isReadyZone) 0.48f else 0.20f + 0.12f * knobPulse
                        val auraColor = if (isReadyZone) confirmEmerald else confirmCyan
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    auraColor.copy(alpha = auraAlpha),
                                    Color.Transparent
                                ),
                                center = Offset(knobCenterX, trackHeightPx * 0.5f),
                                radius = knobSizePx * (0.95f + 0.25f * readyFactor)
                            ),
                            radius = knobSizePx * 1.15f,
                            center = Offset(knobCenterX, trackHeightPx * 0.5f)
                        )

                        // 5) Animated directional chevrons (<<<) on the left guiding right-to-left swipe
                        val chevronGroupAlpha = (1f - effectiveProgress * 1.9f).coerceIn(0f, 1f)
                        if (chevronGroupAlpha > 0.02f) {
                            val baseX = paddingPx + knobSizePx * 0.45f
                            val centerY = trackHeightPx * 0.5f
                            val chevronSize = 6.5.dp.toPx()
                            val spacing = 9.dp.toPx()
                            for (index in 0..2) {
                                val stagger = ((chevronWave + (2 - index) * 0.22f) % 1f)
                                val pulseAlpha = (1f - abs(stagger - 0.5f) * 2f).coerceIn(0.20f, 1f)
                                val cx = baseX + index * spacing - stagger * 3.dp.toPx()
                                val path = Path().apply {
                                    moveTo(cx + chevronSize * 0.55f, centerY - chevronSize)
                                    lineTo(cx - chevronSize * 0.45f, centerY)
                                    lineTo(cx + chevronSize * 0.55f, centerY + chevronSize)
                                }
                                drawPath(
                                    path = path,
                                    color = onPrimaryContainer.copy(alpha = pulseAlpha * chevronGroupAlpha * 0.72f),
                                    style = Stroke(
                                        width = 2.2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        // 6) Completion expanding light wave when confirmed
                        val wave = completionWave.value
                        if (wave > 0f) {
                            val waveRadius = (trackWidthPx * 1.05f) * wave
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.55f * (1f - wave)),
                                        confirmEmerald.copy(alpha = 0.45f * (1f - wave)),
                                        Color.Transparent
                                    ),
                                    center = Offset(paddingPx + knobSizePx * 0.5f, trackHeightPx * 0.5f),
                                    radius = waveRadius.coerceAtLeast(1f)
                                ),
                                radius = waveRadius,
                                center = Offset(paddingPx + knobSizePx * 0.5f, trackHeightPx * 0.5f)
                            )
                        }
                    }

                    // Crisp border overlay matching the dynamic readiness state
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(
                                width = if (isReadyZone || isDragging) 2.dp else 1.5.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(cornerRadius)
                            )
                    )

                    // Prompt label
                    val labelText = when {
                        confirmed -> "تم التأكيد ✓"
                        isReadyZone -> "أفلت للتأكيد"
                        else -> swipeLabel
                    }
                    val labelColor = when {
                        confirmed || isReadyZone -> Color.White
                        else -> onPrimaryContainer
                    }
                    val labelAlpha = when {
                        confirmed || isReadyZone -> 1f
                        else -> (1f - effectiveProgress * 0.65f).coerceIn(0.35f, 1f)
                    }

                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = labelColor.copy(alpha = labelAlpha),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(
                                start = if (isReadyZone) 44.dp else 28.dp,
                                end = if (isReadyZone) 12.dp else 44.dp
                            )
                    )

                    // Pure Box knob (zero pointerInput blocking) so touching directly on the circle tracks smoothly
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = knobLeftPx.roundToInt(),
                                    y = with(density) { trackPadding.roundToPx() }
                                )
                            }
                            .size(knobSize)
                            .graphicsLayer {
                                scaleX = knobScale
                                scaleY = knobScale
                            }
                            .shadow(
                                elevation = if (isDragging) 10.dp else 6.dp,
                                shape = CircleShape
                            )
                            .clip(CircleShape)
                            .background(knobColor)
                            .border(
                                width = 2.dp,
                                color = Color.White.copy(alpha = if (isReadyZone) 0.92f else 0.65f),
                                shape = CircleShape
                            )
                    ) {
                        val arrowRotation = -360f * readyFactor * 0.25f
                        if (isReadyZone) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = swipeLabel,
                                tint = Color.White,
                                modifier = Modifier
                                    .size(27.dp)
                                    .graphicsLayer {
                                        val checkScale = 0.85f + 0.25f * readyFactor
                                        scaleX = checkScale
                                        scaleY = checkScale
                                    }
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = swipeLabel,
                                tint = Color.White,
                                modifier = Modifier
                                    .size(26.dp)
                                    .graphicsLayer {
                                        translationX = -2.dp.toPx() * knobPulse * (1f - effectiveProgress)
                                        rotationZ = arrowRotation
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun triggerMicroVibration(context: Context, durationMs: Long) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator?.vibrate(
                VibrationEffect.createOneShot(durationMs, 80)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(durationMs, 80)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(durationMs)
            }
        }
    }
}

private fun triggerConfirmVibration(context: Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0L, 28L, 35L, 45L), intArrayOf(0, 140, 0, 220), -1)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(50L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(50L)
            }
        }
    }
}
