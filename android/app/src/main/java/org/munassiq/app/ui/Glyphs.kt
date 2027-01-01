package org.munassiq.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Every icon in both apps. One that has no drawing below does not compile.
 * [directional] icons point along the reading direction, so they mirror in right-to-left layouts.
 */
enum class Glyph(val directional: Boolean = false) {
    EVENTS, SERVICES, MAP, REGISTRATIONS, SETTINGS, BACK(true), FORWARD(true), BACKWARD(true), CHEVRON_DOWN, CLOSE,
    PLUS, MINUS, CHECK, SEARCH, CLOCK, SHARE, COPY, LINK, DOWNLOAD, EDIT, INFO, ALERT, USER, TAG, EYE,
    EYE_OFF, POLICIES, REQUESTS, DASHBOARD, FILTER, BELL, GLOBE, THEME, LOGOUT(true), TRASH, VERIFIED, MAIL,
    LOCK, PHONE, HEART, HEART_FILLED, STAR, FLAG
}

/** Decorative icon; the text beside it provides the accessible label. */
@Composable fun AppGlyph(glyph: Glyph, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val mirrored = glyph.directional && LocalLayoutDirection.current == LayoutDirection.Rtl
    Spacer(modifier.drawWithCache {
        // The stroke and the filled shapes depend only on the size, so build them once per cached draw.
        val unit = size.minDimension / 24f
        val stroke = Stroke(width = 1.8f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val heart = if (glyph == Glyph.HEART || glyph == Glyph.HEART_FILLED) heartPath(unit) else null
        val star = if (glyph == Glyph.STAR) starPath(unit) else null
        onDrawBehind {
            if (mirrored) withTransform({ scale(scaleX = -1f, scaleY = 1f) }) { drawGlyph(glyph, color, unit, stroke, heart, star) }
            else drawGlyph(glyph, color, unit, stroke, heart, star)
        }
    })
}

private fun DrawScope.drawGlyph(glyph: Glyph, color: Color, unit: Float, stroke: Stroke, heart: Path?, star: Path?) {
    val width = stroke.width
    fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
    fun line(x: Float, y: Float, x2: Float, y2: Float) = drawLine(color, point(x, y), point(x2, y2), width, StrokeCap.Round)
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
        drawRoundRect(color, point(x, y), Size(w * unit, h * unit), CornerRadius(r * unit), style = stroke)
    fun ring(x: Float, y: Float, r: Float) = drawCircle(color, r * unit, point(x, y), style = stroke)
    fun dot(x: Float, y: Float, r: Float = 1.3f) = drawCircle(color, r * unit, point(x, y))
    when (glyph) {
        Glyph.EVENTS -> {
            box(3f, 5f, 18f, 16f, 3f)
            line(3f, 10f, 21f, 10f); line(8f, 2f, 8f, 7f); line(16f, 2f, 16f, 7f)
            dot(8f, 15f, 1.5f); dot(15f, 15f, 1.5f)
        }
        Glyph.SERVICES -> {
            box(4f, 4f, 16f, 17f, 2f)
            line(9f, 10f, 15f, 10f); line(12f, 7f, 12f, 13f); line(10f, 21f, 10f, 17f); line(14f, 17f, 14f, 21f)
        }
        Glyph.MAP -> {
            ring(12f, 9f, 6f); ring(12f, 9f, 2f)
            line(7f, 13f, 12f, 22f); line(17f, 13f, 12f, 22f)
        }
        Glyph.REGISTRATIONS -> {
            box(2.5f, 6f, 19f, 12f, 3f)
            for (y in listOf(9f, 12f, 15f)) dot(15.5f, y, .9f)
            line(6f, 12f, 8f, 14f); line(8f, 14f, 11.5f, 10f)
        }
        Glyph.SETTINGS -> {
            for (y in listOf(6f, 12f, 18f)) line(3f, y, 21f, y)
            dot(8f, 6f, 2.3f); dot(16f, 12f, 2.3f); dot(10f, 18f, 2.3f)
        }
        Glyph.BACK -> { line(20f, 12f, 5f, 12f); line(11f, 6f, 5f, 12f); line(11f, 18f, 5f, 12f) }
        Glyph.FORWARD -> { line(9f, 5f, 16f, 12f); line(16f, 12f, 9f, 19f) }
        Glyph.BACKWARD -> { line(15f, 5f, 8f, 12f); line(8f, 12f, 15f, 19f) }
        Glyph.CHEVRON_DOWN -> { line(6f, 9f, 12f, 15f); line(12f, 15f, 18f, 9f) }
        Glyph.CLOSE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Glyph.PLUS -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Glyph.MINUS -> line(5f, 12f, 19f, 12f)
        Glyph.CHECK -> { line(5f, 12.5f, 10f, 17.5f); line(10f, 17.5f, 19f, 7f) }
        Glyph.SEARCH -> { ring(10.5f, 10.5f, 6.5f); line(15.5f, 15.5f, 20.5f, 20.5f) }
        Glyph.CLOCK -> { ring(12f, 12f, 9f); line(12f, 7f, 12f, 12f); line(12f, 12f, 15.5f, 14f) }
        Glyph.SHARE -> {
            ring(18f, 5f, 2.5f); ring(6f, 12f, 2.5f); ring(18f, 19f, 2.5f)
            line(8.2f, 10.8f, 15.8f, 6.2f); line(8.2f, 13.2f, 15.8f, 17.8f)
        }
        Glyph.COPY -> { box(8f, 8f, 12f, 12f, 2f); box(4f, 4f, 12f, 12f, 2f) }
        Glyph.LINK -> { box(2.5f, 9f, 11f, 6f, 3f); box(10.5f, 9f, 11f, 6f, 3f) }
        Glyph.DOWNLOAD -> { line(12f, 4f, 12f, 15f); line(7f, 10f, 12f, 15f); line(17f, 10f, 12f, 15f); line(5f, 20f, 19f, 20f) }
        Glyph.EDIT -> {
            line(4f, 20f, 8.5f, 19f); line(8.5f, 19f, 19.5f, 8f); line(19.5f, 8f, 16f, 4.5f)
            line(16f, 4.5f, 5f, 15.5f); line(5f, 15.5f, 4f, 20f)
        }
        Glyph.INFO -> { ring(12f, 12f, 9f); line(12f, 11f, 12f, 17f); dot(12f, 7.5f) }
        Glyph.ALERT -> {
            line(12f, 3.5f, 21.5f, 20f); line(21.5f, 20f, 2.5f, 20f); line(2.5f, 20f, 12f, 3.5f)
            line(12f, 9.5f, 12f, 14f); dot(12f, 17f)
        }
        Glyph.USER -> {
            ring(12f, 8f, 4f)
            drawArc(color, 180f, 180f, false, point(4f, 14f), Size(16f * unit, 16f * unit), style = stroke)
        }
        Glyph.TAG -> {
            line(3f, 4f, 12f, 4f); line(12f, 4f, 21f, 13f); line(21f, 13f, 13f, 21f)
            line(13f, 21f, 3f, 12f); line(3f, 12f, 3f, 4f); ring(8f, 8.5f, 1.4f)
        }
        Glyph.EYE, Glyph.EYE_OFF -> {
            drawOval(color, point(2f, 6f), Size(20f * unit, 12f * unit), style = stroke)
            ring(12f, 12f, 3f)
            if (glyph == Glyph.EYE_OFF) line(3f, 3f, 21f, 21f)
        }
        Glyph.POLICIES -> {
            box(5f, 3f, 14f, 18f, 2f)
            line(8f, 8f, 16f, 8f); line(8f, 12f, 16f, 12f); line(8f, 16f, 13f, 16f)
        }
        Glyph.REQUESTS -> {
            box(4f, 5f, 16f, 16f, 2f); box(9f, 2f, 6f, 5f, 1f)
            line(8f, 12f, 11f, 15f); line(11f, 15f, 16f, 10f)
        }
        Glyph.DASHBOARD -> {
            box(3f, 3f, 7f, 7f, 1f); box(14f, 3f, 7f, 7f, 1f)
            box(3f, 14f, 7f, 7f, 1f); box(14f, 14f, 7f, 7f, 1f)
        }
        Glyph.FILTER -> { line(4f, 7f, 20f, 7f); line(7f, 12f, 17f, 12f); line(10f, 17f, 14f, 17f) }
        Glyph.BELL -> {
            drawArc(color, 180f, 180f, false, point(6f, 5f), Size(12f * unit, 12f * unit), style = stroke)
            line(6f, 11f, 6f, 17f); line(18f, 11f, 18f, 17f); line(4f, 17f, 20f, 17f); dot(12f, 20.5f)
        }
        Glyph.GLOBE -> {
            ring(12f, 12f, 9f); line(3f, 12f, 21f, 12f)
            drawOval(color, point(8f, 3f), Size(8f * unit, 18f * unit), style = stroke)
        }
        Glyph.THEME -> {
            ring(12f, 12f, 4f)
            for (i in 0 until 8) {
                val angle = i * PI / 4
                line(12f + (7f * cos(angle)).toFloat(), 12f + (7f * sin(angle)).toFloat(),
                    12f + (10f * cos(angle)).toFloat(), 12f + (10f * sin(angle)).toFloat())
            }
        }
        Glyph.LOGOUT -> {
            line(10f, 4f, 5f, 4f); line(5f, 4f, 5f, 20f); line(5f, 20f, 10f, 20f)
            line(9f, 12f, 20f, 12f); line(16f, 8f, 20f, 12f); line(16f, 16f, 20f, 12f)
        }
        Glyph.TRASH -> {
            line(4f, 7f, 20f, 7f); box(6f, 7f, 12f, 14f, 2f)
            line(10f, 11f, 10f, 17f); line(14f, 11f, 14f, 17f); line(9f, 4f, 15f, 4f)
        }
        Glyph.VERIFIED -> { ring(12f, 12f, 9f); line(8f, 12.5f, 11f, 15.5f); line(11f, 15.5f, 16f, 9f) }
        Glyph.MAIL -> { box(3f, 5f, 18f, 14f, 2f); line(3.5f, 6.5f, 12f, 13f); line(12f, 13f, 20.5f, 6.5f) }
        Glyph.LOCK -> {
            box(5f, 11f, 14f, 10f, 2f)
            drawArc(color, 180f, 180f, false, point(8f, 4f), Size(8f * unit, 14f * unit), style = stroke)
            dot(12f, 16f, 1.4f)
        }
        Glyph.PHONE -> { box(7f, 2f, 10f, 20f, 2.5f); line(10.5f, 18.5f, 13.5f, 18.5f) }
        Glyph.HEART, Glyph.HEART_FILLED -> heart?.let {
            if (glyph == Glyph.HEART_FILLED) drawPath(it, color) else drawPath(it, color, style = stroke)
        }
        Glyph.STAR -> star?.let { drawPath(it, color, style = stroke) }
        Glyph.FLAG -> {
            line(6f, 3f, 6f, 21f); line(6f, 4f, 18f, 4f); line(18f, 4f, 15f, 8.5f)
            line(15f, 8.5f, 18f, 13f); line(18f, 13f, 6f, 13f)
        }
    }
}

private fun heartPath(unit: Float): Path = Path().apply {
    moveTo(12f * unit, 21f * unit)
    cubicTo(10f * unit, 19f * unit, 3f * unit, 14f * unit, 3f * unit, 8.5f * unit)
    cubicTo(3f * unit, 4f * unit, 8.5f * unit, 3f * unit, 12f * unit, 7f * unit)
    cubicTo(15.5f * unit, 3f * unit, 21f * unit, 4f * unit, 21f * unit, 8.5f * unit)
    cubicTo(21f * unit, 14f * unit, 14f * unit, 19f * unit, 12f * unit, 21f * unit)
    close()
}

private fun starPath(unit: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) 9f else 4f
        val angle = -PI / 2 + i * PI / 5
        val x = (12f + (radius * cos(angle)).toFloat()) * unit
        val y = (12.5f + (radius * sin(angle)).toFloat()) * unit
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
