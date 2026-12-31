package org.munassiq.app.telegram

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.ViewModelProvider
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
import org.munassiq.app.ui.uses24HourClock

@RunWith(AndroidJUnit4::class)
class DemoDeviceTest {
    private val app = createAndroidComposeRule<TelegramActivity>()
    private val catalog = hasTestTag(telegramCatalogListTag)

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
                            val session = createTelegramMode(context).session
                            if (description.methodName == "cancellingDiscardKeepsEditsAndConfirmingReturnsToCatalog") {
                                session.demoActor(ownerId)
                            }
                            val seeded = session.state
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
        assertEquals("مُنسِّق (تجريبي)", context.applicationInfo.loadLabel(context.packageManager).toString())
        val configuration = app.activity.resources.configuration
        assertEquals("ar", configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL, configuration.layoutDirection)
        val title = string(R.string.demo_workshop_title)
        waitForCatalog()
        app.onNode(hasTestTag(telegramNewListingTag)).assertDoesNotExist()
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
        val clockSetting = string(R.string.use_24_hour_clock)
        val clockSwitch = app.onNodeWithText(clockSetting)
        clockSwitch.performScrollTo().assertIsOff().performClick()
        clockSwitch.assertIsOn()
        assertTrue(uses24HourClock(context))
        app.onNodeWithText("English").performScrollTo().performClick()
        app.awaitText("Language")
        assertEquals("en", app.activity.resources.configuration.locales[0].language)
        app.onNodeWithText("Language").assertIsDisplayed()
        app.onNodeWithText(string(R.string.use_24_hour_clock)).performScrollTo().assertIsOn().performClick()
        assertFalse(uses24HourClock(context))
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

        val rtl = app.activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        app.onNode(catalog).performTouchInput { if (rtl) swipeRight() else swipeLeft() }
        search.performTextInput("عيادة")
        search.performImeAction()
        app.onNodeWithText(app.activity.getString(R.string.events)).performClick()
        app.onNode(hasSetTextAction()).assertTextContains(query)
        app.onNodeWithText(app.activity.getString(R.string.services)).performClick()
        app.onNode(hasSetTextAction()).assertTextContains("عيادة")
        app.onNodeWithText(string(R.string.you_tab)).performClick()
        app.onNodeWithText(string(R.string.settings)).assertIsDisplayed()
        app.onNodeWithContentDescription(string(R.string.back)).performClick()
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
    fun searchFindsArabicAndEnglishLectureNumbersAndRecoversFromNoResults() {
        waitForCatalog()
        val search = app.onNode(hasSetTextAction())
        val list = app.onNode(catalog)
        val arabicTitle = telegramListingTitle(string(R.string.demo_ethics_title))
        val englishTitle = telegramListingTitle(string(R.string.demo_long_workshop))
        for ((query, title) in listOf("٧.٢.١" to arabicTitle, "8.3.2" to englishTitle)) {
            list.performScrollToIndex(0)
            search.performTextReplacement(query)
            search.performImeAction()
            list.performScrollToNode(hasText(title))
            app.onNodeWithText(title).assertIsDisplayed()
        }

        list.performScrollToIndex(0)
        search.performTextReplacement("no matching lecture 8872")
        search.performImeAction()
        val empty = string(R.string.tg_empty_list_hint)
        list.performScrollToNode(hasText(empty))
        app.onNodeWithText(empty).assertIsDisplayed()
        list.performScrollToIndex(0)
        val clear = app.onNodeWithContentDescription(string(R.string.clear_search))
        clear.assertIsDisplayed().performClick()
        clear.assertDoesNotExist()
        val firstTitle = string(R.string.demo_workshop_title)
        list.performScrollToNode(hasText(firstTitle))
        app.onNodeWithText(firstTitle).assertIsDisplayed()
        app.onNodeWithText(empty).assertDoesNotExist()
    }

    @Test
    fun archiveShowsPastLecturesAndCanReturnToUpcomingLectures() {
        waitForCatalog()
        val list = app.onNode(catalog)
        val past = string(R.string.demo_previous_workshop)
        val upcoming = string(R.string.demo_workshop_title)
        val filters = string(R.string.tg_filters)
        val archive = string(R.string.archive)
        val close = string(R.string.close)
        list.performScrollToNode(hasText(upcoming))
        app.onNodeWithText(past).assertDoesNotExist()

        list.performScrollToIndex(0)
        app.onNodeWithText(filters).assertIsDisplayed().performClick()
        app.awaitText(archive)
        app.onNodeWithText(archive).assertIsOff().performClick()
        app.onNodeWithText(close).performClick()
        list.performScrollToNode(hasText(past))
        app.onNodeWithText(past).assertIsDisplayed()
        app.onNodeWithText(upcoming).assertDoesNotExist()

        val activeFilters = app.activity.getString(R.string.tg_filters_count, 1)
        list.performScrollToIndex(0)
        app.onNodeWithText(activeFilters).assertIsDisplayed().performClick()
        app.awaitText(archive)
        app.onNodeWithText(archive).assertIsOn().performClick()
        app.onNodeWithText(close).performClick()
        list.performScrollToNode(hasText(upcoming))
        app.onNodeWithText(upcoming).assertIsDisplayed()
    }

