package app.sarau.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import app.sarau.data.AccentTint

@Immutable
data class SarauColors(
    val bg: Color = Color(0xFF0E0E11),
    val surface: Color = Color(0xFF16161A),
    val surfaceElevated: Color = Color(0xFF1F1F25),
    val surfaceActive: Color = Color(0xFF292931),
    val border: Color = Color(0xFF31313B),
    val ink: Color = Color(0xFFF3F3F6),
    val inkMuted: Color = Color(0xFFA6A6B2),
    val inkSubtle: Color = Color(0xFF757582),
    val accent: Color = Color(0xFFE0AA60),
    val accentStrong: Color = Color(0xFFF0BE75),
    val accentInk: Color = Color(0xFF1B1713),
    val danger: Color = Color(0xFFE0645C),
    val ok: Color = Color(0xFF68B884),
)

val LocalSarauColors = staticCompositionLocalOf { SarauColors() }

fun accentForTint(tint: AccentTint, dynamicAccent: Color? = null): Triple<Color, Color, Color> = when (tint) {
    AccentTint.BRASS -> Triple(Color(0xFFE0AA60), Color(0xFFF0BE75), Color(0xFF1B1713))
    AccentTint.EMERALD -> Triple(Color(0xFF5DC489), Color(0xFF78D69E), Color(0xFF0E1D14))
    AccentTint.TERRACOTTA -> Triple(Color(0xFFE07D5C), Color(0xFFEF9577), Color(0xFF1E130F))
    AccentTint.INDIGO -> Triple(Color(0xFF7EA2F0), Color(0xFF9AB7F7), Color(0xFF101829))
    AccentTint.BERRY -> Triple(Color(0xFFD67AC2), Color(0xFFE598D3), Color(0xFF1F111C))
    AccentTint.DYNAMIC -> {
        val base = dynamicAccent ?: Color(0xFFC8CCD4)
        val ink = if (base.luminance() > 0.55f) Color(0xFF101013) else Color(0xFFF5F5F7)
        Triple(base, lerp(base, Color.White, 0.22f), ink)
    }
}

@Composable
fun SarauTheme(
    tint: AccentTint = AccentTint.DYNAMIC,
    dynamicAccent: Color? = null,
    content: @Composable () -> Unit,
) {
    val (targetAccent, targetAccentStrong, accentInk) = accentForTint(tint, dynamicAccent)
    val accent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "sarauAccent",
    )
    val accentStrong by animateColorAsState(
        targetValue = targetAccentStrong,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "sarauAccentStrong",
    )

    val bgTintAmount = if (tint == AccentTint.DYNAMIC) 0.06f else 0.04f
    val surfaceTintAmount = if (tint == AccentTint.DYNAMIC) 0.08f else 0.055f

    val palette = SarauColors(
        bg = lerp(Color(0xFF0E0E11), accent, bgTintAmount),
        surface = lerp(Color(0xFF16161A), accent, surfaceTintAmount),
        surfaceElevated = lerp(Color(0xFF1F1F25), accent, surfaceTintAmount + 0.015f),
        surfaceActive = lerp(Color(0xFF292931), accent, 0.09f),
        border = lerp(Color(0xFF31313B), accent, 0.11f),
        ink = lerp(Color(0xFFF3F3F6), accent, 0.03f),
        inkMuted = lerp(Color(0xFFA6A6B2), accent, 0.06f),
        inkSubtle = lerp(Color(0xFF757582), accent, 0.07f),
        accent = accent,
        accentStrong = accentStrong,
        accentInk = accentInk,
    )
    val scheme = darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.accentInk,
        primaryContainer = palette.accent.copy(alpha = 0.22f),
        onPrimaryContainer = palette.accentStrong,
        secondary = palette.accent,
        onSecondary = palette.accentInk,
        secondaryContainer = palette.accent.copy(alpha = 0.20f),
        onSecondaryContainer = palette.accentStrong,
        tertiary = palette.accentStrong,
        surfaceTint = palette.accent,
        background = palette.bg,
        onBackground = palette.ink,
        surface = palette.surface,
        onSurface = palette.ink,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.inkMuted,
        surfaceContainerLowest = palette.bg,
        surfaceContainerLow = palette.bg,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surfaceElevated,
        surfaceContainerHighest = palette.surfaceActive,
        outline = palette.border,
        error = palette.danger,
    )

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalSarauColors provides palette,
            LocalContentColor provides palette.ink,
            content = content,
        )
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSec = ms / 1000
    val hours = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, mins, secs) else "%d:%02d".format(mins, secs)
}
