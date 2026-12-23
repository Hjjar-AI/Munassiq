package org.munassiq.app.ui

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.munassiq.app.R
import java.time.DayOfWeek
import java.time.Instant
import java.util.Locale

/** What the app says about API rows. The website follows the same rules in backend/dashboard/cards.py. */
@RunWith(AndroidJUnit4::class)
class BackendEventRulesTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext.let { app ->
        app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("ar-u-nu-latn")) })
    }
    private val now = Instant.parse("2026-12-21T08:00:00Z")

    private fun date(id: Long, start: Instant, minutes: Long = 90) = JSONObject().put("id", id).put("starts_at", start.toString())
        .put("ends_at", start.plusSeconds(minutes * 60).toString()).put("time_zone", "Asia/Damascus").put("cancellation_cutoff_minutes", 60)

    @Test
    fun eventTimesUseTheEventsOwnZoneAndNeverADash() {
        val words = EventDate(date(1, Instant.parse("2026-12-24T21:30:00Z"))).words(context)
        // 21:30 UTC is already the next day in Damascus.
        assertTrue(words, words.contains("25") && !words.contains("24"))
        assertFalse(words, words.contains('—') || words.contains('–'))
    }

    @Test
    fun theServersClockWinsOverOutdatedRulesOnThePhone() {
        // As if this phone still believed that New York is six hours behind in December.
        val start = Instant.parse("2026-12-24T15:30:00Z")
        val served = date(1, start).put("time_zone", "America/New_York")
        assertEquals("2026-12-24T10:30", EventDate(served).let { it.start!!.atZone(it.zone).toLocalDateTime().toString() })
        served.put("event_local_start", "2026-12-24T09:30:00-06:00")
        assertEquals("2026-12-24T09:30", EventDate(served).let { it.start!!.atZone(it.zone).toLocalDateTime().toString() })
    }

    @Test
    fun aSeriesShowsItsNextDateAndSaysWhenItIsOverOrCancelled() {
        val series = JSONObject().put("occurrences", JSONArray().put(date(1, now.minusSeconds(86400)))
            .put(date(2, now.plusSeconds(86400)).put("cancelled", true)).put(date(3, now.plusSeconds(2 * 86400))).put(date(4, now.plusSeconds(9 * 86400))))
        val dates = eventDates(series)
        assertEquals(3L, mainDate(dates, now)?.id)
        assertNull(eventState(dates, now))
        assertEquals(R.string.finished, eventState(dates.take(1), now)?.first)
        assertEquals(R.string.cancelled, eventState(dates.drop(1).take(1), now)?.first)
    }

    @Test
    fun registrationButtonsDisappearWhenTheirDeadlineHasPassed() {
        val event = EventDate(date(1, now.plusSeconds(2 * 3600)))
        val held = JSONObject().put("id", 7).put("state", "registered")
        assertTrue(registrationNote(context, held, event, now).cancel)
        assertFalse(registrationNote(context, held, event, now.plusSeconds(3601)).cancel)

        val pending = JSONObject().put("id", 8).put("state", "pending_reconfirm").put("reconfirm_deadline", now.plusSeconds(600).toString())
        val open = registrationNote(context, pending, event, now)
        assertTrue(open.reconfirm && open.text.contains(event.moment(context, now.plusSeconds(600))))
        assertFalse(registrationNote(context, pending, event, now.plusSeconds(601)).reconfirm)

        // A seat that is already held cannot be registered again; a cancelled one can.
        assertFalse(EventDate(date(1, now.plusSeconds(7200)).put("registration", held)).canRegister(now))
        assertTrue(EventDate(date(1, now.plusSeconds(7200)).put("registration", JSONObject().put("state", "cancelled"))).canRegister(now))
    }

    @Test
    fun filtersSurviveTheirOwnAddress() {
        val filters = BrowseFilters("النفس + CBT & النوم", country = "5", category = "2", sort = "price", currency = "1", openNow = true)
        assertEquals(filters, BrowseFilters.of(filters.path("services"), "services"))
        assertEquals(4, filters.count)
        assertEquals(BrowseFilters(sort = "date"), BrowseFilters.of("events/", "events"))
        assertEquals(setOf("sort"), Uri.parse(BrowseFilters().path("services")).queryParameterNames)
    }

    @Test
    fun aSearchCanHaveSeveralWordsAndIsSentWithoutTheSpacesAroundIt() {
        // The field shows the draft after every key, so the space before the second word has to survive.
        val typing = BrowseFilters.of(BrowseFilters("علم ", sort = "date").path("events"), "events")
        assertEquals("علم ", typing.query)
        assertEquals("علم النفس", typing.copy(query = typing.query + "النفس ").tidy.query)
        assertEquals(BrowseFilters("علم", sort = "date"), typing.tidy)
    }

    @Test
    fun workingHoursKeepOvernightRangesAndTheApisDayNumbers() {
        val rows = JSONArray().put(JSONObject().put("day", 5).put("start", "22:00").put("end", "02:00"))
            .put(JSONObject().put("day", 0).put("start", "09:00").put("end", "17:00"))
        val hours = weeklyHours(rows)
        assertEquals(listOf(DayHours(22 * 60, 2 * 60)), hours[DayOfWeek.SATURDAY])
        assertEquals(rows.toString(), hoursJson(hours).toString())
    }

    @Test
    fun publishedEventsLeaveTheirDatesToReschedulingWhichKeepsTheLength() {
        val published = NativeForms.content("event", 3, JSONObject().put("title", "Clinical interviews"), scheduled = 9)
        assertTrue(published.fields.none { it.key in listOf("starts_at", "duration_minutes", "time_zone", "recurrence", "occurrence_count") })
        assertTrue(published.link?.path.orEmpty().startsWith("occurrences/9/"))
        assertEquals("new_event", NativeForms.content("event").title)

        val reschedule = NativeForms.reschedule(EventDate(date(9, Instant.parse("2026-12-24T15:30:00Z")))).initial
        assertEquals("2026-12-24T18:30", reschedule.getString("starts_at"))
        assertEquals(90, reschedule.getInt("duration_minutes"))
        assertEquals("Asia/Damascus", reschedule.getString("time_zone"))
    }
}
