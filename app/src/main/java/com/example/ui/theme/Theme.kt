package com.example.ui.theme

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

private val DarkColorScheme = darkColorScheme(
    primary = FitGreenLight,
    onPrimary = OnFitGreenContainer,
    primaryContainer = Color(0xFF005235),
    onPrimaryContainer = FitGreenContainer,
    secondary = FitBlueLight,
    onSecondary = OnFitBlueContainer,
    secondaryContainer = Color(0xFF00497D),
    onSecondaryContainer = FitBlueContainer,
    tertiary = FitOrangeLight,
    onTertiary = OnFitOrangeContainer,
    tertiaryContainer = Color(0xFF8C3C00),
    onTertiaryContainer = FitOrangeContainer
)

private val LightColorScheme = lightColorScheme(
    primary = FitGreen,
    onPrimary = Color.White,
    primaryContainer = FitGreenContainer,
    onPrimaryContainer = OnFitGreenContainer,
    secondary = FitBlue,
    onSecondary = Color.White,
    secondaryContainer = FitBlueContainer,
    onSecondaryContainer = OnFitBlueContainer,
    tertiary = FitOrange,
    onTertiary = Color.White,
    tertiaryContainer = FitOrangeContainer,
    onTertiaryContainer = OnFitOrangeContainer
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
