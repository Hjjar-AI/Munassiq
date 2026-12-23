package org.munassiq.app.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.provider.Settings
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CompletableDeferred
import org.munassiq.app.R
import kotlin.math.min

internal const val startupDurationMillis = 2_200L

/** The intro plays once. Later starts, including from a notification or a link, go straight to the content. */
internal fun Activity.isFirstLaunch(): Boolean {
    val display = getSharedPreferences("display", Context.MODE_PRIVATE)
    if (display.getBoolean("intro_seen", false)) return false
    display.edit().putBoolean("intro_seen", true).apply()
    return intent.data == null
}

internal fun Activity.showMunassiqStartup(systemSplash: SplashScreen, playIntro: Boolean): MunassiqStartupView? {
    val mode = CatalogThemeMode.fromPreference(getSharedPreferences("display", Context.MODE_PRIVATE).getString("theme", null))
    val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val dark = mode.isDark(night)
    val background = mode.background(night).toArgb()
    window.setBackgroundDrawable(ColorDrawable(background))
    fun applySystemBarAppearance() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    applySystemBarAppearance()
    systemSplash.setOnExitAnimationListener {
        it.remove()
        // The platform can restore theme defaults when handing control back to the app window.
        window.decorView.post { applySystemBarAppearance() }
    }
    return if (playIntro) {
        MunassiqStartupView(this, background, dark).also { setContentView(it) }
    } else null
}

internal class MunassiqStartupView(context: Context, private val background: Int, dark: Boolean) : View(context) {
    // Present so the view is safe to inflate from XML; the app only creates it in code.
    constructor(context: Context, attrs: AttributeSet?) : this(context, Color.TRANSPARENT, false)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : this(context, Color.TRANSPARENT, false)
    private val finalIcon = bitmap(R.drawable.munassiq_splash_complete)
    private val letters = bitmap(R.drawable.munassiq_splash_letters)
    private val pin = bitmap(if (dark) R.drawable.munassiq_splash_pin_on_dark else R.drawable.munassiq_splash_pin)
    private val mic = bitmap(R.drawable.munassiq_splash_mic)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private val completed = CompletableDeferred<Unit>()
    private val animate = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    private var start: Long? = null
    private var completionPosted = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    suspend fun awaitAnimation() = completed.await()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(background)
        val now = SystemClock.uptimeMillis()
        val elapsed = if (animate) now - (start ?: now.also { start = it }) else startupDurationMillis
        val iconSize = min(min(width * 0.63f, height * 0.48f), 176 * resources.displayMetrics.density)
        val unit = iconSize / 192f
        val centreX = width / 2f
        val centreY = height / 2f
        val glide = ease(elapsed, 1_000, 1_810)
        val lettering = ease(elapsed, 1_050, 1_740)
        val settled = ease(elapsed, 1_810, 1_950)
        if (settled < 1f) {
            drawLayer(canvas, letters, centreX, centreY, iconSize, iconSize, lettering)
            drawLayer(canvas, pin,
                centreX + interpolate(-63f, -53.5f, glide) * unit,
                centreY + 6f * unit,
                27f * unit * interpolate(2.85f, 1f, glide),
                32f * unit * interpolate(2.85f, 1f, glide), 1f)
            drawLayer(canvas, mic,
                centreX + interpolate(60f, 32f, glide) * unit,
                centreY + interpolate(2f, -18.5f, glide) * unit,
                38f * unit * interpolate(2.06f, 1f, glide),
                61f * unit * interpolate(2.06f, 1f, glide), 1f)
        }
        if (settled > 0f) drawLayer(canvas, finalIcon, centreX, centreY, iconSize, iconSize, settled)
        if (elapsed < startupDurationMillis) {
            postInvalidateOnAnimation()
        } else if (!completionPosted) {
            completionPosted = true
            post { completed.complete(Unit) }
        }
    }

    private fun bitmap(resource: Int): Bitmap =
        BitmapFactory.decodeResource(resources, resource, BitmapFactory.Options().apply { inScaled = false })

    private fun drawLayer(canvas: Canvas, image: Bitmap, x: Float, y: Float, width: Float, height: Float, opacity: Float) {
        if (opacity <= 0f) return
        paint.alpha = (opacity * 255).toInt()
        bounds.set(x - width / 2, y - height / 2, x + width / 2, y + height / 2)
        canvas.drawBitmap(image, null, bounds, paint)
    }
}

private fun ease(elapsed: Long, from: Long, until: Long): Float {
    val progress = ((elapsed - from).toFloat() / (until - from)).coerceIn(0f, 1f)
    return progress * progress * (3f - 2f * progress)
}

private fun interpolate(from: Float, to: Float, progress: Float): Float = from + (to - from) * progress
