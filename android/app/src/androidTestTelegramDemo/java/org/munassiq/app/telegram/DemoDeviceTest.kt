package org.munassiq.app.telegram

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        app.waitUntil(15_000) {
            app.onAllNodesWithText("Community Design Workshop").fetchSemanticsNodes().isNotEmpty()
        }
        app.onNodeWithText("Community Design Workshop").assertIsDisplayed()
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_controls)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_advance)).performClick()
        app.waitUntil(10_000) {
            app.onAllNodesWithText(app.activity.getString(R.string.tg_demo_applied)).fetchSemanticsNodes().isNotEmpty()
        }
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_applied)).assertIsDisplayed()
    }
}
