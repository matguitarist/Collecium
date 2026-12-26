package io.github.matguitarist.collecium.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The price sticker: the one orange thing on a page, for what a copy is worth. The same in light and dark. */
val Sticker = Color(0xFFFF6A2E)
val OnSticker = Color(0xFF1D1712)

private val Light = lightColorScheme(
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    primary = Color(0xFFB83A00), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCD), onPrimaryContainer = Color(0xFF3A1000),
    secondary = Color(0xFF5A5653), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBCD), onSecondaryContainer = Color(0xFF3A1000),
    background = Color(0xFFFBF9F8), onBackground = Color(0xFF1C1B1A),
    surface = Color(0xFFFBF9F8), onSurface = Color(0xFF1C1B1A),
    surfaceVariant = Color(0xFFE8E4E1), onSurfaceVariant = Color(0xFF5A5653),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F3F1),
    surfaceContainer = Color(0xFFF1EEEC), surfaceContainerHigh = Color(0xFFECE9E6),
    surfaceContainerHighest = Color(0xFFE8E4E1),
    outline = Color(0xFF85807C), outlineVariant = Color(0xFFD8D3CF),
    inverseSurface = Color(0xFF31302F), inverseOnSurface = Color(0xFFF4F0ED), inversePrimary = Color(0xFFFFB59A),
)

private val Dark = darkColorScheme(
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
    primary = Color(0xFFFFB59A), onPrimary = Color(0xFF571E00),
    primaryContainer = Color(0xFF6B2A0C), onPrimaryContainer = Color(0xFFFFDBCD),
    secondary = Color(0xFFB5AFAB), onSecondary = Color(0xFF211F1E),
    secondaryContainer = Color(0xFF6B2A0C), onSecondaryContainer = Color(0xFFFFDBCD),
    background = Color(0xFF141312), onBackground = Color(0xFFE8E3E0),
    surface = Color(0xFF141312), onSurface = Color(0xFFE8E3E0),
    surfaceVariant = Color(0xFF2F2C2B), onSurfaceVariant = Color(0xFFB5AFAB),
    surfaceContainerLowest = Color(0xFF0F0E0D), surfaceContainerLow = Color(0xFF1C1B1A),
    surfaceContainer = Color(0xFF211F1E), surfaceContainerHigh = Color(0xFF282625),
    surfaceContainerHighest = Color(0xFF2F2C2B),
    outline = Color(0xFF8F8985), outlineVariant = Color(0xFF45413F),
    inverseSurface = Color(0xFFE8E3E0), inverseOnSurface = Color(0xFF31302F), inversePrimary = Color(0xFFB83A00),
)

@Composable
fun ColleciumTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
