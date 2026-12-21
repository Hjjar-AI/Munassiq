package org.munassiq.app.telegram

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import org.junit.Test
import org.junit.runner.RunWith
import org.munassiq.app.R

@RunWith(AndroidJUnit4::class)
class DemoDeviceTest {
    private val app = createAndroidComposeRule<TelegramActivity>()
    private val catalog = hasScrollToIndexAction()

    // Each UI case gets its own fictional starting state before ActivityScenario launches.
    // The cold-start case lets the activity create the catalog from scratch.
    private val fixture = TestRule { test, description ->
        object : Statement() {
            override fun evaluate() {
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                check(context.packageName == "org.munassiq.app.telegram.demo")
                runBlocking {
                    telegramOperationLock.withLock {
                        resetTelegramLocalData(context)
                        val display = context.getSharedPreferences("display", Context.MODE_PRIVATE).edit().clear()
                        if (description.methodName == "offlineCatalogAndHandoff") display.putString("theme", "black")
                        check(display.commit())
                        TelegramPreferences(context).archiveVisible = false
                        if (description.methodName != "offlineCatalogAndHandoff") {
                            val seeded = createTelegramMode(context).session.state
                            check(seeded.published != null && seeded.connection != null)
                        }
                    }
                }
                test.evaluate()
            }
        }
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(fixture).around(app)

    @Test
    fun offlineCatalogAndHandoff() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(PackageManager.PERMISSION_DENIED,
            context.packageManager.checkPermission(Manifest.permission.INTERNET, context.packageName))
        assertEquals("منسق (تجريبي)", context.applicationInfo.loadLabel(context.packageManager).toString())
        val configuration = app.activity.resources.configuration
        assertEquals("ar", configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL, configuration.layoutDirection)
        val title = string(R.string.demo_workshop_title)
        waitForCatalog()
        val window = app.activity.window
        app.runOnIdle {
            assertFalse(WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars)
        }
        app.onNode(catalog).performScrollToNode(hasText(title))
        app.onNodeWithText(title).assertIsDisplayed()
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_badge)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_advance)).performScrollTo().performClick()
        app.waitUntil(10_000) {
            app.onAllNodesWithText(app.activity.getString(R.string.tg_demo_applied)).fetchSemanticsNodes().isNotEmpty()
        }
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_applied)).assertIsDisplayed()

        app.onNodeWithContentDescription(app.activity.getString(R.string.back)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.you_tab)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.settings)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.tg_settings_appearance)).performClick()
        app.onNodeWithText("English").performScrollTo().performClick()
        app.awaitText("Language")
        assertEquals("en", app.activity.resources.configuration.locales[0].language)
        app.onNodeWithText("Language").assertIsDisplayed()
        app.onNodeWithText("العربية").performScrollTo().performClick()
        app.awaitText("اللغة")
        assertEquals("ar", app.activity.resources.configuration.locales[0].language)
        app.onNodeWithText("اللغة").assertIsDisplayed()
        app.onNodeWithText(string(R.string.theme_black)).performScrollTo().performClick()
        assertEquals("black", context.getSharedPreferences("display", Context.MODE_PRIVATE).getString("theme", null))
    }

    @Test
    fun catalogStateSurvivesNavigationAndTabs() {
        val title = string(R.string.demo_workshop_title)
        val query = "الاكتئاب"
        waitForCatalog()
        val search = app.onNode(hasSetTextAction())
        search.performTextInput(query)
        search.performImeAction()
        app.onNode(catalog).performScrollToNode(hasText(title))
        app.onNodeWithText(title).performClick()
        app.onNodeWithContentDescription(app.activity.getString(R.string.back)).performClick()
        app.onNode(catalog).performScrollToNode(hasSetTextAction())
        app.onNode(hasSetTextAction()).assertTextContains(query)

        app.onNodeWithText(app.activity.getString(R.string.services)).performClick()
        search.performTextInput("عيادة")
        search.performImeAction()
        app.onNodeWithText(app.activity.getString(R.string.events)).performClick()
        app.onNode(hasSetTextAction()).assertTextContains(query)
        app.onNodeWithText(app.activity.getString(R.string.services)).performClick()
        app.onNode(hasSetTextAction()).assertTextContains("عيادة")
    }

    @Test
    fun mapFilterHidesUnmappedEventsAndClearingRestoresThem() {
        val withMap = string(R.string.demo_workshop_title)
        val withoutMap = string(R.string.demo_meetup_title)
        waitForCatalog()
        app.onNodeWithText(string(R.string.tg_filters)).performClick()
        app.onNodeWithText(string(R.string.tg_has_map)).performClick()
        app.onNodeWithText(string(R.string.close)).performClick()
        app.onNode(catalog).performScrollToNode(hasText(withMap))
        app.onNodeWithText(withMap).assertIsDisplayed()
        app.onNodeWithText(withoutMap).assertDoesNotExist()
        app.onNode(catalog).performScrollToNode(hasText(string(R.string.tg_clear_filters)))
        app.onNodeWithText(string(R.string.tg_clear_filters)).performClick()
        app.onNode(catalog).performScrollToNode(hasText(withoutMap))
        app.onNodeWithText(withoutMap).assertIsDisplayed()
    }

    @Test
    fun savedListingOpensFromYouAndCanBeRemoved() {
        val title = string(R.string.demo_workshop_title)
        waitForCatalog()
        if (Build.VERSION.SDK_INT >= 33) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        app.onNodeWithText(string(R.string.you_tab)).performClick()
        app.onNodeWithText(string(R.string.settings)).performClick()
        app.onNodeWithText(string(R.string.tg_settings_notifications)).performScrollTo().performClick()
        app.onNodeWithText(string(R.string.tg_favorite_reminder)).performScrollTo().performClick()
        val oneHour = string(R.string.tg_one_hour_before)
        app.onNodeWithText(oneHour).performClick()
        back()
        back()
        app.onNodeWithText(string(R.string.events)).performClick()
        app.onNode(catalog).performScrollToNode(hasText(title))
        val bookmark = string(R.string.tg_bookmark)
        val remove = string(R.string.tg_remove_bookmark)
        val unsavedCard = hasContentDescription(bookmark) and hasAnyAncestor(hasText(title))
        val savedCard = hasContentDescription(remove) and hasAnyAncestor(hasText(title))
        app.onNode(unsavedCard).assertIsOff().performClick()
        app.waitUntil(10_000) { app.onAllNodes(savedCard).fetchSemanticsNodes().isNotEmpty() }
        app.onNode(savedCard).assertIsOn()
        app.onNodeWithText(string(R.string.you_tab)).performClick()
        app.onNodeWithText(string(R.string.tg_saved)).performClick()
        app.onNodeWithText("5 يناير 2026", substring = true).performScrollTo()
            .assertIsDisplayed().assertTextContains("إلى", substring = true)
        app.onNodeWithText(title).performScrollTo().performClick()
        app.onNode(hasText(string(R.string.tg_event_reminder)) and hasText(oneHour))
            .performScrollTo().assertIsDisplayed()
        app.onNodeWithContentDescription(remove).assertIsOn().performClick()
        app.waitUntil(10_000) {
            app.onAllNodes(hasContentDescription(bookmark)).fetchSemanticsNodes().isNotEmpty()
        }
        app.onNodeWithContentDescription(bookmark).assertIsOff()
        back()
        app.onNodeWithText(string(R.string.tg_saved_empty)).assertIsDisplayed()
    }

    @Test
    fun cancellingDiscardKeepsEditsAndConfirmingReturnsToCatalog() {
        waitForCatalog()
        val creationTag = hasTestTag(telegramNewListingTag)
        val catalogAction = app.onNode(creationTag and hasAnyAncestor(catalog))
        app.onNode(catalog).performScrollToNode(creationTag)
        catalogAction.assertIsDisplayed().assertIsEnabled().assertTextContains(string(R.string.new_event)).performClick()
        app.onNode(hasSetTextAction() and hasText(string(R.string.title))).performTextInput("Unsaved work")
        back()
        app.onNodeWithText(string(R.string.tg_leave_changes)).assertIsDisplayed()
        app.onNodeWithText(string(R.string.cancel)).performClick()
        app.onNode(hasSetTextAction() and hasText(string(R.string.title))).assertTextContains("Unsaved work")
        back()
        app.onNode(hasText(string(R.string.tg_discard)) and hasClickAction()).performClick()
        waitForCatalog()
        app.onNodeWithText("Unsaved work").assertDoesNotExist()
        app.onNodeWithText(string(R.string.services)).performClick()
        app.onNode(catalog).performScrollToNode(creationTag)
        catalogAction.assertIsDisplayed().assertTextContains(string(R.string.new_service))
    }

    private fun waitForCatalog() {
        try {
            app.waitUntil(15_000) {
                app.onAllNodes(catalog).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
        } catch (timeout: ComposeTimeoutException) {
            val activity = app.activity
            val state = app.runOnUiThread { ViewModelProvider(activity)[TelegramModel::class.java].state.value }
            val status = "ready=${state.ready}, published=${state.workspace.published != null}, " +
                "connected=${state.workspace.connection != null}, error=${state.error}"
            val root = runCatching { app.onRoot().printToString(maxDepth = 5) }.getOrNull()
            throw AssertionError("The demo catalog did not appear ($status). Compose tree:\n$root", timeout)
        }
    }

    private fun back() = app.onNodeWithContentDescription(string(R.string.back)).performClick()
    private fun string(id: Int) = app.activity.getString(id)

    @Test
    fun damascusWeekAndDisplayStatusBoundaries() {
        val saturday = LocalDate.of(2026, 12, 19)
        assertTrue(sameCatalogWeek(saturday, saturday.plusDays(6)))
        assertFalse(sameCatalogWeek(saturday.minusDays(1), saturday))
        assertFalse(sameCatalogWeek(saturday, saturday.plusWeeks(1)))

        val start = Instant.parse("2026-12-19T05:00:00Z")
        val end = start.plusSeconds(1800)
        val event = Listing(kind = ListingKind.EVENT, start = start, end = end)
        assertFalse(event.isOngoing(start.minusSeconds(1)))
        assertTrue(event.isOngoing(start))
        assertFalse(event.isOngoing(end))
        val hours = ServiceHours("Asia/Damascus", mapOf(DayOfWeek.SATURDAY to listOf(HoursWindow(8 * 60, 8 * 60 + 30))))
        assertFalse(hours.isOpen(start.minusSeconds(1)))
        assertTrue(hours.isOpen(start))
        assertFalse(hours.isOpen(end))
    }

    @Test
    fun mapPinProjectsBackIntoTheDisplayedViewport() {
        val viewport = MapViewport.around(MapPin(33.5138, 179.9999))
        val selected = viewport.pin(0.75, 0.25)
        val (x, y) = viewport.position(selected)
        assertEquals(0.75, x, 0.000001)
        assertEquals(0.25, y, 0.000001)
    }
}

internal fun ComposeContentTestRule.awaitText(text: String) {
    waitUntil(15_000) {
        onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }
}
