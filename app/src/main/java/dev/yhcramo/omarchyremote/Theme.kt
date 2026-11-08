package dev.yhcramo.omarchyremote

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Omarchy's default theme: near-black surfaces, muted grey text, one accent.
val OmarchyBackground = Color(0xFF101315)
val OmarchySurface = Color(0xFF1A1F22)
val OmarchySurfaceHigh = Color(0xFF242B2F)
val OmarchyBorder = Color(0xFF2A3135)
val OmarchyForeground = Color(0xFFCACCCC)
val OmarchyMuted = Color(0xFF707880)
val OmarchyUrgent = Color(0xFFA55555)

private val Colors = darkColorScheme(
    primary = OmarchyForeground,
    onPrimary = OmarchyBackground,
    secondary = OmarchyMuted,
    background = OmarchyBackground,
    onBackground = OmarchyForeground,
    surface = OmarchySurface,
    onSurface = OmarchyForeground,
    surfaceVariant = OmarchySurfaceHigh,
    onSurfaceVariant = OmarchyMuted,
    outline = OmarchyBorder,
    error = OmarchyUrgent,
)

private val TextStyles = Typography().let { base ->
    base.copy(
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
        ),
    )
}

@Composable
fun OmarchyRemoteTheme(content: @Composable () -> Unit) {
    // Omarchy is dark by design; the system setting is intentionally ignored.
    isSystemInDarkTheme()
    MaterialTheme(colorScheme = Colors, typography = TextStyles, content = content)
}
