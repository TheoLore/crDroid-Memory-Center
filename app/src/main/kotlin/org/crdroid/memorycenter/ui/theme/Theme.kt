package org.crdroid.memorycenter.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val CrDroidCyan = Color(0xFF00ACC1)
private val CrDroidCyanLight = Color(0xFF4DD0E1)
private val CrDroidDeepSlate = Color(0xFF0B1320)
private val CrDroidCardDark = Color(0xFF131E30)

private val FallbackDarkColors = darkColorScheme(
    primary = CrDroidCyanLight,
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFFB1CBD0),
    background = CrDroidDeepSlate,
    surface = CrDroidDeepSlate,
    surfaceContainer = CrDroidCardDark,
)

private val FallbackLightColors = lightColorScheme(
    primary = CrDroidCyan,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB2EBF2),
    onPrimaryContainer = Color(0xFF001F24),
    secondary = Color(0xFF4A6267),
    background = Color(0xFFF5FAFB),
    surface = Color(0xFFF5FAFB),
    surfaceContainer = Color(0xFFEAF3F5),
)

@Composable
fun MemoryCenterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> FallbackDarkColors
        else -> FallbackLightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
