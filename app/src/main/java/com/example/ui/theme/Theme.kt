package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DanceAlarmDarkColorScheme = darkColorScheme(
    primary = NeonEmerald,
    onPrimary = DeepEmerald,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = MintGlow,
    secondary = PulseCoral,
    onSecondary = PureFrost,
    secondaryContainer = CoralContainer,
    onSecondaryContainer = PulseCoral,
    tertiary = AmberSignal,
    onTertiary = ObsidianVoid,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberSignal,
    background = ObsidianVoid,
    onBackground = PureFrost,
    surface = MidnightSurface,
    onSurface = PureFrost,
    surfaceVariant = SlateCard,
    onSurfaceVariant = MutedSilver,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = SlateCard,
    surfaceContainerHigh = ElevatedSlate,
    outline = OutlineSlate,
    outlineVariant = ElevatedSlate,
    error = PulseCoral,
    onError = DeepCoral
)

@Composable
fun DanceAlarmTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = DanceAlarmDarkColorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    DanceAlarmTheme(content = content)
}
