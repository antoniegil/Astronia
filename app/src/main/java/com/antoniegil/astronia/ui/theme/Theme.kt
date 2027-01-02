package com.antoniegil.astronia.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.antoniegil.astronia.ui.theme.monet.LocalTonalPalettes
import com.antoniegil.astronia.ui.theme.monet.dynamicColorScheme
import com.antoniegil.astronia.util.manager.SettingsManager
import com.kyant.monet.PaletteStyle
import com.kyant.monet.TonalPalettes.Companion.toTonalPalettes

val LocalBackgroundPlay = compositionLocalOf { false }
val LocalProxyEnabled = compositionLocalOf { false }
val LocalProxyHost = compositionLocalOf { "" }
val LocalProxyPort = compositionLocalOf { 8080 }

val LocalThemeMode = compositionLocalOf { 0 }
val LocalSeedColor = compositionLocalOf { 0xd40054 }
val LocalPaletteStyleIndex = compositionLocalOf { 0 }
val LocalDynamicColorSwitch = compositionLocalOf { false }
val LocalHighContrast = compositionLocalOf { false }
val LocalFixedColorRoles = compositionLocalOf {
    FixedColorRoles.fromColorSchemes(
        lightColors = androidx.compose.material3.lightColorScheme(),
        darkColors = androidx.compose.material3.darkColorScheme(),
    )
}

val paletteStyles = listOf(
    PaletteStyle.TonalSpot,
    PaletteStyle.Spritz,
    PaletteStyle.FruitSalad,
    PaletteStyle.Vibrant,
    PaletteStyle.Monochrome
)

@Composable
fun SettingsProvider(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val themeSettings by SettingsManager.themeSettingsFlow.collectAsState()
    val backgroundPlay = SettingsManager.getBackgroundPlay(context)
    val proxyEnabled = SettingsManager.getProxyEnabled(context)
    val proxyHost = SettingsManager.getProxyHost(context)
    val proxyPort = SettingsManager.getProxyPort(context)
    
    val systemInDarkTheme = isSystemInDarkTheme()
    
    val isDarkTheme = when (themeSettings.themeMode) {
        1 -> false
        2 -> true
        else -> systemInDarkTheme
    }
    
    val tonalPalettes = remember(
        themeSettings.dynamicColor,
        themeSettings.seedColor,
        themeSettings.paletteStyleIndex,
        isDarkTheme,
        context
    ) {
        if (themeSettings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDarkTheme) {
                androidx.compose.material3.dynamicDarkColorScheme(context)
            } else {
                androidx.compose.material3.dynamicLightColorScheme(context)
            }.toTonalPalettes()
        } else {
            Color(themeSettings.seedColor).toTonalPalettes(
                paletteStyles.getOrElse(themeSettings.paletteStyleIndex) { PaletteStyle.TonalSpot }
            )
        }
    }

    val fixedColorRoles = remember(tonalPalettes) {
        FixedColorRoles.fromTonalPalettes(tonalPalettes)
    }
    
    CompositionLocalProvider(
        LocalThemeMode provides themeSettings.themeMode,
        LocalSeedColor provides themeSettings.seedColor,
        LocalPaletteStyleIndex provides themeSettings.paletteStyleIndex,
        LocalDynamicColorSwitch provides themeSettings.dynamicColor,
        LocalHighContrast provides themeSettings.highContrast,
        LocalTonalPalettes provides tonalPalettes,
        LocalFixedColorRoles provides fixedColorRoles,
        LocalBackgroundPlay provides backgroundPlay,
        LocalProxyEnabled provides proxyEnabled,
        LocalProxyHost provides proxyHost,
        LocalProxyPort provides proxyPort
    ) {
        AstroniaTheme(
            isDarkTheme = isDarkTheme,
            isHighContrastModeEnabled = themeSettings.highContrast,
            content = content
        )
    }
}

@Composable
fun AstroniaTheme(
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    isHighContrastModeEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current

    LaunchedEffect(isDarkTheme, view) {
        if (!view.isInEditMode) {
            view.context.findActivity()?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDarkTheme
                    isAppearanceLightNavigationBars = !isDarkTheme
                }
            }
        }
    }

    val baseColorScheme = dynamicColorScheme(!isDarkTheme)
    val colorScheme = remember(baseColorScheme, isHighContrastModeEnabled, isDarkTheme) {
        if (isHighContrastModeEnabled && isDarkTheme) {
            // Avoid #000000 due to HWUI/compositor UI freeze on some older Android 10 devices (Issue #6).
            val trueBlack = Color(0xFF010101)
            baseColorScheme.copy(
                surface = trueBlack,
                background = trueBlack,
                surfaceDim = trueBlack,
                surfaceContainerLowest = trueBlack,
                surfaceContainerLow = baseColorScheme.surfaceContainerLowest,
                surfaceContainer = baseColorScheme.surfaceContainerLow,
                surfaceContainerHigh = baseColorScheme.surfaceContainer,
                surfaceContainerHighest = baseColorScheme.surfaceContainerHigh,
            )
        } else {
            baseColorScheme
        }
    }

    val baseTextStyle = androidx.compose.material3.LocalTextStyle.current
    val textStyle = remember(baseTextStyle) {
        baseTextStyle.copy(
            lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph,
            textDirection = androidx.compose.ui.text.style.TextDirection.Content,
        )
    }

    CompositionLocalProvider(
        androidx.compose.material3.LocalTextStyle provides textStyle,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = Shapes,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
