package com.bydassistantng.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/*
 * One look for the whole app, matching DriveDeck: a deep blue-black page, raised rounded cards and a single
 * light-blue accent. It is a fixed palette, not the system's dynamic colours, so the app looks the same on
 * every head unit and next to the user's other apps.
 */

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4FC3F7),
    onPrimary = Color(0xFF0B0F14),
    primaryContainer = Color(0xFF24506A),
    onPrimaryContainer = Color(0xFFD6F1FF),
    secondaryContainer = Color(0xFF2F3846),
    onSecondaryContainer = Color(0xFFE8EAED),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE8EAED),
    surface = Color(0xFF0B0F14),
    onSurface = Color(0xFFE8EAED),
    surfaceVariant = Color(0xFF2F3846),
    onSurfaceVariant = Color(0xFF9AA0A6),
    surfaceContainer = Color(0xFF18202B),
    surfaceContainerHigh = Color(0xFF18202B),
    surfaceContainerHighest = Color(0xFF2F3846),
    outline = Color(0xFF2A3544),
    outlineVariant = Color(0xFF18202B),
    error = Color(0xFFFFB4AB),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0277BD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEBFA),
    onPrimaryContainer = Color(0xFF002A40),
    secondaryContainer = Color(0xFFE3E8EE),
    onSecondaryContainer = Color(0xFF11181C),
    background = Color(0xFFF2F5F8),
    onBackground = Color(0xFF11181C),
    surface = Color(0xFFF2F5F8),
    onSurface = Color(0xFF11181C),
    surfaceVariant = Color(0xFFE3E8EE),
    onSurfaceVariant = Color(0xFF59656D),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE3E8EE),
    outline = Color(0xFFB4C0C6),
    outlineVariant = Color(0xFFE2E8EB),
    error = Color(0xFFB3261E),
)

@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
