package org.munassiq.app.telegram

import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertTextContains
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
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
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
        app.onNodeWithText(app.activity.getString(R.string.tg_demo_applied)).assertIsDisplayed()

        app.onNodeWithContentDescription(app.activity.getString(R.string.back)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.you_tab)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.settings)).performClick()
        app.onNodeWithText(app.activity.getString(R.string.tg_settings_appearance)).performClick()
        app.onNodeWithText("English").performScrollTo().performClick()
        app.waitUntil(10_000) { app.activity.resources.configuration.locales[0].language == "en" }
        app.onNodeWithText("Language").assertIsDisplayed()
        app.onNodeWithText("العربية").performScrollTo().performClick()
        app.waitUntil(10_000) { app.activity.resources.configuration.locales[0].language == "ar" }
        app.onNodeWithText("اللغة").assertIsDisplayed()
    }

    @Test
    fun catalogStateSurvivesNavigationAndTabs() {
        val catalog = hasScrollToIndexAction()
        val title = "ورشة تصميم المبادرات المجتمعية"
        val query = "المبادرات"
        app.waitUntil(15_000) { app.onAllNodes(catalog).fetchSemanticsNodes().isNotEmpty() }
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
        val catalog = hasScrollToIndexAction()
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
        val catalog = hasScrollToIndexAction()
        val title = string(R.string.demo_workshop_title)
        waitForCatalog()
        app.onNode(catalog).performScrollToNode(hasText(title))
        app.onNodeWithText(title).performClick()
        val bookmark = string(R.string.tg_bookmark)
        val remove = string(R.string.tg_remove_bookmark)
        if (app.onAllNodesWithText(bookmark).fetchSemanticsNodes().isNotEmpty()) {
            app.onNodeWithText(bookmark).performScrollTo().performClick()
        }
        app.waitUntil(10_000) { app.onAllNodesWithText(remove).fetchSemanticsNodes().isNotEmpty() }
        back()
        app.onNodeWithText(string(R.string.you_tab)).performClick()
        app.onNodeWithText(string(R.string.tg_saved)).performClick()
        app.onNodeWithText(title).performScrollTo().performClick()
        app.onNodeWithText(remove).performScrollTo().performClick()
        app.waitUntil(10_000) { app.onAllNodesWithText(bookmark).fetchSemanticsNodes().isNotEmpty() }
        back()
        app.onNodeWithText(string(R.string.tg_saved_empty)).assertIsDisplayed()
    }

    @Test
    fun cancellingDiscardKeepsEditsAndConfirmingReturnsToCatalog() {
        waitForCatalog()
        app.onNodeWithText(string(ListingKind.EVENT.newLabel())).performClick()
        app.onNode(hasSetTextAction() and hasText(string(R.string.title))).performTextInput("Unsaved work")
        back()
        app.onNodeWithText(string(R.string.tg_leave_changes)).assertIsDisplayed()
        app.onNodeWithText(string(R.string.cancel)).performClick()
        app.onNode(hasSetTextAction() and hasText(string(R.string.title))).assertTextContains("Unsaved work")
        back()
        app.onNodeWithText(string(R.string.tg_discard)).performClick()
        waitForCatalog()
        app.onNodeWithText("Unsaved work").assertDoesNotExist()
    }

    private fun waitForCatalog() {
        app.waitUntil(15_000) { app.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() }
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