    @Test
    fun readerInviteEnablesBrowsingAndFavoritesWithoutShowingEditorControls() {
        grantNotificationPermission()
        waitForCatalog()
        val activity = app.activity
        val model = app.runOnUiThread { ViewModelProvider(activity)[TelegramModel::class.java] }
        app.onNodeWithText(string(R.string.tg_demo_badge)).performClick()
        val enroll = app.onNode(hasText(string(R.string.tg_demo_enroll)) and hasClickAction())
        enroll.performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        app.waitUntil(10_000) {
            val view = model.state.value
            !view.busy && view.workspace.connection == null
        }
        waitForDemoNode("welcome screen", hasText(string(R.string.tg_welcome_title)))
        app.onNodeWithText(string(R.string.tg_demo_controls)).assertDoesNotExist()
        val invite = string(R.string.tg_demo_join_reader)
        waitForDemoNode("reader invitation", hasText(invite))
        app.onNodeWithText(invite).performScrollTo().performClick()
        app.waitUntil(10_000) {
            val view = model.state.value
            !view.busy && view.workspace.connection?.let { it.actor == null } == true
        }
        waitForCatalog()

        val title = string(R.string.demo_workshop_title)
        val favorite = hasContentDescription(string(R.string.tg_bookmark)) and hasAnyAncestor(hasText(title))
        val saved = hasContentDescription(string(R.string.tg_remove_bookmark)) and hasAnyAncestor(hasText(title))
        app.onNode(catalog).performScrollToNode(hasText(title))
        app.onNode(hasTestTag(telegramNewListingTag)).assertDoesNotExist()
        app.onNode(favorite).assertIsOff().performClick()
        app.waitUntil(10_000) { app.onAllNodes(saved).fetchSemanticsNodes().isNotEmpty() }
        app.onNode(saved).assertIsOn()

        app.activityRule.scenario.recreate()
        waitForCatalog()
        app.onNode(catalog).performScrollToNode(hasText(title))
        app.onNode(saved).assertIsOn()
        app.onNode(hasTestTag(telegramNewListingTag)).assertDoesNotExist()
    }

    @Test
    fun savedListingOpensFromYouAndCanBeRemoved() {
        val title = string(R.string.demo_workshop_title)
        waitForCatalog()
        grantNotificationPermission()
        val oneHour = string(R.string.tg_one_hour_before)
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
        // The reminder assertion scrolled the header button off-screen; bring it back
        // into view, as a reader would, before tapping it.
        app.onNodeWithContentDescription(remove).performScrollTo().assertIsOn().performClick()
        app.waitUntil(10_000) {
            app.onAllNodes(hasContentDescription(bookmark)).fetchSemanticsNodes().isNotEmpty()
        }
        app.onNodeWithContentDescription(bookmark).assertIsOff()
        back()
        app.onNodeWithText(string(R.string.tg_saved_empty)).assertIsDisplayed()
    }

