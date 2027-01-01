package org.munassiq.app.ui

import android.app.Activity
import android.os.Build
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.Font
import org.munassiq.app.R
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

internal val CatalogWidth = 640.dp
internal val CatalogGutter = 16.dp
internal val CatalogGap = 12.dp
private val CatalogDarkBackground = Color(0xFF202823)
private val CatalogLightBackground = Color(0xFFEAECE3)

internal enum class CatalogThemeMode(val preference: String, val label: Int) {
    SYSTEM("system", R.string.system),
    LIGHT("light", R.string.light),
    DARK("dark", R.string.dark),
    BLACK("black", R.string.theme_black);

    fun isDark(systemDark: Boolean) = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK, BLACK -> true
    }

    /** Read from the same factories that [MunassiqTheme] uses, so the splash can never disagree with the app. */
    fun background(systemDark: Boolean) = when {
        this == BLACK -> Color.Black
        isDark(systemDark) -> catalogDarkColors().background
        else -> catalogLightColors().background
    }

    companion object {
        fun fromPreference(preference: String?) = entries.firstOrNull { it.preference == preference } ?: SYSTEM
    }
}

/** Pure palette definitions, kept out of composition so tests and the splash can read them directly. */
internal fun catalogLightColors(): ColorScheme = lightColorScheme(
    primary=Color(0xFF216B56), onPrimary=Color.White,
    primaryContainer=Color(0xFFD5EDE1), onPrimaryContainer=Color(0xFF073C2D),
    secondary=Color(0xFF52665B), onSecondary=Color.White,
    secondaryContainer=Color(0xFFE7ECDD), onSecondaryContainer=Color(0xFF263D31),
    tertiary=Color(0xFF8A5100), onTertiary=Color.White,
    tertiaryContainer=Color(0xFFFFE9CC), onTertiaryContainer=Color(0xFF2E1800),
    background=CatalogLightBackground, onBackground=Color(0xFF1B2821),
    surface=Color(0xFFF8F7EF), onSurface=Color(0xFF1B2821),
    surfaceContainerLowest=Color(0xFFFAF8F1),surfaceContainerLow=Color(0xFFF3F4EC),
    surfaceContainer=Color(0xFFEDF0E6),surfaceContainerHigh=Color(0xFFE5EBE1),surfaceContainerHighest=Color(0xFFD8E2D6),
    surfaceDim=Color(0xFFD5E0D3),surfaceBright=Color(0xFFFAF8F1),
    surfaceVariant=Color(0xFFE5ECE3), onSurfaceVariant=Color(0xFF4A5D50),
    outline=Color(0xFF75857A), outlineVariant=Color(0xFFBFCBBF),
    inverseSurface=Color(0xFF2D3831), inverseOnSurface=Color(0xFFE0E7E1), inversePrimary=Color(0xFF9BD5C5)
)

internal fun catalogDarkColors(): ColorScheme = darkColorScheme(
    primary=Color(0xFF9BD5C5), onPrimary=Color(0xFF00382C),
    primaryContainer=Color(0xFF155142), onPrimaryContainer=Color(0xFFB7F1DF),
    secondary=Color(0xFFBACCC3), onSecondary=Color(0xFF263D34),
    secondaryContainer=Color(0xFF354D43), onSecondaryContainer=Color(0xFFD6E8DF),
    tertiary=Color(0xFFFFB95D), onTertiary=Color(0xFF492900),
    tertiaryContainer=Color(0xFF4F3300), onTertiaryContainer=Color(0xFFFFDDB8),
    background=CatalogDarkBackground, onBackground=Color(0xFFE0E7E1),
    surface=Color(0xFF2D3831), onSurface=Color(0xFFE0E7E1),
    surfaceContainerLowest=Color(0xFF19211C),surfaceContainerLow=Color(0xFF273129),
    surfaceContainer=Color(0xFF2C3830),surfaceContainerHigh=Color(0xFF354138),surfaceContainerHighest=Color(0xFF3D4A40),
    surfaceDim=CatalogDarkBackground,surfaceBright=Color(0xFF465449),
    surfaceVariant=Color(0xFF35443A), onSurfaceVariant=Color(0xFFBFCDC3),
    outline=Color(0xFF89998E), outlineVariant=Color(0xFF4E5D53),
    inverseSurface=Color(0xFFE0E7E1), inverseOnSurface=Color(0xFF2D3831), inversePrimary=Color(0xFF216B56)
)

internal fun catalogBlackColors(base: ColorScheme): ColorScheme = base.copy(
    background=Color.Black, surface=Color(0xFF171C19), surfaceDim=Color.Black,
    surfaceContainerLowest=Color.Black, surfaceContainerLow=Color(0xFF101511),
    surfaceContainer=Color(0xFF1A211C), surfaceContainerHigh=Color(0xFF232B25),
    surfaceContainerHighest=Color(0xFF2C362E), surfaceBright=Color(0xFF354238),
    surfaceVariant=Color(0xFF263329), outlineVariant=Color(0xFF3F4D44)
)

