package org.munassiq.app.ui

import android.app.Activity
import android.os.Build
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.Font
import org.munassiq.app.R
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val CatalogWidth = 640.dp
internal val CatalogGutter = 16.dp
internal val CatalogGap = 12.dp
private val CatalogDarkBackground = Color(0xFF1D2621)
private val CatalogLightBackground = Color(0xFFE4EBE4)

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

    fun background(systemDark: Boolean) = when {
        this == BLACK -> Color.Black
        isDark(systemDark) -> CatalogDarkBackground
        else -> CatalogLightBackground
    }

    companion object {
        fun fromPreference(preference: String?) = entries.firstOrNull { it.preference == preference } ?: SYSTEM
    }
}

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
    val colors = if (dark) darkColorScheme(
        primary=Color(0xFF9BD5C5), onPrimary=Color(0xFF00382C),
        primaryContainer=Color(0xFF155142), onPrimaryContainer=Color(0xFFB7F1DF),
        secondary=Color(0xFFBACCC3), onSecondary=Color(0xFF263D34),
        secondaryContainer=Color(0xFF354D43), onSecondaryContainer=Color(0xFFD6E8DF),
        tertiary=Color(0xFFFFB95D), onTertiary=Color(0xFF492900),
        tertiaryContainer=Color(0xFF4F3300), onTertiaryContainer=Color(0xFFFFDDB8),
        background=CatalogDarkBackground, onBackground=Color(0xFFE0E7E1),
        surface=Color(0xFF2A352F), onSurface=Color(0xFFE0E7E1),
        surfaceContainerLowest=Color(0xFF19211C),surfaceContainerLow=Color(0xFF242E28),
        surfaceContainer=Color(0xFF2C3830),surfaceContainerHigh=Color(0xFF354138),surfaceContainerHighest=Color(0xFF3D4A40),
        surfaceDim=CatalogDarkBackground,surfaceBright=Color(0xFF465449),
        surfaceVariant=Color(0xFF35443A), onSurfaceVariant=Color(0xFFBFCDC3),
        outline=Color(0xFF89998E), outlineVariant=Color(0xFF4E5D53)
    ) else lightColorScheme(
        primary=Color(0xFF216B56), onPrimary=Color.White,
        primaryContainer=Color(0xFFD5EDE1), onPrimaryContainer=Color(0xFF073C2D),
        secondary=Color(0xFF52665B), onSecondary=Color.White,
        secondaryContainer=Color(0xFFE0EADF), onSecondaryContainer=Color(0xFF263D31),
        tertiary=Color(0xFF8A5100), onTertiary=Color.White,
        tertiaryContainer=Color(0xFFFFE9CC), onTertiaryContainer=Color(0xFF2E1800),
        background=CatalogLightBackground, onBackground=Color(0xFF1B2821),
        surface=Color(0xFFF4F6F0), onSurface=Color(0xFF1B2821),
        surfaceContainerLowest=Color(0xFFF6F7F2),surfaceContainerLow=Color(0xFFEFF3EC),
        surfaceContainer=Color(0xFFE9EFE7),surfaceContainerHigh=Color(0xFFE1E9DF),surfaceContainerHighest=Color(0xFFD8E2D6),
        surfaceDim=Color(0xFFD5E0D3),surfaceBright=Color(0xFFF6F7F2),
        surfaceVariant=Color(0xFFE5ECE3), onSurfaceVariant=Color(0xFF4A5D50),
        outline=Color(0xFF75857A), outlineVariant=Color(0xFFBFCBBF)
    )
    val surfaces = if (black) colors.copy(
        background=Color.Black, surface=Color(0xFF171C19), surfaceDim=Color.Black,
        surfaceContainerLowest=Color.Black, surfaceContainerLow=Color(0xFF101511),
        surfaceContainer=Color(0xFF1A211C), surfaceContainerHigh=Color(0xFF232B25),
        surfaceContainerHighest=Color(0xFF2C362E), surfaceBright=Color(0xFF354238),
        surfaceVariant=Color(0xFF263329), outlineVariant=Color(0xFF3F4D44)
    ) else colors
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
            onTertiaryContainer=accents.onTertiaryContainer
        )
    } else surfaces
    CompositionLocalProvider(LocalCatalogDark provides dark) {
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

/** Glyphs that point along the reading direction and therefore mirror in right-to-left layouts. */
private val directionalGlyphs = setOf("back", "forward", "backward", "logout")

/** Decorative vector-like glyphs; neighboring text provides accessible labels. */
@Composable fun AppGlyph(kind:String, modifier:Modifier=Modifier.size(24.dp), color:Color=LocalContentColor.current) {
    val mirrored = kind in directionalGlyphs && LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier) {
        if (mirrored) withTransform({ scale(scaleX = -1f, scaleY = 1f) }) { drawGlyph(kind, color) }
        else drawGlyph(kind, color)
    }
}

