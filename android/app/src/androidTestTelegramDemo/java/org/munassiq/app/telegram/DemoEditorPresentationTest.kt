package org.munassiq.app.telegram

import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.munassiq.app.R
import org.munassiq.app.ui.MunassiqTheme
import java.time.Instant

class DemoEditorPresentationTest {
    @get:Rule val app = createAndroidComposeRule<TelegramActivity>()

    private val service = Listing(
        kind = ListingKind.SERVICE,
        title = "Fixture library",
        description = "Original description",
        location = "Existing place"
    )

    @Test
    fun malformedCoordinatesBlockSaveAndClearingThemRecovers() {
        var saved: Listing? = null
        render(service.copy(mapPin = MapPin(33.5, 36.3)), save = { saved = it })
        val pin = field(R.string.tg_pin_input)
        pin.performScrollTo().performTextReplacement("91, 36")
        save().performClick()
        app.runOnIdle { assertNull(saved) }
        app.onNodeWithText(string(R.string.tg_map_coordinates_invalid)).performScrollTo()
        pin.performScrollTo().performTextReplacement("")
        save().performClick()
        app.runOnIdle {
            assertEquals("Fixture library", saved?.title)
            assertNull(saved?.mapPin)
        }
    }

    @Test
    fun contactAndDescriptionLineBreaksSurviveSave() {
        var saved: Listing? = null
        render(service, save = { saved = it })
        field(R.string.description).performScrollTo().performTextReplacement("First line\nSecond line")
        field(R.string.tg_contacts_hint).performScrollTo()
            .performTextReplacement("+963123456789\ncontact@example.com\n+963123456789")
        save().performClick()
        app.runOnIdle {
            assertEquals("First line\nSecond line", saved?.description)
            assertEquals(listOf("tel:+963123456789", "mailto:contact@example.com"), saved?.contacts)
        }
    }

    @Test
    fun filteringOfflinePlacesHandlesNoMatchesAndLeavesPinUnchanged() {
        var saved: Listing? = null
        val oldPin = MapPin(33.5, 36.3)
        render(service.copy(mapPin = oldPin),
            places = listOf("North library", "South library", "North library"), save = { saved = it })
        app.onNodeWithText(string(R.string.tg_choose_existing_place)).performScrollTo().performClick()
        val search = app.onNode(hasContentDescription(string(R.string.search)) and hasSetTextAction())
        search.performTextReplacement("no match here")
        app.onNodeWithText(string(R.string.tg_no_places)).assertExists()
        search.performTextReplacement("North")
        app.onNodeWithText("South library").assertDoesNotExist()
        app.onNodeWithText("North library").performClick()
        save().performClick()
        app.runOnIdle {
            assertEquals("North library", saved?.location)
            assertEquals(oldPin, saved?.mapPin)
        }
    }

    @Test
    fun endBeforeStartCannotSaveAnEvent() {
        var saved: Listing? = null
        val initial = service.copy(kind = ListingKind.EVENT, start = Instant.parse("2026-12-31T12:00:00Z"),
            end = Instant.parse("2026-12-31T13:00:00Z"))
        render(initial, save = { saved = it })
        // The second date field controls the end. Use its manual entry mode.
        val controls = app.onAllNodesWithText(string(R.string.type_manually))
        controls[1].performScrollTo().performClick()
        val end = field(R.string.tg_date_end)
        end.performScrollTo().performTextReplacement("2026-12-31 14:00")
        save().performClick()
        app.runOnIdle { assertNull(saved) }
        end.performScrollTo().performTextReplacement("2026-12-31 17:00")
        save().performClick()
        app.runOnIdle { assertEquals(Instant.parse("2026-12-31T14:00:00Z"), saved?.end) }
    }

    private fun render(original: Listing, places: List<String> = emptyList(), save: (Listing) -> Unit) {
        app.awaitText(string(R.string.app_name))
        app.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MunassiqTheme(dark = false) {
                    TelegramListingEditor(original, original.kind, duplicate = false, categories = emptyList(),
                        busy = false, canSave = true, places = places, map = { null }, demo = true,
                        onDirty = {}, onSave = save)
                }
            }
        }
    }

    private fun field(resource: Int) = app.onNode(hasSetTextAction() and hasText(string(resource)))
    private fun save() = app.onNodeWithText(string(R.string.tg_save_draft))
    private fun string(id: Int) = app.activity.getString(id)
}
