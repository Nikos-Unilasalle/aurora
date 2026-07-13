package com.aurora.irc.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val AuroraDarkColors = darkColorScheme(
    primary = AuroraTeal,
    secondary = AuroraViolet,
    tertiary = AuroraPink,
    background = AuroraDeep,
    surface = AuroraSurfaceDark,
)

private val AuroraLightColors = lightColorScheme(
    primary = AuroraTealLight,
    onPrimary = Color.White,
    primaryContainer = PastelMint,
    onPrimaryContainer = Color(0xFF00443C),
    secondary = AuroraVioletLight,
    onSecondary = Color.White,
    secondaryContainer = PastelLilac,
    onSecondaryContainer = Color(0xFF2A2160),
    tertiary = AuroraPinkLight,
    onTertiary = Color.White,
    tertiaryContainer = PastelRose,
    onTertiaryContainer = Color(0xFF5C1130),
    background = AuroraBgLight,
    surface = Color.White,
    surfaceVariant = AuroraSurfaceVariantLight,
    onSurfaceVariant = Color(0xFF3E3A4E),
)

/**
 * Aurora's app theme.
 *
 * @param dynamicColor use Material You wallpaper-derived colors on Android 12+.
 * @param amoled paint dark backgrounds pure black to save power on OLED panels.
 */
@Composable
fun AuroraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    amoled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val baseScheme = when {
        dynamicColor && supportsDynamic && darkTheme -> dynamicDarkColorScheme(context)
        dynamicColor && supportsDynamic && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> AuroraDarkColors
        else -> AuroraLightColors
    }

    val colorScheme = if (darkTheme && amoled) {
        baseScheme.copy(background = AuroraBlack, surface = AuroraBlack)
    } else baseScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AuroraTypography,
        content = content,
    )
}
