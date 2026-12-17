package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

val LocalBubbleCornerDp = staticCompositionLocalOf<Dp> { 20.dp }
val LocalHapticsEnabled = staticCompositionLocalOf { true }
val LocalEnterToSend = staticCompositionLocalOf { false }

private val MidoShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MidoShareTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColors: Boolean = false,
    accentKey: String = "sky",
    fontScale: Float = 1.0f,
    bubbleCornerDp: Dp = 20.dp,
    hapticsEnabled: Boolean = true,
    enterToSend: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val accent = findAccentOption(accentKey)
    val colorScheme = if (dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (darkTheme) {
        darkColorScheme(
            primary = accent.darkPrimary,
            onPrimary = Color(0xFF042F49),
            primaryContainer = accent.primary.copy(alpha = 0.22f),
            onPrimaryContainer = Color(0xFFE0F2FE),
            secondary = Color(0xFF38BDF8),
            onSecondary = Color(0xFF082F49),
            secondaryContainer = DarkSurfaceVariant,
            onSecondaryContainer = TextPrimaryDark,
            background = DarkBackground,
            onBackground = TextPrimaryDark,
            surface = DarkSurface,
            onSurface = TextPrimaryDark,
            surfaceVariant = DarkSurfaceVariant,
            onSurfaceVariant = TextSecondaryDark,
            outline = DarkBorder,
            error = Color(0xFFF87171),
            onError = Color(0xFF450A0A)
        )
    } else {
        lightColorScheme(
            primary = accent.primary,
            onPrimary = Color.White,
            primaryContainer = accent.lightContainer,
            onPrimaryContainer = Color(0xFF0C4A6E),
            secondary = SkyPrimaryDark,
            onSecondary = Color.White,
            secondaryContainer = SkySurfaceLight,
            onSecondaryContainer = TextPrimaryLight,
            background = SkyBackgroundLight,
            onBackground = TextPrimaryLight,
            surface = Color.White,
            onSurface = TextPrimaryLight,
            surfaceVariant = SkySurfaceLight,
            onSurfaceVariant = TextSecondaryLight,
            outline = SkyBorderLight,
            error = Color(0xFFDC2626),
            onError = Color.White
        )
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalBubbleCornerDp provides bubbleCornerDp,
        LocalHapticsEnabled provides hapticsEnabled,
        LocalEnterToSend provides enterToSend
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = midoTypography(fontScale),
            shapes = MidoShapes,
            content = content
        )
    }
}
