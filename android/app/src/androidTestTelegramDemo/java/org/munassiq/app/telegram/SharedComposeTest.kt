package org.munassiq.app.telegram

import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class SharedComposeTest {
    @get:Rule val app = createAndroidComposeRule<TelegramActivity>()

    private fun render(content: @Composable () -> Unit) {
        app.awaitText(string(R.string.app_name))
        app.activityRule.scenario.onActivity { activity ->
            activity.setContent { MunassiqTheme(dark = true, content = content) }
        }
    }

    @Test
    fun pullToRefreshRequiresAFullyPulledGesture() {
        var refreshes = 0
        val tag = "refresh-catalog"
        render {
            CatalogPullToRefresh(isRefreshing = false, onRefresh = { refreshes++ }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag(tag)) {
                    items(40) { Text("Listing $it") }
                }
            }
        }
        val list = app.onNodeWithTag(tag)
        list.performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.2f) }
        app.runOnIdle { assertEquals(0, refreshes) }
        list.performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.9f) }
        app.runOnIdle { assertEquals(1, refreshes) }
    }

    @Test
    fun pullToRefreshIgnoresScrollingWithinResultsAndRepeatPullsWhileBusy() {
        var refreshes = 0
        var refreshing by mutableStateOf(false)
        val tag = "refresh-catalog"
        render {
            CatalogPullToRefresh(isRefreshing = refreshing, onRefresh = {
                refreshes++
                refreshing = true
            }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag(tag)) {
                    items(60) { Text("Listing $it", Modifier.height(56.dp)) }
                }
            }
        }
        val list = app.onNodeWithTag(tag)
        fun pull() = list.performTouchInput { swipeDown(startY = height * 0.1f, endY = height * 0.9f) }
        list.performScrollToIndex(30)
        pull()
        app.runOnIdle { assertEquals(0, refreshes) }

        list.performScrollToIndex(0)
        pull()
        pull()
        app.runOnIdle {
            assertEquals(1, refreshes)
            refreshing = false
        }
        pull()
        app.runOnIdle { assertEquals(2, refreshes) }
    }

    @Test
    fun eventCrossingDamascusMidnightShowsTheEndDateInBothCardLayouts() {
        val lecture = Listing("year-end", ListingKind.EVENT, title = "Year-end psychology workshop",
            start = Instant.parse("2026-12-31T20:45:00Z"), end = Instant.parse("2026-12-31T21:15:00Z"))
        var grouped by mutableStateOf(false)
        render {
            ListingCard(lecture, ongoing = false, openNow = false, saved = false, unpublished = false,
                groupedDay = grouped, open = {})
        }
        val locale = app.activity.resources.configuration.locales[0]
        val start = catalogClock(LocalTime.of(23, 45), locale, twentyFourHours = false)
        val end = catalogClock(LocalTime.of(0, 15), locale, twentyFourHours = false)
        val firstDate = catalogCalendarDate(LocalDate.of(2026, 12, 31), locale)
        val lastDate = catalogCalendarDate(LocalDate.of(2027, 1, 1), locale)
        val lastEndpoint = "$lastDate · $end"
        val standalone = app.activity.getString(R.string.time_range, "$firstDate · $start", lastEndpoint)
        val underDayHeading = app.activity.getString(R.string.time_range, start, lastEndpoint)
        app.onNodeWithText(standalone).assertExists()
        app.runOnIdle { grouped = true }
        app.onNodeWithText(underDayHeading).assertExists()
        app.onNodeWithText(standalone).assertDoesNotExist()
    }

    @Test
    fun splashAndCatalogBackgroundsAgreeAndCardsStayDistinctWithDynamicColor() {
        var mode by mutableStateOf(CatalogThemeMode.LIGHT)
        var dynamic by mutableStateOf(false)
        var displayed: ColorScheme? = null
        val systemDark = false
        render {
            MunassiqTheme(mode.isDark(systemDark), dynamic = dynamic, black = mode == CatalogThemeMode.BLACK) {
                val colors = MaterialTheme.colorScheme
                SideEffect { displayed = colors }
                Text("Theme preview")
            }
        }
        for (choice in listOf(CatalogThemeMode.LIGHT, CatalogThemeMode.DARK, CatalogThemeMode.BLACK)) {
            for (useWallpaper in listOf(false, true)) {
                app.runOnIdle {
                    mode = choice
                    dynamic = useWallpaper
                }
                app.runOnIdle {
                    val colors = checkNotNull(displayed)
                    assertEquals(choice.background(systemDark), colors.background)
                    assertTrue(colors.surface.luminance() > colors.background.luminance())
                    when (choice) {
                        CatalogThemeMode.LIGHT -> assertTrue(colors.background.luminance() < 1f)
                        CatalogThemeMode.DARK -> assertTrue(colors.background.luminance() > 0f)
                        CatalogThemeMode.BLACK -> assertEquals(Color.Black, colors.background)
                        CatalogThemeMode.SYSTEM -> error("Only explicit choices are exercised here")
                    }
                }
            }
        }
    }

    @Test
    fun draftReviewShowsChangedFieldsAndRevealsUnchangedFieldsOnRequest() {
        val published = Listing("lecture", ListingKind.EVENT, title = "Clinical interviews",
            description = "Original description", location = "Training room",
            start = Instant.parse("2026-12-21T09:00:00Z"))
        val snapshot = Snapshot("draft-fixture", published = requireNotNull(published.start),
            listings = listOf(published), rota = ownerRota())
        val draft = Draft(snapshot.id, mapOf(published.id to published.copy(description = "Revised description")))
        render {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TelegramDraftReview(draft, snapshot, canPublish = true, idle = true, onPublish = {}, onDiscard = {})
            }
        }
        app.onNodeWithText("Original description").assertExists()
        app.onNodeWithText("Revised description").assertExists()
        app.onNodeWithText("Training room").assertDoesNotExist()
        app.onNodeWithText(string(R.string.tg_unchanged_fields)).performScrollTo().performClick()
        app.onNodeWithText("Training room").assertExists()
        app.onNodeWithText(string(R.string.tg_read_less)).performScrollTo().performClick()
        app.onNodeWithText("Training room").assertDoesNotExist()
    }

    @Test
    fun staleDraftOffersReapplyAndRequiresReviewBeforePublishIsAvailable() {
        val snapshot = Snapshot("draft-fixture", published = Instant.parse("2026-12-21T09:00:00Z"), rota = ownerRota())
        val newListing = Listing("new-service", ListingKind.SERVICE, title = "Psychology clinic")
        var draft by mutableStateOf(Draft("previous-version", mapOf(newListing.id to newListing)))
        var resolutions = 0
        var publicationPrompt: String? = null
        render {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TelegramDraftReview(draft, snapshot, canPublish = true, idle = true,
                    onPublish = { publicationPrompt = it }, onDiscard = {}, onReapply = { choices ->
                        assertEquals(mapOf(newListing.id to true), choices)
                        resolutions++
                        draft = draft.copy(base = snapshot.id)
                    })
            }
        }
        app.onNodeWithText(string(R.string.tg_conflict)).assertExists()
        app.onNodeWithText(string(R.string.tg_publish)).assertDoesNotExist()
        val reapply = app.onNodeWithText(string(R.string.tg_reapply))
        reapply.performScrollTo().assertIsNotEnabled()
        app.onNodeWithText(string(R.string.tg_keep_draft_listing)).performScrollTo().performClick()
        reapply.performScrollTo().performClick()
        app.onNodeWithText(string(R.string.tg_conflict)).assertDoesNotExist()
        app.runOnIdle {
            assertEquals(1, resolutions)
            assertNull(publicationPrompt)
        }
        app.onNodeWithText(string(R.string.tg_publish)).performScrollTo().performClick()
        val question = string(R.string.tg_publish_question)
        app.runOnIdle { assertTrue(publicationPrompt.orEmpty().contains(question)) }
    }

    @Test
    fun removingTheSelectedCategoryRestoresTheUnfilteredResults() {
        val now = Instant.parse("2026-12-21T09:00:00Z")
        val category = Category("clinic", "Clinic")
        val first = Listing("first", ListingKind.SERVICE, title = "A clinic", categoryIds = setOf(category.id))
        val second = Listing("second", ListingKind.SERVICE, title = "A library")
        var snapshot by mutableStateOf(Snapshot("filter-fixture", published = now, listings = listOf(first, second),
            categories = listOf(category), rota = ownerRota()))
        fun resultCount(count: Int) = app.activity.resources.getQuantityString(R.plurals.tg_service_count, count, count)
        render {
            TelegramCatalogList(TelegramView(workspace = Workspace(published = snapshot), busy = false, ready = true),
                ListingKind.SERVICE, turn = null, now = now, trusted = true, draft = null, archiveDelay = 0,
                archiveVisible = false, preferenceVersion = 0, onArchive = {}, onRefresh = {}, onDetails = {},
                onBookmark = {}, onReview = {}, onAbandon = {}, onNewListing = null, canCreateDraft = false)
        }

        app.onNodeWithText(resultCount(2)).assertExists()
        val search = app.onNode(hasSetTextAction())
        search.performTextInput("library")
        search.performImeAction()
        app.onNodeWithText(resultCount(2)).assertExists()
        app.onNodeWithText(first.title).assertDoesNotExist()
        search.performTextReplacement("")
        search.performImeAction()
        app.onNodeWithText(string(R.string.tg_filters)).performClick()
        val filterSheet = hasAnyAncestor(hasTestTag(telegramCatalogFilterSheetTag))
        app.onNode(filterSheet and hasText(category.name) and hasClickAction()).performScrollTo().performClick()
        app.onNodeWithText(string(R.string.close)).performScrollTo().performClick()
        app.onNodeWithText(resultCount(1)).assertExists()

        app.runOnIdle {
            snapshot = snapshot.copy(categories = emptyList(), listings = listOf(first.copy(categoryIds = emptySet()), second))
        }
        app.onNodeWithText(string(R.string.tg_category_filter_removed)).assertExists()
        app.onNodeWithText(resultCount(2)).assertExists()
        app.onNodeWithText(string(R.string.tg_filters)).assertExists()
    }

    @Test
    fun serviceFiltersCombineAndUpdateWhenPublishedHoursEnd() {
        var now by mutableStateOf(Instant.parse("2026-12-21T08:00:00Z"))
        val hours = ServiceHours("Asia/Damascus", mapOf(DayOfWeek.MONDAY to listOf(HoursWindow(660, 720))))
        val first = Listing("clinic", ListingKind.SERVICE, title = "Clinic", location = "Damascus", hours = hours)
        val snapshot = Snapshot("hours-fixture", published = now,
            listings = listOf(first, first.copy(id = "other", location = "Aleppo"), first.copy(id = "unknown", hours = null)),
            rota = ownerRota())
        fun resultCount(count: Int) = app.activity.resources.getQuantityString(R.plurals.tg_service_count, count, count)
        render {
            TelegramCatalogList(TelegramView(workspace = Workspace(published = snapshot), busy = false, ready = true),
                ListingKind.SERVICE, turn = null, now = now, trusted = true, draft = null, archiveDelay = 0,
                archiveVisible = false, preferenceVersion = 0, onArchive = {}, onRefresh = {}, onDetails = {},
                onBookmark = {}, onReview = {}, onAbandon = {}, onNewListing = null, canCreateDraft = false)
        }

        app.onNodeWithText(string(R.string.tg_filters)).performClick()
        val city = app.onNode(hasSetTextAction() and hasText(string(R.string.tg_filter_city)))
        city.performScrollTo().performTextInput("Damascus")
        city.performImeAction()
        app.onNode(isOff() and hasText(string(R.string.tg_open_now))).performScrollTo().performClick()
        app.onNodeWithText(string(R.string.close)).performScrollTo().performClick()
        app.onNodeWithText(resultCount(1)).assertExists()

        app.runOnIdle { now = now.plusSeconds(3600) }
        app.onNodeWithText(resultCount(0)).assertExists()
        app.onAllNodesWithText(string(R.string.tg_clear_filters))[0].performClick()
        app.onNodeWithText(resultCount(3)).assertExists()
    }

    @Test
    fun refreshTurnNoticeInvokesRefreshAndHidesTheActionWhileBusy() {
        var refreshes = 0
        var busy by mutableStateOf(false)
        var needsRefresh by mutableStateOf(true)
        render {
            NoticeStack(telegramNotices(TelegramView(busy = busy, ready = true), TelegramPage.ROTA,
                needsBackup = false, refreshTurn = needsRefresh,
                onRefresh = { refreshes++; busy = true }, onVerify = {}, onBackup = {}, onDismissError = {}, open = {}))
        }

        val notice = app.onNodeWithText(string(R.string.tg_turn_unknown))
        val refresh = app.onNodeWithText(string(R.string.tg_refresh))
        notice.assertExists()
        refresh.performClick()
        refresh.assertDoesNotExist()
        notice.assertExists()
        app.runOnIdle {
            assertEquals(1, refreshes)
            busy = false
            needsRefresh = false
        }
        notice.assertDoesNotExist()
    }

    @Test
    fun removedDraftCategoryCanBeClearedBeforeReapplying() {
        val snapshot = Snapshot("draft-category", published = Instant.EPOCH, rota = ownerRota())
        val listing = Listing("clinic", ListingKind.SERVICE, title = "Clinic", categoryIds = setOf("removed"))
        var draft by mutableStateOf(Draft("previous", mapOf(listing.id to listing)))
        render {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TelegramDraftReview(draft, snapshot, canPublish = true, idle = true, onPublish = {}, onDiscard = {},
                    onRemoveMissingCategories = {
                        draft = draft.copy(changes = mapOf(listing.id to listing.copy(categoryIds = emptySet())))
                    })
            }
        }

        app.onNodeWithText(string(R.string.tg_reapply)).assertDoesNotExist()
        app.onNodeWithText(string(R.string.tg_remove_missing_categories)).performScrollTo().performClick()
        app.onNodeWithText(string(R.string.tg_draft_categories_missing)).assertDoesNotExist()
        app.onNodeWithText(string(R.string.tg_reapply)).assertExists()
        app.onNodeWithText(string(R.string.tg_publish)).assertDoesNotExist()
    }

    @Test
    fun listingActionsOpenDirectionsShareAndCalendar() {
        val start = Instant.parse("2026-12-31T12:00:00Z")
        val pin = MapPin(33.5, 36.3)
        val listing = Listing(kind = ListingKind.EVENT, title = "Community workshop", start = start,
            location = "Training room", mapPin = pin)
        val launched = mutableListOf<Pair<Intent, Intent?>>()
        var shared = ""
        render {
            val context = LocalContext.current
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                ListingDetail(listing, emptyList(), TelegramView(demo = true, busy = false), start.minusSeconds(3600),
                    unpublished = false, canEdit = false, preferences = remember(context) { TelegramPreferences(context) },
                    preferenceVersion = 0, onPreference = {}, onBookmark = {}, onEdit = {}, onDuplicate = {}, onRemove = {},
                    load = { null }, open = {}, launch = { primary, fallback -> launched += primary to fallback },
                    copy = { _, _ -> }, share = { shared = it })
            }
        }

        app.onNodeWithText(string(R.string.tg_directions)).performScrollTo().performClick()
        app.onNodeWithText(string(R.string.share)).performScrollTo().performClick()
        app.onNodeWithText(string(R.string.add_calendar)).performScrollTo().performClick()
        app.runOnIdle {
            assertEquals(2, launched.size)
            assertEquals("geo", launched[0].first.data?.scheme)
            assertEquals(pin.link, launched[0].second?.data.toString())
            assertTrue(shared.contains(listing.title) && shared.contains(pin.link))
            assertEquals(Intent.ACTION_INSERT, launched[1].first.action)
            assertEquals(start.toEpochMilli(), launched[1].first.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0))
        }
    }

    @Test
    fun savedEventUpdatesOpenMovedListingsAndAllowRemovedListingsToBeDismissed() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        val moved = SavedEventUpdate("moved", "version-2", "Moved workshop", now, now.plusSeconds(3600), null,
            now.plusSeconds(7200), null)
        val removed = SavedEventUpdate("removed", "version-2", "Removed workshop", now, now.plusSeconds(3600), null, null, null)
        var updates by mutableStateOf(listOf(moved, removed))
        var opened: String? = null
        render {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TelegramSavedEventUpdates(updates, idle = true, onOpen = { opened = it },
                    onDismiss = { update -> updates = updates - update })
            }
        }

        app.onNodeWithText(string(R.string.tg_saved_event_moved)).assertExists()
        app.onNodeWithText(string(R.string.tg_saved_event_removed)).assertExists()
        app.onNodeWithText(string(R.string.open_details)).performScrollTo().performClick()
        app.runOnIdle { assertEquals(moved.listingId, opened) }
        app.onAllNodesWithText(string(R.string.tg_dismiss_saved_update))[1].performScrollTo().performClick()
        app.onNodeWithText("Removed workshop").assertDoesNotExist()
        app.onNodeWithText("Moved workshop").assertExists()
    }

    @Test
    fun cancellingTimeDoesNotCommitDate() {
        val initial = LocalDateTime.of(2026, 12, 31, 23, 45)
        var picked: LocalDateTime? = null
        render {
            CatalogDateTimeField("Starts", "original", initial, "Original time", "2026-12-31 23:45",
                onManual = {}, onPick = { picked = it })
        }

        // The caption and the chosen value belong to one button, like a text field's label and text.
        val picker = app.onNode(hasText("Starts") and hasText("Original time") and hasClickAction())
        picker.performClick()
        app.onNodeWithText(string(R.string.confirm)).performClick()
        app.onNodeWithText(string(R.string.cancel)).performClick()
        app.runOnIdle { assertNull(picked) }
        picker.assertExists()

        picker.performClick()
        app.onNodeWithText(string(R.string.confirm)).performClick()
        app.onNodeWithText(string(R.string.confirm)).performClick()
        app.runOnIdle { assertEquals(initial, picked) }
    }

    @Test
    fun manualDateEntrySurvivesSwitchingBackToPicker() {
        var value by mutableStateOf("2026-12-31 23:45")
        render {
            CatalogDateTimeField("Starts", value, LocalDateTime.of(2026, 12, 31, 23, 45), value, "2026-12-31 23:45",
                onManual = { value = it }, onPick = {})
        }
        app.onNodeWithText(string(R.string.type_manually)).performClick()
        app.onNode(hasSetTextAction()).performTextReplacement("2026-12-31 23:45 test")
        app.onNode(hasSetTextAction()).assertTextContains(" test", substring = true)
        app.onNodeWithText(string(R.string.choose_date_time)).performClick()
        app.onNode(hasText("Starts") and hasText("2026-12-31 23:45 test") and hasClickAction()).assertExists()
    }

    @Test
    fun searchImeKeepsQueryAndClearResetsIt() {
        var query by mutableStateOf("")
        render { CatalogSearch(query) { query = it } }
        val search = app.onNode(hasSetTextAction())
        search.performTextInput("مبادرات 12")
        search.performImeAction()
        app.runOnIdle { assertEquals("مبادرات 12", query) }
        app.onNodeWithContentDescription(string(R.string.clear_search)).performClick()
        app.runOnIdle { assertEquals("", query) }
        app.onNodeWithContentDescription(string(R.string.clear_search)).assertDoesNotExist()
    }

    @Test
    fun warningCanBeDismissedAndBusySubmitCannotRun() {
        var visible by mutableStateOf(true)
        var submissions = 0
        render {
            Column {
                if (visible) InlineBanner("Retryable failure", Tone.Warning, onDismiss = { visible = false })
                ProgressButton("Submit", { submissions++ }, busy = true)
            }
        }
        app.onNodeWithText("Submit").assertIsNotEnabled()
        app.onNodeWithContentDescription(string(R.string.close)).performClick()
        app.onNodeWithText("Retryable failure").assertDoesNotExist()
        app.runOnIdle { assertEquals(0, submissions) }
    }

    @Test
    fun dismissingAConfirmationDoesNotInvokeItsAction() {
        var open by mutableStateOf(true)
        var confirmations = 0
        render {
            if (open) CatalogConfirmation("Remove listing", "The draft will be removed.", "Remove",
                onDismiss = { open = false }, destructive = true) {
                confirmations++
                open = false
            }
        }
        app.onNodeWithText(string(R.string.cancel)).performClick()
        app.onNodeWithText("Remove listing").assertDoesNotExist()
        app.runOnIdle { assertEquals(0, confirmations); open = true }
        app.onNodeWithText("Remove").performClick()
        app.runOnIdle { assertEquals(1, confirmations) }
    }

    @Test
    fun dropdownSelectionAndPasswordVisibilityExposeCurrentState() {
        var choice by mutableStateOf("first")
        var visible by mutableStateOf(false)
        render {
            Column {
                CatalogDropdown("Choose place", choice, listOf("first" to "First place", "second" to "Second place")) {
                    choice = it
                }
                PasswordVisibility(visible) { visible = !visible }
                Text(choice)
            }
        }
        app.onNodeWithText("First place").performClick()
        app.onNodeWithText("Second place").performClick()
        app.onNodeWithText("Second place").assertExists()
        app.runOnIdle { assertEquals("second", choice) }
        app.onNodeWithContentDescription(string(R.string.show_password)).performClick()
        app.onNodeWithContentDescription(string(R.string.hide_password)).performClick()
        app.runOnIdle { assertEquals(false, visible) }
    }

    private fun string(id: Int) = app.activity.getString(id)
}
