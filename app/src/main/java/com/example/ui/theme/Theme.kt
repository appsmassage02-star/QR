package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val PersonalQrLightColorScheme = lightColorScheme(
    primary = DeepTealPrimary,
    onPrimary = OnPrimaryWhite,
    primaryContainer = MintPrimaryContainer,
    onPrimaryContainer = OnMintPrimaryContainer,
    secondary = SlateSecondary,
    onSecondary = OnPrimaryWhite,
    secondaryContainer = SecondaryContainer,
    onSecondaryContainer = OnSecondaryContainer,
    tertiary = WarmAmberTertiary,
    tertiaryContainer = TertiaryContainer,
    background = AlabasterBackground,
    onBackground = DeepCharcoalText,
    surface = CrispSurface,
    onSurface = DeepCharcoalText,
    surfaceVariant = SoftMintSurface,
    onSurfaceVariant = MutedSlateText,
    outline = SubtleOutline,
    outlineVariant = SubtleOutline,
    error = ErrorRed,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerDark
)

private val PersonalQrShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PersonalQrTheme(
    content: @Composable () -> Unit
) {
    // Enforce light calm design and explicit Arabic RTL layout direction
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = PersonalQrLightColorScheme,
            typography = PersonalQrTypography,
            shapes = PersonalQrShapes,
            content = content
        )
    }
}
