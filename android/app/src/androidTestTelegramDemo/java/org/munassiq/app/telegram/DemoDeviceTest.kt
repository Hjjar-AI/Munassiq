package org.munassiq.app.telegram

import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.munassiq.app.R

@RunWith(AndroidJUnit4::class)
class DemoDeviceTest {
    @get:Rule val app = createAndroidComposeRule<TelegramActivity>()

    @Test
    fun offlineCatalogAndHandoff() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(PackageManager.PERMISSION_DENIED,
            context.packageManager.checkPermission(Manifest.permission.INTERNET, context.packageName))
        assertEquals("منسق (تجريبي)", context.applicationInfo.loadLabel(context.packageManager).toString())
        val configuration = app.activity.resources.configuration
        assertEquals("ar", configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL, configuration.layoutDirection)
        val title = "ورشة تصميم المبادرات المجتمعية"
        val catalog = hasScrollToIndexAction()
        app.waitUntil(15_000) {
            app.onAllNodes(catalog).fetchSemanticsNodes().isNotEmpty()
        }
        app.onNode(catalog).performScrollToNode(hasText(title))
        app.onNodeWithText(title).assertIsDisplayed()
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_badge)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_advance)).performScrollTo().performClick()
        app.waitUntil(10_000) {
            app.onAllNodesWithText(app.activity.getString(R.string.tg_demo_applied)).fetchSemanticsNodes().isNotEmpty()
        }
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_applied)).performScrollTo().assertIsDisplayed()

        app.onNodeWithContentDescription(app.activity.getString(R.string.back)).performClick()
        app.onNodeWithContentDescription(app.activity.getString(R.string.settings)).performClick()
        app.onNodeWithText("English").performScrollTo().performClick()
        app.waitUntil(10_000) { app.activity.resources.configuration.locales[0].language == "en" }
        app.onNodeWithText("Language").assertIsDisplayed()
        app.onNodeWithText("العربية").performScrollTo().performClick()
        app.waitUntil(10_000) { app.activity.resources.configuration.locales[0].language == "ar" }
        app.onNodeWithText("اللغة").assertIsDisplayed()
    }
}
