package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val RacingDarkColorScheme = darkColorScheme(
    primary = CanyonGold,
    onPrimary = AbyssNavy,
    secondary = TurboCyan,
    onSecondary = AbyssNavy,
    tertiary = CrimsonBoost,
    onTertiary = TextPrimary,
    background = AbyssNavy,
    onBackground = TextPrimary,
    surface = SurfacePanel,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextMuted,
    outline = OutlineSubtle,
    error = CrimsonBoost,
    onError = TextPrimary
)

@Composable
fun WillRunTillDoneTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = RacingDarkColorScheme,
        typography = GameTypography,
        content = content
    )
}
