package org.munassiq.app.telegram

import androidx.activity.compose.setContent
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.munassiq.app.R
import org.munassiq.app.ui.MunassiqTheme
import java.time.DayOfWeek
import java.time.Instant
import java.time.format.TextStyle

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

    @Test
    fun copyingSplitHoursReplacesOnlySelectedDays() {
        val source = listOf(HoursWindow(540, 720), HoursWindow(840, 1080))
        val other = listOf(HoursWindow(600, 660))
        val weekly = mapOf(DayOfWeek.SATURDAY to source, DayOfWeek.SUNDAY to other, DayOfWeek.MONDAY to other)
        var saved: Listing? = null
        render(service.copy(hours = ServiceHours("Asia/Damascus", weekly)), save = { saved = it })
        val locale = app.activity.resources.configuration.locales[0]
        fun day(day: DayOfWeek) = day.getDisplayName(TextStyle.FULL, locale)
        val confirm = app.onNodeWithText(string(R.string.confirm))
        val copy = app.onNodeWithText(string(R.string.copy_hours))
        val sundayChoice = app.onNode(hasText(day(DayOfWeek.SUNDAY)) and hasAnyAncestor(isDialog()))
        app.onNodeWithText(day(DayOfWeek.SATURDAY)).performScrollTo().performClick()
        copy.performScrollTo().performClick()
        confirm.assertIsNotEnabled()
        sundayChoice.performClick()
        app.onNodeWithText(string(R.string.cancel)).performClick()
        save().performClick()
        app.runOnIdle { assertEquals(weekly, saved?.hours?.weekly) }

        copy.performScrollTo().performClick()
        sundayChoice.performClick()
        confirm.performClick()
        save().performClick()
        app.runOnIdle {
            assertEquals(weekly + (DayOfWeek.SUNDAY to source), saved?.hours?.weekly)
            assertEquals("Asia/Damascus", saved?.hours?.zone)
        }
    }

    @Test
    fun servicePriceRequiresCurrencyAndNormalizesArabicDigits() {
        var saved: Listing? = null
        render(service, save = { saved = it })
        val price = field(R.string.tg_price)
        val currency = field(R.string.tg_currency)
        price.performScrollTo().performTextReplacement("٢٥.٥٠")
        save().performClick()
        app.runOnIdle { assertNull(saved) }

        currency.performScrollTo().performTextReplacement("usd")
        save().performClick()
        app.runOnIdle {
            assertEquals("25.50", saved?.price)
            assertEquals("USD", saved?.currency)
        }
        price.performScrollTo().performTextReplacement("")
        currency.performScrollTo().performTextReplacement("")
        save().performClick()
        app.runOnIdle {
            assertEquals("", saved?.price)
            assertEquals("", saved?.currency)
        }
    }

    @Test
    fun enteringOnlyAnEventStartFillsAnEndAcrossDamascusMidnight() {
        var saved: Listing? = null
        render(service.copy(kind = ListingKind.EVENT), save = { saved = it })
        val manual = app.onAllNodesWithText(string(R.string.type_manually))
        manual[0].performScrollTo().performClick()
        field(R.string.tg_date_start).performScrollTo().performTextReplacement("٢٠٢٦-١٢-٣١ ٢٣:٣٠")
        save().performClick()
        app.runOnIdle {
            assertEquals(Instant.parse("2026-12-31T20:30:00Z"), saved?.start)
            assertEquals(Instant.parse("2026-12-31T21:30:00Z"), saved?.end)
        }
    }

    @Test
    fun turningOffOptionalServiceDatesClearsThemEvenAfterInvalidInput() {
        var saved: Listing? = null
        val original = service.copy(start = Instant.parse("2026-12-31T12:00:00Z"))
        render(original, save = { saved = it })
        app.onAllNodesWithText(string(R.string.type_manually))[0].performScrollTo().performClick()
        val start = field(R.string.tg_date_start)
        start.performScrollTo().performTextReplacement("2026-02-30 12:00")
        save().performClick()
        app.runOnIdle { assertNull(saved) }

        app.onNodeWithText(string(R.string.tg_optional_dates)).performScrollTo().performClick()
        start.assertDoesNotExist()
        save().performClick()
        app.runOnIdle {
            assertEquals(original.title, saved?.title)
            assertNull(saved?.start)
            assertNull(saved?.end)
        }
    }

    @Test
    fun panningTheMapKeepsThePinUntilTheUserChoosesANewPoint() {
        val originalPin = MapPin(33.5, 36.3)
        var saved: Listing? = null
        render(service.copy(mapPin = originalPin), save = { saved = it })
        val picker = app.onNodeWithText(string(R.string.tg_pick_map))
        val east = app.onNodeWithText(string(R.string.tg_map_east))
        val accept = app.onNodeWithText(string(R.string.tg_use_pin))
        picker.performScrollTo().performClick()
        east.performScrollTo().performClick()
        accept.performScrollTo().performClick()
        field(R.string.tg_pin_input).assertTextContains("33.5, 36.3")
        save().performClick()
        app.runOnIdle { assertEquals(originalPin, saved?.mapPin) }

        picker.performScrollTo().performClick()
        east.performScrollTo().performClick()
        val map = app.onNode(hasContentDescription(string(R.string.tg_pick_map)))
        map.performScrollTo().performTouchInput { click(center) }
        accept.performScrollTo().performClick()
        save().performClick()
        val expected = MapViewport.around(MapViewport.around(originalPin).pin(1.5, 0.5)).pin(0.5, 0.5)
        app.runOnIdle {
            val pin = checkNotNull(saved?.mapPin)
            assertEquals(expected.latitude, pin.latitude, 0.00002)
            assertEquals(expected.longitude, pin.longitude, 0.00002)
        }
    }

    @Test
    fun restoredListingFormKeepsOriginalListingAndUnfinishedInput() {
        val original = service.copy(kind = ListingKind.EVENT, start = Instant.parse("2026-12-31T12:00:00Z"))
        val form = ListingForm(original).apply {
            description = "Unfinished changes"
            end = "invalid date still being typed"
        }
        val savedState = with(ListingForm.Saver) { SaverScope { true }.save(form) }
        val restored = requireNotNull(ListingForm.Saver.restore(requireNotNull(savedState)))

        assertEquals(original, restored.original)
        assertEquals("Unfinished changes", restored.description)
        assertEquals("invalid date still being typed", restored.end)
        assertEquals(true, restored.dirty)
        assertEquals(false, restored.valid)
    }

    private fun render(original: Listing, places: List<String> = emptyList(), save: (Listing) -> Unit) {
        app.awaitText(string(R.string.app_name))
        app.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                MunassiqTheme(dark = false) {
                    TelegramListingEditor(original, original.kind, duplicate = false, sourceId = original.id, categories = emptyList(),
                        busy = false, canSave = true, places = places, map = { _, _ -> null }, demo = true,
                        onDirty = {}, onSave = save)
                }
            }
        }
    }

    private fun field(resource: Int) = app.onNode(hasSetTextAction() and hasText(string(resource)))
    private fun save() = app.onNodeWithText(string(R.string.tg_save_draft))
    private fun string(id: Int) = app.activity.getString(id)
}
