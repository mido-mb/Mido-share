package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.delay

private val SplashSkyBlue = Color(0xFF0BB6FB)

@Composable
fun HelloSplashScreen(
    onFinished: () -> Unit
) {
    var showStudioLogo by remember { mutableStateOf(true) }
    val drawProgress = remember { Animatable(0f) }
    val glowAlpha = remember { Animatable(0.28f) }

    LaunchedEffect(Unit) {
        // MIDO STUDIO startup logo first, then the hello welcome.
        delay(1200L)
        showStudioLogo = false
        // Slow Apple-like cursive "hello" write-on (~2.45s write + ~0.55s settle = 3.0s)
        drawProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 2450,
                easing = CubicBezierEasing(0.35f, 0.05f, 0.25f, 1.0f)
            )
        )
        glowAlpha.animateTo(
            targetValue = 0.42f,
            animationSpec = tween(durationMillis = 320)
        )
        delay(230L)
        onFinished()
    }

    if (showStudioLogo) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.mido_studio_logo),
                contentDescription = "MIDO STUDIO",
                contentScale = ContentScale.Fit,
                modifier = Modifier.width(320.dp).height(320.dp).padding(24.dp)
            )
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashSkyBlue)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hello_splash),
            contentDescription = "شاشة الترحيب Mido Share",
            contentScale = ContentScale.Crop,
            alignment = Alignment.BottomCenter,
            modifier = Modifier.fillMaxSize()
        )

        // Position cursive "hello" in the open sky above the character
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 24.dp)
        ) {
            val canvasWidth = (maxWidth * 0.84f).coerceIn(240.dp, 380.dp)
            val canvasHeight = canvasWidth * (150f / 360f)
            val topOffset = (maxHeight * 0.16f).coerceIn(48.dp, 160.dp)

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topOffset),
                    contentAlignment = Alignment.TopCenter
                ) {
                    HelloScriptCanvas(
                        progress = drawProgress.value,
                        glowAlpha = glowAlpha.value,
                        modifier = Modifier
                            .width(canvasWidth)
                            .height(canvasHeight)
                    )
                }
            }
        }
    }
}

@Composable
private fun HelloScriptCanvas(
    progress: Float,
    glowAlpha: Float,
    modifier: Modifier = Modifier
) {
    val basePath = remember { buildAppleStyleHelloPath() }
    val scaledPath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(modifier = modifier) {
        val scaleX = size.width / 360f
        val scaleY = size.height / 150f
        val scale = minOf(scaleX, scaleY)

        scaledPath.reset()
        scaledPath.addPath(basePath)
        val matrix = Matrix()
        matrix.scale(scale, scale)
        scaledPath.transform(matrix)

        pathMeasure.setPath(scaledPath, false)
        val totalLength = pathMeasure.length
        if (totalLength <= 0f) return@Canvas

        val stopDistance = (totalLength * progress.coerceIn(0f, 1f))
        segmentPath.reset()
        if (stopDistance > 0f) {
            pathMeasure.getSegment(0f, stopDistance, segmentPath, true)
        }

        val strokeWidthPx = (8.4f * scale).coerceAtLeast(4f)
        val glowWidthPx = strokeWidthPx * 2.1f

        // Soft outer luminous halo
        drawPath(
            path = segmentPath,
            color = Color.White.copy(alpha = glowAlpha),
            style = Stroke(
                width = glowWidthPx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Subtle cool drop-shadow behind the white script for crispness on bright sky
        drawPath(
            path = segmentPath,
            color = Color(0xFF0277BD).copy(alpha = 0.22f),
            style = Stroke(
                width = strokeWidthPx * 1.28f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Primary crisp white cursive stroke
        drawPath(
            path = segmentPath,
            color = Color.White,
            style = Stroke(
                width = strokeWidthPx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Gentle illuminated pen-tip while actively writing
        if (progress in 0.015f..0.985f) {
            val tip = pathMeasure.getPosition(stopDistance)
            drawCircle(
                color = Color.White.copy(alpha = 0.45f),
                radius = strokeWidthPx * 1.15f,
                center = tip
            )
            drawCircle(
                color = Color.White,
                radius = strokeWidthPx * 0.58f,
                center = tip
            )
        }
    }
}

private fun buildAppleStyleHelloPath(): Path {
    // 360 x 150 coordinate box: continuous cursive "hello"
    return Path().apply {
        // Entry lead-in & 'h' ascender
        moveTo(20f, 104f)
        cubicTo(36f, 92f, 64f, 44f, 58f, 24f)
        cubicTo(52f, 14f, 40f, 34f, 42f, 114f)
        // 'h' arch
        cubicTo(45f, 84f, 62f, 68f, 72f, 70f)
        cubicTo(82f, 72f, 78f, 98f, 82f, 110f)
        cubicTo(86f, 118f, 98f, 114f, 110f, 100f)

        // 'e' loop
        cubicTo(124f, 90f, 136f, 75f, 122f, 69f)
        cubicTo(108f, 66f, 102f, 82f, 105f, 98f)
        cubicTo(108f, 118f, 132f, 118f, 152f, 96f)

        // First 'l'
        cubicTo(170f, 78f, 192f, 42f, 186f, 24f)
        cubicTo(180f, 14f, 168f, 34f, 170f, 106f)
        cubicTo(172f, 120f, 190f, 118f, 204f, 96f)

        // Second 'l'
        cubicTo(222f, 78f, 244f, 42f, 238f, 24f)
        cubicTo(232f, 14f, 220f, 34f, 222f, 106f)
        cubicTo(224f, 120f, 244f, 118f, 258f, 96f)

        // 'o' + graceful exit flourish
        cubicTo(268f, 84f, 276f, 70f, 286f, 71f)
        cubicTo(272f, 70f, 260f, 82f, 260f, 96f)
        cubicTo(260f, 112f, 272f, 118f, 284f, 116f)
        cubicTo(296f, 114f, 302f, 102f, 298f, 88f)
        cubicTo(295f, 77f, 288f, 71f, 284f, 75f)
        cubicTo(286f, 86f, 304f, 96f, 334f, 83f)
    }
}
