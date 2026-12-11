package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FlatSplitSemanticColors(
    val positive: Color = EmeraldPositive,
    val positiveContainer: Color = EmeraldPositiveContainer,
    val onPositiveContainer: Color = OnEmeraldContainer,
    val negative: Color = CoralNegative,
    val negativeContainer: Color = CoralNegativeContainer,
    val onNegativeContainer: Color = OnCoralContainer,
    val pending: Color = AmberPending,
    val pendingContainer: Color = AmberPendingContainer,
    val onPendingContainer: Color = OnAmberContainer,
    val cardBorder: Color = HairlineOutline,
    val mutedText: Color = InkSecondary,
)

val LocalFlatSplitColors = staticCompositionLocalOf { FlatSplitSemanticColors() }

private val FlatSplitLightColorScheme = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = Color.White,
    primaryContainer = IndigoContainer,
    onPrimaryContainer = OnIndigoContainer,
    secondary = SlateSecondary,
    onSecondary = Color.White,
    secondaryContainer = SlateContainer,
    onSecondaryContainer = OnSlateContainer,
    tertiary = TealTertiary,
    onTertiary = Color.White,
    tertiaryContainer = TealContainer,
    onTertiaryContainer = OnTealContainer,
    background = CanvasBackground,
    onBackground = InkPrimary,
    surface = CardSurface,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = InkSecondary,
    outline = HairlineOutline,
    outlineVariant = HairlineSubtle,
    error = CoralNegative,
    onError = Color.White,
    errorContainer = CoralNegativeContainer,
    onErrorContainer = OnCoralContainer,
)

val FlatSplitShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FlatSplitTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalFlatSplitColors provides FlatSplitSemanticColors(),
    ) {
        MaterialTheme(
            colorScheme = FlatSplitLightColorScheme,
            typography = FlatSplitTypography,
            shapes = FlatSplitShapes,
            content = content,
        )
    }
}