    @Test
    fun manualReminderCanBeChangedAndRemovedWithoutRemovingTheFavorite() {
        waitForCatalog()
        grantNotificationPermission()
        val title = string(R.string.demo_workshop_title)
        val favorite = string(R.string.tg_bookmark)
        val saved = string(R.string.tg_remove_bookmark)
        val caption = string(R.string.tg_event_reminder)
        val off = string(R.string.tg_disabled)
        val hour = string(R.string.tg_one_hour_before)
        val fifteen = app.activity.resources.getQuantityString(R.plurals.tg_reminder_minutes, 15, 15)
        val reminderList = string(R.string.tg_reminders_section)
        // The first demo lecture starts in five hours, so choose future reminder times.
        app.onNode(catalog).performScrollToNode(hasText(title))
        app.onNodeWithText(title).performClick()
        app.onNodeWithContentDescription(favorite).assertIsOff().performClick()
        app.waitUntil(10_000) { app.onAllNodes(hasContentDescription(saved)).fetchSemanticsNodes().isNotEmpty() }
        fun changeReminder(current: String, next: String) {
            app.onNode(hasText(caption) and hasText(current)).performScrollTo().performClick()
            app.onNodeWithText(next).performClick()
            app.onNode(hasText(caption) and hasText(next)).performScrollTo().assertIsDisplayed()
        }
        changeReminder(hour, fifteen)
        back()
        app.onNodeWithText(string(R.string.you_tab)).performClick()
        app.onNodeWithText(reminderList).performClick()
        app.onNodeWithText(title).performScrollTo().performClick()
        app.onNode(hasText(caption) and hasText(fifteen)).performScrollTo().assertIsDisplayed()
        changeReminder(fifteen, off)
        back()
        app.onNodeWithText(string(R.string.tg_reminders_empty)).assertIsDisplayed()
        back()
        app.onNodeWithText(string(R.string.tg_saved)).performClick()
        app.onNodeWithText(title).assertIsDisplayed()
        app.onNodeWithContentDescription(saved).assertIsOn()
    }

    @Test
    fun openingNotificationsSettingsIsQuietAndTestButtonPostsAnAndroidNotification() {
        waitForCatalog()
        grantNotificationPermission()
        val manager = app.activity.getSystemService(NotificationManager::class.java)
        try {
            app.onNodeWithText(string(R.string.you_tab)).performClick()
            app.onNodeWithText(string(R.string.settings)).performClick()
            app.onNodeWithText(string(R.string.tg_settings_notifications)).performScrollTo().performClick()
            val send = app.onNodeWithText(string(R.string.tg_send_test_notification))
            send.performScrollTo().assertIsDisplayed()
            assertTrue(manager.activeNotifications.isEmpty())

            send.performClick()
            app.waitUntil(5_000) { manager.activeNotifications.any { it.id == telegramTestNotificationId } }
            app.onNodeWithText(string(R.string.tg_test_notification_sent)).performScrollTo().assertIsDisplayed()
            val posted = manager.activeNotifications.single { it.id == telegramTestNotificationId }.notification
            assertEquals(R.drawable.ic_notification, posted.smallIcon.resId)
            assertEquals(string(R.string.tg_test_notification_body),
                posted.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())

            manager.cancel(telegramTestNotificationId)
            val ring = app.onNodeWithText(string(R.string.tg_reminder_ringing))
            ring.performScrollTo().assertIsOff().performClick()
            ring.assertIsOn()
            val prefs = TelegramPreferences(app.activity)
            assertEquals(ReminderRingtone.MELLOW, prefs.reminderRingtone)
            app.onNodeWithText(string(R.string.tg_ringtone_chime)).performScrollTo().performClick()
            app.runOnIdle { assertEquals(ReminderRingtone.CHIME, prefs.reminderRingtone) }
            send.performScrollTo().performClick()
            val title = app.activity.getString(R.string.tg_reminder_call_title, string(R.string.tg_test_notification))
            app.waitUntil(5_000) {
                manager.activeNotifications.any { it.id == telegramTestNotificationId &&
                    it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == title }
            }
            val preview = manager.activeNotifications.single { it.id == telegramTestNotificationId }.notification
            if (Build.VERSION.SDK_INT >= 26) assertEquals(ReminderRingtone.CHIME.channel, preview.channelId)
            val dismiss = preview.actions.single { it.title.toString() == string(R.string.tg_dismiss_reminder) }
            dismiss.actionIntent.send()
            app.waitUntil(5_000) { manager.activeNotifications.none { it.id == telegramTestNotificationId } }
        } finally {
            manager.cancel(telegramTestNotificationId)
        }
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

    private fun waitForCatalog() = waitForDemoNode("catalog", catalog)

    private fun waitForDemoNode(description: String, matcher: SemanticsMatcher) {
        try {
            app.waitUntil(15_000) {
                app.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
        } catch (timeout: ComposeTimeoutException) {
            val activity = app.activity
            val state = app.runOnUiThread { ViewModelProvider(activity)[TelegramModel::class.java].state.value }
            val status = "ready=${state.ready}, busy=${state.busy}, published=${state.workspace.published != null}, " +
                "connected=${state.workspace.connection != null}, error=${state.error}"
            val root = runCatching { app.onRoot().printToString(maxDepth = 5) }.getOrNull()
            throw AssertionError("The demo $description did not appear ($status). Compose tree:\n$root", timeout)
        }
    }

    private fun back() = app.onNodeWithContentDescription(string(R.string.back)).performClick()
    private fun string(id: Int) = app.activity.getString(id)
    private fun grantNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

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
