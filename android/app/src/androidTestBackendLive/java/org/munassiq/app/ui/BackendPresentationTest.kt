package org.munassiq.app.ui

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.munassiq.app.BuildConfig
import org.munassiq.app.MainActivity
import org.munassiq.app.R

class BackendPresentationTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun validationSettingsShowsCreditsAndReturnsToBrowse() {
        awaitStartup()
        assertTrue(BuildConfig.IS_VALIDATION)
        val start = string(R.string.get_started)
        if (app.onAllNodesWithText(start).fetchSemanticsNodes().isNotEmpty()) {
            app.onNodeWithText(start).performClick()
        }
        app.onNodeWithContentDescription(string(R.string.settings)).performClick()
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
                        ListingCard(JSONObject(), JSONObject(), "Organizer listing", "events", "events",
                            onOpen = { opens++ }, onEdit = { edits++ })
                        ListingCard(JSONObject(), JSONObject(), "Reader listing", "services", "services",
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

    private fun awaitStartup() {
        val anyContent = androidx.compose.ui.test.SemanticsMatcher("startup content") { true }
        app.waitUntil(12_000) {
            app.onAllNodes(anyContent).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    private fun string(id: Int) = app.activity.getString(id)
}
