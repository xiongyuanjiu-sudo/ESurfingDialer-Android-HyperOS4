package com.esurfing.dialer.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.esurfing.dialer.core.engine.DialerPhase

/**
 * Semantic colors that hold WCAG AA contrast (>= 4.5:1) against the theme
 * surfaces in both light and dark mode. Provided from MainActivity so every
 * screen reads the same palette for the active theme.
 */
@Immutable
data class AppColors(
    val success: Color,
    val warning: Color,
    val danger: Color,
    val onDanger: Color,
)

val LightAppColors = AppColors(
    success = Color(0xFF0A7F57),
    warning = Color(0xFFB45309),
    danger = Color(0xFFC0392B),
    onDanger = Color.White,
)

val DarkAppColors = AppColors(
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    onDanger = Color(0xFF2B0909),
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** Shared text-size ladder for the hand-built composables outside Miuix components. */
object AppType {
    val Micro = 11.sp
    val Caption = 12.sp
    val Footnote = 13.sp
    val Body = 14.sp
    val BodyStrong = 15.sp
    val Title = 16.sp
    val HeroTitle = 19.sp
}

object AppShapes {
    val card = RoundedCornerShape(16.dp)
    val hero = RoundedCornerShape(26.dp)
    val tile = RoundedCornerShape(14.dp)
    val badge = RoundedCornerShape(6.dp)
    val pill = RoundedCornerShape(50)
}

/**
 * Per-phase hero gradients. Both ends of every gradient are dark enough that
 * white text on top stays at WCAG AA (>= 4.5:1).
 */
fun heroGradientFor(phase: DialerPhase): List<Color> = when (phase) {
    DialerPhase.ONLINE -> listOf(Color(0xFF0F5FC4), Color(0xFF0A7F57))
    DialerPhase.AUTHENTICATING, DialerPhase.PROBING -> listOf(Color(0xFF0F5FC4), Color(0xFF4A3FC4))
    DialerPhase.ERROR_BACKOFF, DialerPhase.WAITING_SMS, DialerPhase.LINK_UNREACHABLE -> listOf(Color(0xFFB8430F), Color(0xFFB3261E))
    DialerPhase.EXTERNAL_WIFI_ONLINE -> listOf(Color(0xFF0A7F6B), Color(0xFF0B6299))
    else -> listOf(Color(0xFF3A4352), Color(0xFF232830))
}

/** Masks an account identifier, keeping a short prefix and suffix visible. */
fun maskAccountId(user: String): String {
    if (user.length <= 4) return user
    return user.take(3) + "****" + user.takeLast(2)
}
