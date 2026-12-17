package com.example.ui.theme

import androidx.compose.ui.graphics.Color

val SkyPrimary = Color(0xFF0EA5E9)
val SkyPrimaryDark = Color(0xFF0284C7)
val SkyLightContainer = Color(0xFFE0F2FE)
val SkySurfaceLight = Color(0xFFF0F9FF)
val SkyBackgroundLight = Color(0xFFF8FAFC)
val SkyBorderLight = Color(0xFFBAE6FD)

val DarkBackground = Color(0xFF0B1120)
val DarkSurface = Color(0xFF111827)
val DarkSurfaceVariant = Color(0xFF1E293B)
val DarkBorder = Color(0xFF334155)

val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)
val TextPrimaryDark = Color(0xFFF8FAFC)
val TextSecondaryDark = Color(0xFF94A3B8)

val StatusConnected = Color(0xFF10B981)
val StatusConnecting = Color(0xFFF59E0B)
val StatusDisconnected = Color(0xFFEF4444)

data class ChatAccentOption(
    val key: String,
    val labelAr: String,
    val primary: Color,
    val lightContainer: Color,
    val darkPrimary: Color
)

val ChatAccentOptions = listOf(
    ChatAccentOption("sky", "أزرق سماوي", Color(0xFF0EA5E9), Color(0xFFE0F2FE), Color(0xFF38BDF8)),
    ChatAccentOption("ocean", "أزرق ملكي", Color(0xFF2563EB), Color(0xFFDBEAFE), Color(0xFF60A5FA)),
    ChatAccentOption("indigo", "نيلي عصري", Color(0xFF6366F1), Color(0xFFE0E7FF), Color(0xFF818CF8)),
    ChatAccentOption("teal", "فيروزي", Color(0xFF14B8A6), Color(0xFFCCFBF1), Color(0xFF2DD4BF)),
    ChatAccentOption("emerald", "زمردي", Color(0xFF10B981), Color(0xFFD1FAE5), Color(0xFF34D399)),
    ChatAccentOption("violet", "بنفسجي", Color(0xFF8B5CF6), Color(0xFFEDE9FE), Color(0xFFA78BFA)),
    ChatAccentOption("amber", "عنبري دافئ", Color(0xFFF59E0B), Color(0xFFFEF3C7), Color(0xFFFBBF24)),
    ChatAccentOption("rose", "مرجاني", Color(0xFFF43F5E), Color(0xFFFFE4E6), Color(0xFFFB7185))
)

fun findAccentOption(key: String): ChatAccentOption =
    ChatAccentOptions.firstOrNull { it.key == key } ?: ChatAccentOptions.first()
