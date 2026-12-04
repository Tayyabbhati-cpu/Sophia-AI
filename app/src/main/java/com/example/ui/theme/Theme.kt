package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.sophia.model.AppLanguage

private val ColorMixHigh = androidx.compose.ui.graphics.Color(0xFF252A47)

private val SophiaDarkColorScheme = darkColorScheme(
    primary = SophiaViolet,
    onPrimary = ObsidianBackground,
    primaryContainer = SophiaVioletContainer,
    onPrimaryContainer = SophiaOnVioletContainer,
    secondary = SophiaSkyBlue,
    onSecondary = ObsidianBackground,
    secondaryContainer = SophiaSkyContainer,
    onSecondaryContainer = SophiaOnSkyContainer,
    tertiary = SophiaCyanGlow,
    onTertiary = ObsidianBackground,
    background = ObsidianBackground,
    onBackground = SophiaTextPrimary,
    surface = ObsidianSurface,
    onSurface = SophiaTextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = SophiaTextSecondary,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ColorMixHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = StatusError,
    onError = ObsidianBackground,
    errorContainer = StatusErrorContainer,
    onErrorContainer = StatusError
)

val SophiaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SophiaTheme(
    language: AppLanguage = AppLanguage.HINDI,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SophiaDarkColorScheme,
        typography = sophiaTypography(language),
        shapes = SophiaShapes,
        content = content
    )
}