private fun DrawScope.drawGlyph(kind: String, color: Color) {
    val unit = size.minDimension / 24f
    val width = 1.8f * unit
    val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
    fun line(x: Float, y: Float, x2: Float, y2: Float) = drawLine(color, point(x, y), point(x2, y2), width, StrokeCap.Round)
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
        drawRoundRect(color, point(x, y), Size(w * unit, h * unit), CornerRadius(r * unit), style = stroke)
    fun ring(x: Float, y: Float, r: Float) = drawCircle(color, r * unit, point(x, y), style = stroke)
    fun dot(x: Float, y: Float, r: Float = 1.3f) = drawCircle(color, r * unit, point(x, y))
    when (kind) {
        "events" -> {
            box(3f, 5f, 18f, 16f, 3f)
            line(3f, 10f, 21f, 10f); line(8f, 2f, 8f, 7f); line(16f, 2f, 16f, 7f)
            dot(8f, 15f, 1.5f); dot(15f, 15f, 1.5f)
        }
        "services" -> {
            box(4f, 4f, 16f, 17f, 2f)
            line(9f, 10f, 15f, 10f); line(12f, 7f, 12f, 13f); line(10f, 21f, 10f, 17f); line(14f, 17f, 14f, 21f)
        }
        "map" -> {
            ring(12f, 9f, 6f); ring(12f, 9f, 2f)
            line(7f, 13f, 12f, 22f); line(17f, 13f, 12f, 22f)
        }
        "settings" -> {
            for (y in listOf(6f, 12f, 18f)) line(3f, y, 21f, y)
            dot(8f, 6f, 2.3f); dot(16f, 12f, 2.3f); dot(10f, 18f, 2.3f)
        }
        "back" -> { line(20f, 12f, 5f, 12f); line(11f, 6f, 5f, 12f); line(11f, 18f, 5f, 12f) }
        "forward" -> { line(9f, 5f, 16f, 12f); line(16f, 12f, 9f, 19f) }
        "backward" -> { line(15f, 5f, 8f, 12f); line(8f, 12f, 15f, 19f) }
        "chevron_down" -> { line(6f, 9f, 12f, 15f); line(12f, 15f, 18f, 9f) }
        "close" -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        "refresh" -> {
            drawArc(color, 42f, 290f, false, point(5f, 5f), Size(14f * unit, 14f * unit), style = stroke)
            line(19f, 4f, 19f, 10f); line(13f, 10f, 19f, 10f)
        }
        "minus" -> line(5f, 12f, 19f, 12f)
        "check" -> { line(5f, 12.5f, 10f, 17.5f); line(10f, 17.5f, 19f, 7f) }
        "search" -> { ring(10.5f, 10.5f, 6.5f); line(15.5f, 15.5f, 20.5f, 20.5f) }
        "clock" -> { ring(12f, 12f, 9f); line(12f, 7f, 12f, 12f); line(12f, 12f, 15.5f, 14f) }
        "share" -> {
            ring(18f, 5f, 2.5f); ring(6f, 12f, 2.5f); ring(18f, 19f, 2.5f)
            line(8.2f, 10.8f, 15.8f, 6.2f); line(8.2f, 13.2f, 15.8f, 17.8f)
        }
        "copy" -> { box(8f, 8f, 12f, 12f, 2f); box(4f, 4f, 12f, 12f, 2f) }
        "link" -> { box(2.5f, 9f, 11f, 6f, 3f); box(10.5f, 9f, 11f, 6f, 3f) }
        "download" -> { line(12f, 4f, 12f, 15f); line(7f, 10f, 12f, 15f); line(17f, 10f, 12f, 15f); line(5f, 20f, 19f, 20f) }
        "edit" -> {
            line(4f, 20f, 8.5f, 19f); line(8.5f, 19f, 19.5f, 8f); line(19.5f, 8f, 16f, 4.5f)
            line(16f, 4.5f, 5f, 15.5f); line(5f, 15.5f, 4f, 20f)
        }
        "info" -> { ring(12f, 12f, 9f); line(12f, 11f, 12f, 17f); dot(12f, 7.5f) }
        "alert" -> {
            line(12f, 3.5f, 21.5f, 20f); line(21.5f, 20f, 2.5f, 20f); line(2.5f, 20f, 12f, 3.5f)
            line(12f, 9.5f, 12f, 14f); dot(12f, 17f)
        }
        "user", "profile" -> {
            ring(12f, 8f, 4f)
            drawArc(color, 180f, 180f, false, point(4f, 14f), Size(16f * unit, 16f * unit), style = stroke)
        }
        "tag" -> {
            line(3f, 4f, 12f, 4f); line(12f, 4f, 21f, 13f); line(21f, 13f, 13f, 21f)
            line(13f, 21f, 3f, 12f); line(3f, 12f, 3f, 4f); ring(8f, 8.5f, 1.4f)
        }
        "eye", "eye_off" -> {
            drawOval(color, point(2f, 6f), Size(20f * unit, 12f * unit), style = stroke)
            ring(12f, 12f, 3f)
            if (kind == "eye_off") line(3f, 3f, 21f, 21f)
        }
        "policies" -> {
            box(5f, 3f, 14f, 18f, 2f)
            line(8f, 8f, 16f, 8f); line(8f, 12f, 16f, 12f); line(8f, 16f, 13f, 16f)
        }
        "requests" -> {
            box(4f, 5f, 16f, 16f, 2f); box(9f, 2f, 6f, 5f, 1f)
            line(8f, 12f, 11f, 15f); line(11f, 15f, 16f, 10f)
        }
        "dashboard" -> {
            box(3f, 3f, 7f, 7f, 1f); box(14f, 3f, 7f, 7f, 1f)
            box(3f, 14f, 7f, 7f, 1f); box(14f, 14f, 7f, 7f, 1f)
        }
        "filter" -> { line(4f, 7f, 20f, 7f); line(7f, 12f, 17f, 12f); line(10f, 17f, 14f, 17f) }
        "bell" -> {
            drawArc(color, 180f, 180f, false, point(6f, 5f), Size(12f * unit, 12f * unit), style = stroke)
            line(6f, 11f, 6f, 17f); line(18f, 11f, 18f, 17f); line(4f, 17f, 20f, 17f); dot(12f, 20.5f)
        }
        "globe" -> {
            ring(12f, 12f, 9f); line(3f, 12f, 21f, 12f)
            drawOval(color, point(8f, 3f), Size(8f * unit, 18f * unit), style = stroke)
        }
        "theme" -> {
            ring(12f, 12f, 4f)
            for (i in 0 until 8) {
                val angle = i * PI / 4
                line(12f + (7f * cos(angle)).toFloat(), 12f + (7f * sin(angle)).toFloat(),
                    12f + (10f * cos(angle)).toFloat(), 12f + (10f * sin(angle)).toFloat())
            }
        }
        "logout" -> {
            line(10f, 4f, 5f, 4f); line(5f, 4f, 5f, 20f); line(5f, 20f, 10f, 20f)
            line(9f, 12f, 20f, 12f); line(16f, 8f, 20f, 12f); line(16f, 16f, 20f, 12f)
        }
        "trash" -> {
            line(4f, 7f, 20f, 7f); box(6f, 7f, 12f, 14f, 2f)
            line(10f, 11f, 10f, 17f); line(14f, 11f, 14f, 17f); line(9f, 4f, 15f, 4f)
        }
        "verified" -> { ring(12f, 12f, 9f); line(8f, 12.5f, 11f, 15.5f); line(11f, 15.5f, 16f, 9f) }
        "photo" -> {
            box(3f, 5f, 18f, 14f, 3f); dot(9f, 10f, 1.8f)
            line(4f, 18f, 9.5f, 13.5f); line(9.5f, 13.5f, 13f, 17f); line(13f, 17f, 15.5f, 14.5f); line(15.5f, 14.5f, 20f, 18.5f)
        }
        "mail" -> { box(3f, 5f, 18f, 14f, 2f); line(3.5f, 6.5f, 12f, 13f); line(12f, 13f, 20.5f, 6.5f) }
        "lock" -> {
            box(5f, 11f, 14f, 10f, 2f)
            drawArc(color, 180f, 180f, false, point(8f, 4f), Size(8f * unit, 14f * unit), style = stroke)
            dot(12f, 16f, 1.4f)
        }
        "phone" -> { box(7f, 2f, 10f, 20f, 2.5f); line(10.5f, 18.5f, 13.5f, 18.5f) }
        "heart", "heart_filled" -> {
            val path = Path().apply {
                moveTo(12f * unit, 21f * unit)
                cubicTo(10f * unit, 19f * unit, 3f * unit, 14f * unit, 3f * unit, 8.5f * unit)
                cubicTo(3f * unit, 4f * unit, 8.5f * unit, 3f * unit, 12f * unit, 7f * unit)
                cubicTo(15.5f * unit, 3f * unit, 21f * unit, 4f * unit, 21f * unit, 8.5f * unit)
                cubicTo(21f * unit, 14f * unit, 14f * unit, 19f * unit, 12f * unit, 21f * unit)
                close()
            }
            if (kind == "heart_filled") drawPath(path, color) else drawPath(path, color, style = stroke)
        }
        "star" -> {
            val path = Path()
            for (i in 0 until 10) {
                val radius = if (i % 2 == 0) 9f else 4f
                val angle = -PI / 2 + i * PI / 5
                val x = (12f + (radius * cos(angle)).toFloat()) * unit
                val y = (12.5f + (radius * sin(angle)).toFloat()) * unit
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, color, style = stroke)
        }
        else -> {
            box(5f, 3f, 14f, 19f, 3f)
            line(9f, 9f, 15f, 9f); line(9f, 13f, 15f, 13f); line(9f, 17f, 13f, 17f)
        }
    }
}

@Composable fun BrowseIntro(
    kind:String,
    title:String=label(if(kind=="events")"discover_events" else "discover_services"),
    body:String=label(if(kind=="events")"events_intro" else "services_intro")
) {
    Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer),shape=RoundedCornerShape(28.dp)) {
        Row(Modifier.fillMaxWidth().padding(22.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
            Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surface.copy(alpha=.65f)) {
                AppGlyph(kind,Modifier.padding(14.dp).size(30.dp), MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(title,style=MaterialTheme.typography.titleLarge,
                    color=MaterialTheme.colorScheme.onPrimaryContainer)
                Text(body,style=MaterialTheme.typography.bodyMedium,
                    color=MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
