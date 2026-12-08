package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MadhuramDarkScheme = darkColorScheme(
    primary = AmberGold,
    onPrimary = OnAmberGold,
    primaryContainer = DeepAmberContainer,
    onPrimaryContainer = AmberGold,
    secondary = DustyRose,
    onSecondary = Color(0xFF2E0B14),
    secondaryContainer = DeepRoseContainer,
    onSecondaryContainer = DustyRose,
    tertiary = JadeTeal,
    onTertiary = Color(0xFF062622),
    tertiaryContainer = DeepTealContainer,
    onTertiaryContainer = JadeTeal,
    background = MidnightPlum,
    onBackground = WarmIvory,
    surface = VelvetSurface,
    onSurface = WarmIvory,
    surfaceVariant = VelvetElevated,
    onSurfaceVariant = SoftLavenderMuted,
    outline = VelvetOutline,
    outlineVariant = Color(0xFF2B223D),
    error = Color(0xFFFF7A85),
    onError = Color(0xFF3A060B)
)

private val MadhuramLightScheme = lightColorScheme(
    primary = WarmGoldLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5C2),
    onPrimaryContainer = Color(0xFF361D00),
    secondary = WarmRoseLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFD9E0),
    onSecondaryContainer = Color(0xFF3E0818),
    tertiary = DeepTealLightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC7F2EB),
    onTertiaryContainer = Color(0xFF002722),
    background = IvoryBackground,
    onBackground = CharcoalInk,
    surface = IvorySurface,
    onSurface = CharcoalInk,
    surfaceVariant = IvoryCard,
    onSurfaceVariant = WarmMutedInk,
    outline = Color(0xFFD0C3B4)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true, // Signature Twilight Velvet mood by default
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MadhuramDarkScheme else MadhuramLightScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