/** Container/content pairs for the tones that no Material color role carries. Fixed on purpose:
 *  Success keeps meaning "go" and Warning "careful" even when a dynamic wallpaper palette is active. */
internal class CatalogTones(
    val successContainer: Color, val successContent: Color,
    val warningContainer: Color, val warningContent: Color
)

private fun catalogLightTones() = CatalogTones(
    successContainer=Color(0xFFD8F4E0), successContent=Color(0xFF0C462C),
    warningContainer=Color(0xFFFFE9C0), warningContent=Color(0xFF4A2D00)
)

private fun catalogDarkTones() = CatalogTones(
    successContainer=Color(0xFF174E35), successContent=Color(0xFFB7F1CC),
    warningContainer=Color(0xFF503300), warningContent=Color(0xFFFFDDB0)
)

/** Fall back to the dark pairs only when a caller forgets the provider; both editions always wrap in [MunassiqTheme]. */
internal val LocalCatalogTones = compositionLocalOf { catalogDarkTones() }

/** Recurring radiants that sit between the [Shapes] roles. */
internal val CatalogPillShape = RoundedCornerShape(50)
internal val CatalogBannerShape = RoundedCornerShape(18.dp)

@Composable
internal fun CatalogArabicFont(): FontFamily = remember {
    FontFamily(Font(R.font.noto_sans_arabic_regular), Font(R.font.noto_sans_arabic_bold, FontWeight.Bold))
}

internal val LocalCatalogDark = compositionLocalOf { false }

/** Shared native tokens inspired by the user's local Material You/One UI examples. */
@Composable fun MunassiqTheme(
    dark: Boolean, dynamic: Boolean = false, font: FontFamily = FontFamily.SansSerif,
    compactEnglish: Boolean = false, arabic: Boolean = false, black: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = if (dark) catalogDarkColors() else catalogLightColors()
    val surfaces = if (black) catalogBlackColors(colors) else colors
    // Keep system-bar icon contrast in step with the app's own theme choice (not only the device's).
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val base=Typography()
    val sans=font
    val scheme = if (dynamic && Build.VERSION.SDK_INT >= 31) {
        val context = LocalContext.current
        val accents = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        surfaces.copy(
            primary=accents.primary, onPrimary=accents.onPrimary, primaryContainer=accents.primaryContainer,
            onPrimaryContainer=accents.onPrimaryContainer, surfaceTint=accents.surfaceTint,
            secondary=accents.secondary, onSecondary=accents.onSecondary, secondaryContainer=accents.secondaryContainer,
            onSecondaryContainer=accents.onSecondaryContainer,
            tertiary=accents.tertiary, onTertiary=accents.onTertiary, tertiaryContainer=accents.tertiaryContainer,
            onTertiaryContainer=accents.onTertiaryContainer, inversePrimary=accents.inversePrimary
        )
    } else surfaces
    CompositionLocalProvider(LocalCatalogDark provides dark, LocalCatalogTones provides if (dark) catalogDarkTones() else catalogLightTones()) {
        MaterialTheme(colorScheme=scheme,
            shapes=Shapes(extraSmall=RoundedCornerShape(12.dp),small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(20.dp),
                large=RoundedCornerShape(24.dp),extraLarge=RoundedCornerShape(28.dp)),
            typography=base.copy(
                headlineLarge=base.headlineLarge.copy(fontFamily=sans,fontWeight=FontWeight.Bold,lineHeight=44.sp),
                headlineMedium=base.headlineMedium.copy(fontFamily=sans,fontWeight=FontWeight.Bold,lineHeight=40.sp),
                headlineSmall=base.headlineSmall.copy(fontFamily=sans,fontWeight=FontWeight.Bold,lineHeight=36.sp),
                titleLarge=base.titleLarge.copy(fontFamily=sans,fontWeight=FontWeight.Bold,lineHeight=32.sp),
                titleMedium=base.titleMedium.copy(fontFamily=sans,fontWeight=FontWeight.SemiBold,lineHeight=28.sp),
                titleSmall=base.titleSmall.copy(fontFamily=sans,fontWeight=FontWeight.SemiBold,lineHeight=24.sp),
                bodyLarge=base.bodyLarge.copy(fontFamily=sans,lineHeight=if (compactEnglish) 24.sp else 28.sp),
                bodyMedium=base.bodyMedium.copy(fontFamily=sans,lineHeight=if (compactEnglish) 21.sp else 25.sp),
                bodySmall=base.bodySmall.copy(fontFamily=sans,fontSize=if (arabic) 13.sp else base.bodySmall.fontSize,lineHeight=if (compactEnglish) 18.sp else 20.sp),
                labelLarge=base.labelLarge.copy(fontFamily=sans,fontWeight=FontWeight.SemiBold,lineHeight=22.sp),
                labelMedium=base.labelMedium.copy(fontFamily=sans,fontWeight=FontWeight.Medium,lineHeight=20.sp),
                labelSmall=base.labelSmall.copy(fontFamily=sans,fontSize=if (arabic) 12.sp else base.labelSmall.fontSize,lineHeight=18.sp)
            ),content=content)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
