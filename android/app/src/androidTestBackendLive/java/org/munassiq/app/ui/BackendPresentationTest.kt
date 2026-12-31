package org.munassiq.app.ui

import android.net.Uri
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.ViewModelProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.munassiq.app.BuildConfig
import org.munassiq.app.MainActivity
import org.munassiq.app.R
import java.time.OffsetDateTime
import java.time.ZoneOffset

class BackendPresentationTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun validationSettingsShowsCreditsAndReturnsToBrowse() {
        openBrowse()
        assertTrue(BuildConfig.IS_VALIDATION)
        app.onNodeWithText(string(R.string.you_tab)).performClick()
        val settings = app.onNode(hasScrollToIndexAction())
        for (resource in listOf(R.string.map_credits_geonames, R.string.map_credits_osm)) {
            settings.performScrollToNode(hasText(string(resource)))
            app.onNodeWithText(string(resource)).assertIsDisplayed()
        }
        app.onNodeWithContentDescription(string(R.string.back)).performClick()
        app.onNodeWithText(string(R.string.services)).assertIsDisplayed()
    }

    @Test
    fun listingCardKeepsOpenAndOrganizerEditIndependent() {
        awaitStartup()
        var opens = 0
        var edits = 0
        app.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MunassiqTheme(dark = false) {
                    Column {
                        ListingCard(JSONObject(), JSONObject(), "Organizer listing",
                            onOpen = { opens++ }, onEdit = { edits++ })
                        ListingCard(JSONObject().put("kind", "service"), JSONObject(), "Reader listing",
                            onOpen = { opens++ }, onEdit = null)
                    }
                }
            }
        }
        app.onNodeWithText(string(R.string.open_details)).assertDoesNotExist()
        app.onNodeWithText(string(R.string.edit)).performClick()
        app.runOnIdle {
            assertEquals(1, edits)
            assertEquals(0, opens)
        }
        app.onNodeWithText("Organizer listing").performClick()
        app.onNodeWithText("Reader listing").performClick()
        app.runOnIdle {
            assertEquals(1, edits)
            assertEquals(2, opens)
        }
    }

    @Test
    fun submitLabelsDistinguishAccountActionsFromEdits() {
        awaitStartup()
        app.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MunassiqTheme(dark = true) {
                    Column {
                        for (action in listOf("signup", "forgot", "delete_account", "profile")) {
                            androidx.compose.material3.Text(formSubmitLabel(NativeForms.account(action)))
                        }
                        androidx.compose.material3.Text(formSubmitLabel(NativeForms.content("event")))
                    }
                }
            }
        }
        for (resource in listOf(R.string.create_account_action, R.string.send_link_action,
            R.string.delete_my_account_action, R.string.save_changes, R.string.new_listing_action)) {
            app.onNodeWithText(string(resource)).assertExists()
        }
    }

    @Test
    fun notificationDeepLinkOpensOccurrenceAndBackRestoresThePreviousDestination() {
        awaitStartup()
        app.activityRule.scenario.onActivity { activity ->
            val model = ViewModelProvider(activity)[AppViewModel::class.java]
            val origin = model.state.value.screen
            model.navigateLink(Uri.parse("https://example.invalid/events/42"))
            model.navigateLink(Uri.parse("munassiq://occurrences/not-a-number"))
            assertEquals(origin, model.state.value.screen)
            assertEquals(0, model.state.value.depth)

            model.navigateLink(Uri.parse("munassiq://occurrences/42"))
            assertEquals("occurrence", model.state.value.screen.kind)
            assertTrue(model.state.value.screen.path.startsWith("occurrences/42/?time_zone="))
            assertEquals(1, model.state.value.depth)
            model.back()
            assertEquals(origin, model.state.value.screen)
            assertEquals(0, model.state.value.depth)
        }
    }

    @Test
    fun noticesWithoutAnEventPageOpenTheListThatExplainsThem() {
        awaitStartup()
        app.activityRule.scenario.onActivity { activity ->
            val model = ViewModelProvider(activity)[AppViewModel::class.java]
            for ((link, path) in listOf("munassiq://registrations" to "me/registrations/", "munassiq://requests" to "me/organizer-requests/",
                "munassiq://mine" to "me/items/", "munassiq://events?ids=4,8" to "events/?sort=date&ids=4,8")) {
                model.navigateLink(Uri.parse(link))
                assertEquals(path, model.state.value.screen.path)
                model.back()
            }
            model.navigateLink(Uri.parse("munassiq:opaque"))
            model.navigateLink(Uri.parse("munassiq://events?ids=x"))
            assertEquals(0, model.state.value.depth)
        }
    }

    @Test
    fun cancelledOccurrenceKeepsItsScheduleAndHidesRegistrationAndReminderActions() {
        awaitStartup()
        val cancelled = mutableStateOf(false)
        val nextWeek = OffsetDateTime.now(ZoneOffset.UTC).plusDays(7).toString()
        app.activityRule.scenario.onActivity { activity ->
            val model = ViewModelProvider(activity)[AppViewModel::class.java]
            activity.setContent {
                val row = JSONObject().put("id", 42).put("starts_at", nextWeek).put("event_local_start", nextWeek)
                    .put("time_zone", "UTC").put("cancelled", cancelled.value)
                    .put("payload", JSONObject().put("title", "Clinical interview workshop"))
                MunassiqTheme(dark = false) {
                    OccurrenceScreen(model, UiState(data = row), edit = {},
                        confirm = { _, _ -> }, requestPermission = {})
                }
            }
        }
        val list = app.onNode(hasScrollToIndexAction())
        val register = string(R.string.register)
        // Registering is the page's main action, so it stays visible below the list.
        app.onNodeWithText(register).assertIsDisplayed()
        app.runOnIdle { cancelled.value = true }
        val cancelledLabel = string(R.string.cancelled)
        list.performScrollToNode(hasText(cancelledLabel))
        app.onNodeWithText(cancelledLabel).assertIsDisplayed()
        app.onNodeWithText("Clinical interview workshop").assertIsDisplayed()
        app.onNodeWithText(register).assertDoesNotExist()
        app.onNodeWithText(string(R.string.reminder)).assertDoesNotExist()
        list.performScrollToNode(hasText(string(R.string.add_calendar)))
        app.onNodeWithText(string(R.string.add_calendar)).assertIsDisplayed()
    }

    @Test
    fun organizerFormRejectsBothMissingAndAmbiguousLocalTimes() {
        awaitStartup()
        val zone = "America/New_York"
        val initial = JSONObject().put("time_zone", zone).put("starts_at", "2026-03-08T02:30")
        val spec = FormSpec("occurrences/42/reschedule/", "POST", "reschedule",
            listOf(Field("starts_at", "date"), Field("time_zone")), initial)
        var completions = 0
        app.activityRule.scenario.onActivity { activity ->
            val model = ViewModelProvider(activity)[AppViewModel::class.java]
            activity.setContent { MunassiqTheme(dark = false) { FormsScreen(model, spec) { completions++ } } }
        }
        val submit = app.onNodeWithText(string(R.string.reschedule))
        val invalidDate = app.onNodeWithText("${string(R.string.starts_at)}: ${string(R.string.invalid_date)}")
        submit.performClick()
        invalidDate.assertIsDisplayed()

        app.onNodeWithText(string(R.string.type_manually)).performScrollTo().performClick()
        val entry = app.onNode(hasSetTextAction() and hasText(string(R.string.starts_at)))
        entry.performTextReplacement("2026-11-01 01:30")
        submit.performClick()
        invalidDate.assertIsDisplayed()

        entry.performTextReplacement("2026-11-01 03:30")
        submit.performClick()
        // A valid value reaches the validation-only app's disabled server path.
        app.onNodeWithText(string(R.string.check_required)).assertIsDisplayed()
        invalidDate.assertDoesNotExist()
        app.runOnIdle { assertEquals(0, completions) }
    }

    @Test
    fun applyingSearchKeepsArabicAndQueryPunctuationTogetherAndBackRestoresBrowse() {
        openBrowse()
        val query = "علم النفس + CBT & النوم"
        val verticalScroll = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        val list = app.onNode(hasScrollToIndexAction() and verticalScroll)
        list.performScrollToNode(hasSetTextAction())
        app.onNode(hasSetTextAction()).performTextReplacement(query)
        val apply = string(R.string.apply_filters)
        list.performScrollToNode(hasText(apply))
        app.onNodeWithText(apply).performClick()

        app.activityRule.scenario.onActivity { activity ->
            val screen = ViewModelProvider(activity)[AppViewModel::class.java].state.value
            val path = Uri.parse(screen.screen.path)
            assertEquals("events/", path.path)
            assertEquals(query, path.getQueryParameter("q"))
            assertEquals("date", path.getQueryParameter("sort"))
            assertEquals(setOf("q", "sort"), path.queryParameterNames)
            assertEquals(1, screen.depth)
        }
        val rtl = app.activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        list.performTouchInput { if (rtl) swipeRight() else swipeLeft() }
        app.activityRule.scenario.onActivity { activity ->
            assertEquals("services", ViewModelProvider(activity)[AppViewModel::class.java].state.value.screen.title)
        }
        app.onNodeWithText(string(R.string.events)).performClick()
        app.activityRule.scenario.onActivity { activity ->
            val screen = ViewModelProvider(activity)[AppViewModel::class.java].state.value
            assertEquals(query, Uri.parse(screen.screen.path).getQueryParameter("q"))
        }
        app.onNodeWithContentDescription(string(R.string.back)).performClick()
        app.onNodeWithText(string(R.string.services)).assertIsDisplayed()
    }

    @Test
    fun guestRegistrationsOfferSignInAndLeaveLoginDisabledUntilBothFieldsAreFilled() {
        openBrowse()
        app.onNodeWithText(string(R.string.registrations)).performClick()
        val gate = string(R.string.signin_to_view)
        app.waitUntil(5_000) { app.onAllNodesWithText(gate).fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText(gate).assertIsDisplayed()
        app.onNodeWithText(string(R.string.login)).performClick()

        val submit = app.onNode(hasText(string(R.string.login)) and hasClickAction())
        submit.performScrollTo().assertIsNotEnabled()
        app.onNode(hasText(string(R.string.email)) and hasSetTextAction())
            .performScrollTo().performTextReplacement("reader@example.org")
        submit.assertIsNotEnabled()
        app.onNode(hasText(string(R.string.password)) and hasSetTextAction())
            .performScrollTo().performTextReplacement("reader password")
        submit.performScrollTo().assertIsEnabled()
        app.onNodeWithContentDescription(string(R.string.show_password)).performScrollTo().performClick()
        app.onNodeWithContentDescription(string(R.string.hide_password)).assertIsDisplayed()
        app.onNodeWithContentDescription(string(R.string.back)).performClick()
        app.waitUntil(5_000) { app.onAllNodesWithText(gate).fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText(gate).assertIsDisplayed()
    }

    @Test
    fun registrationActionsFollowWaitlistReconfirmationAndCancellationStates() {
        awaitStartup()
        val state = mutableStateOf("waitlisted")
        var opens = 0
        var cancellations = 0
        var reconfirmations = 0
        app.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MunassiqTheme(dark = false) {
                    RegistrationCard("Clinical teaching", state.value, onOpen = { opens++ },
                        onCancel = { cancellations++ }, onReconfirm = { reconfirmations++ })
                }
            }
        }
        val reconfirm = app.onNodeWithText(string(R.string.reconfirm))
        val cancel = app.onNodeWithText(string(R.string.cancel_registration))
        app.onNodeWithText(string(R.string.waitlisted)).assertIsDisplayed()
        reconfirm.assertDoesNotExist()
        cancel.assertIsDisplayed()

        app.runOnIdle { state.value = "pending_reconfirm" }
        reconfirm.performClick()
        cancel.performClick()
        app.runOnIdle {
            assertEquals(1, reconfirmations)
            assertEquals(1, cancellations)
            assertEquals(0, opens)
            state.value = "cancelled"
        }
        reconfirm.assertDoesNotExist()
        cancel.assertDoesNotExist()
        app.onNodeWithText(string(R.string.open_details)).performClick()
        app.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun optionalCityCanBeClearedWhenTheReferenceLookupIsUnavailable() {
        awaitStartup()
        val city = mutableStateOf("42")
        app.activityRule.scenario.onActivity { activity ->
            val model = ViewModelProvider(activity)[AppViewModel::class.java]
            activity.setContent {
                MunassiqTheme(dark = false) {
                    ReferencePicker(model, stringResource(R.string.city_id), city.value, "cities/?country=5",
                        optional = true) { city.value = it }
                }
            }
        }
        val retry = string(R.string.retry)
        app.waitUntil(5_000) { app.onAllNodesWithText(retry).fetchSemanticsNodes().isNotEmpty() }
        app.onNodeWithText(retry).assertIsDisplayed().performClick()
        app.onNodeWithText("42").assertIsDisplayed().performClick()
        val none = string(R.string.none)
        app.onNodeWithText(none).performClick()
        app.onNodeWithText("42").assertDoesNotExist()
        app.runOnIdle { assertEquals("", city.value) }
    }

    private fun openBrowse() {
        awaitStartup()
        val start = string(R.string.get_started)
        if (app.onAllNodesWithText(start).fetchSemanticsNodes().isNotEmpty()) {
            app.onNodeWithText(start).performClick()
        }
    }

    private fun awaitStartup() {
        val anyContent = androidx.compose.ui.test.SemanticsMatcher("startup content") { true }
        app.waitUntil(12_000) {
            app.onAllNodes(anyContent).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    private fun string(id: Int) = app.activity.getString(id)
}
