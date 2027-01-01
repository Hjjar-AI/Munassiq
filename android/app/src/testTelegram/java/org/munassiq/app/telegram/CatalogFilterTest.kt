package org.munassiq.app.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.munassiq.app.ui.DayHours
import org.munassiq.app.ui.nextHours
import org.munassiq.app.ui.openReminders
import org.munassiq.app.ui.reminderAhead
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

class CatalogFilterTest {
    private val now = Instant.parse("2026-12-21T08:00:00Z")
    private val soon = Listing("soon", ListingKind.EVENT, title = "Clinical interviews", start = now.plusSeconds(3600),
        categoryIds = setOf("training"), speaker = "د. لينا")
    private val later = Listing("later", ListingKind.EVENT, title = "إدارة القلق", start = now.plusSeconds(9 * 86400), mapPin = MapPin(33.5, 36.3))
    private val past = Listing("past", ListingKind.EVENT, title = "Archived seminar", start = now.minusSeconds(86400), end = now.minusSeconds(80000))
    private val events = listOf(later, past, soon)

    private fun ids(filter: CatalogFilter, archive: Boolean = false, bookmarks: Set<String> = emptySet()) =
        matchingListings(events, filter, bookmarks, now, archive).map(Listing::id)

    @Test
    fun serviceTypeAndNormalizedPublicContactsNarrowSearch() {
        val clinic = Listing("clinic", ListingKind.SERVICE, title = "Clinic", serviceType = ServiceType.CLINIC,
            categoryIds = setOf("therapy"), contacts = listOf("tel:+963 11 1234567"))
        val office = Listing("office", ListingKind.SERVICE, title = "Office", serviceType = ServiceType.CONTACT)
        val categories = listOf(Category("therapy", "علاج نفسي"))
        fun results(filter: CatalogFilter) = matchingListings(listOf(clinic, office), filter, emptySet(), now, false, categories)
        assertEquals(listOf(clinic), results(CatalogFilter(query = "(١١) ١٢٣")))
        assertEquals(listOf(clinic), results(CatalogFilter(query = "علاج")))
        assertEquals(listOf(office), results(CatalogFilter(serviceType = ServiceType.CONTACT)))
    }

    @Test
    fun widgetsRefreshAtTheNextMorningOrEveningInDeviceTime() {
        val zone = ZoneId.of("America/New_York")
        assertEquals(Instant.parse("2026-03-07T13:00:00Z"),
            nextWidgetRefresh(Instant.parse("2026-03-07T12:59:00Z"), zone))
        assertEquals(Instant.parse("2026-03-07T23:00:00Z"),
            nextWidgetRefresh(Instant.parse("2026-03-07T13:00:00Z"), zone))
        assertEquals(Instant.parse("2026-03-08T12:00:00Z"),
            nextWidgetRefresh(Instant.parse("2026-03-07T23:00:00Z"), zone))
    }

    @Test
    fun widgetsUseOnlyFuturePublishedEventsAndFilterSavedByBookmark() {
        val workspace = Workspace(
            published = Snapshot("widget", published = now,
                listings = listOf(later, past, soon, soon.copy(id = "clinic", kind = ListingKind.SERVICE)),
                rota = ownerRota()),
            bookmarks = setOf(later.id, past.id, "clinic"))
        assertEquals(listOf(soon, later), widgetEvents(workspace, saved = false, now = now))
        assertEquals(listOf(later), widgetEvents(workspace, saved = true, now = now))
    }

    @Test
    fun eventsComeInDateOrderAndTheArchiveStartsWithTheLatest() {
        assertEquals(listOf("past", "soon", "later"), ids(CatalogFilter()))
        assertEquals(listOf("later", "soon", "past"), ids(CatalogFilter(), archive = true))
    }

    @Test
    fun everyFilterNarrowsTheListAndIsCounted() {
        assertEquals(listOf("later"), ids(CatalogFilter(query = "ادارة")))
        assertEquals(listOf("soon"), ids(CatalogFilter(query = "لينا")))
        assertEquals(listOf("later"), ids(CatalogFilter(hasMap = true)))
        assertEquals(listOf("soon"), ids(CatalogFilter(category = "training")))
        assertEquals(listOf("soon"), ids(CatalogFilter(period = "today")))
        assertEquals(listOf("past"), ids(CatalogFilter(savedOnly = true), bookmarks = setOf("past")))
        // The search box is always visible, so only the controls inside the sheet are counted.
        assertEquals(2, CatalogFilter(query = "x", period = "week", hasMap = true).count)
    }

    @Test
    fun dateFiltersIncludeEventsAlreadyInProgressAtTheStartOfThePeriod() {
        val midnight = Instant.parse("2026-12-18T21:00:00Z")
        val crossing = soon.copy(start = midnight.minusSeconds(1800), end = midnight.plusSeconds(1800))
        val endingAtMidnight = soon.copy(id = "ends", start = midnight.minusSeconds(1800), end = midnight)
        val midnightStart = soon.copy(id = "starts", start = midnight, end = null)
        for (period in listOf("today", "week")) {
            assertEquals(listOf(crossing, midnightStart), matchingListings(
                listOf(endingAtMidnight, midnightStart, crossing), CatalogFilter(period = period), emptySet(), midnight, false))
        }
    }

    @Test
    fun overnightHoursSplitAcrossTheWeekAndRejectOverlapOnTheNextDay() {
        val ranges = mapOf(DayOfWeek.SUNDAY to listOf(DayHours(1200, 120)))
        val hours = ServiceHours("Asia/Damascus", splitWeeklyHours(ranges))
        hours.validate()
        assertEquals(listOf(HoursWindow(1200, 1440)), hours.weekly[DayOfWeek.SUNDAY])
        assertEquals(listOf(HoursWindow(0, 120)), hours.weekly[DayOfWeek.MONDAY])
        assertTrue(hours.isOpen(Instant.parse("2026-12-20T22:00:00Z")))
        assertFalse(hours.isOpen(Instant.parse("2026-12-20T23:00:00Z")))

        val overlapping = splitWeeklyHours(ranges + (DayOfWeek.MONDAY to listOf(DayHours(60, 180))))
        assertTrue(runCatching { ServiceHours("Asia/Damascus", overlapping).validate() }.isFailure)
    }

    @Test
    fun cityMatchesLocationWordsWithArabicNormalization() {
        val listings = listOf(
            soon.copy(location = "المركز، اللَّاذِقِيَّة"),
            later.copy(location = "ريف اللاذقية الجديدة"),
            past.copy(location = "Online", description = "اللاذقية")
        )
        val filter = CatalogFilter(city = "  اللاذقية ")
        assertEquals(listOf("soon", "later"), matchingListings(listings, filter, emptySet(), now, false).map(Listing::id))
        assertEquals(emptyList<Listing>(), matchingListings(listings, filter.copy(city = "لاذق"), emptySet(), now, false))
    }

    @Test
    fun openNowUsesPublishedHoursAndCombinesWithCity() {
        val hours = ServiceHours("Asia/Damascus", mapOf(DayOfWeek.MONDAY to listOf(HoursWindow(660, 720))))
        val clinic = Listing("clinic", ListingKind.SERVICE, title = "Clinic", location = "Centre · Damascus", hours = hours)
        val listings = listOf(clinic, clinic.copy(id = "unknown", hours = null), clinic.copy(id = "other", location = "Aleppo"))
        val filter = CatalogFilter(city = "damascus", openNow = true)
        assertEquals(2, filter.count)
        assertEquals(listOf(clinic), matchingListings(listings, filter, emptySet(), now, false))
        assertTrue(matchingListings(listings, filter, emptySet(), now.minusSeconds(1), false).isEmpty())
        assertTrue(matchingListings(listings, filter, emptySet(), now.plusSeconds(3600), false).isEmpty())
    }

    @Test
    fun nextOpeningUsesTheServiceDayAndSkipsMissingLocalHours() {
        val hours = ServiceHours("America/Los_Angeles", mapOf(
            DayOfWeek.SATURDAY to listOf(HoursWindow(1200, 1260)),
            DayOfWeek.SUNDAY to listOf(HoursWindow(120, 150), HoursWindow(165, 240))
        ))
        val saturday = Instant.parse("2026-03-08T03:00:00Z")
        assertEquals(Instant.parse("2026-03-08T04:00:00Z"), hours.nextOpening(saturday)?.toInstant())
        val beforeClockChange = Instant.parse("2026-03-08T09:00:00Z")
        assertEquals(Instant.parse("2026-03-08T10:00:00Z"), hours.nextOpening(beforeClockChange)?.toInstant())
    }

    @Test
    fun savedListingsPutComingEventsFirstAndFinishedOnesLast() {
        val clinic = Listing("clinic", ListingKind.SERVICE, title = "عيادة")
        val older = past.copy(id = "older", start = now.minusSeconds(9 * 86400), end = null)
        assertEquals(listOf("soon", "later", "clinic", "past", "older"),
            savedOrder(listOf(older, clinic, later, past, soon), now).map(Listing::id))
    }

    @Test
    fun unpublishedChangesReplaceAndRemovePublishedListings() {
        val snapshot = Snapshot("draft", published = now, listings = events, rota = ownerRota())
        val draft = Draft(snapshot.id, mapOf("past" to null, "soon" to soon.copy(title = "Revised"), "new" to soon.copy(id = "new")))
        val shown = currentListings(snapshot, draft, ListingKind.EVENT).associateBy(Listing::id)
        assertEquals(setOf("later", "soon", "new"), shown.keys)
        assertEquals("Revised", shown.getValue("soon").title)
        assertTrue(currentListings(snapshot, draft, ListingKind.SERVICE).isEmpty())
    }

    @Test
    fun remindersThatHavePassedAreNotOffered() {
        val presets = listOf(15, 60, 1440)
        assertEquals(listOf(15, 60), openReminders(presets, null, now.plusSeconds(3 * 3600), now))
        // The saved choice stays visible even when it can no longer arrive, or is not one of the presets.
        assertEquals(listOf(15, 60, 1440), openReminders(presets, 1440, now.plusSeconds(3 * 3600), now))
        assertEquals(listOf(15, 45, 60), openReminders(presets, 45, now.plusSeconds(3 * 3600), now))
        assertEquals(emptyList<Int>(), openReminders(presets, null, now.plusSeconds(600), now))
        assertEquals(presets, openReminders(presets, null, null, now))
    }

    @Test
    fun aReminderIsOverFromItsOwnMinuteOnAndNeverInSettings() {
        val start = now.plusSeconds(3600)
        assertTrue(reminderAhead(59, start, now))
        assertFalse(reminderAhead(60, start, now))
        // An event that was moved closer can leave its reminder behind.
        assertFalse(reminderAhead(1440, start, now))
        assertTrue(reminderAhead(1440, null, now))
    }

    @Test
    fun aNewRangeOfHoursNeverOverlapsTheOnesAlreadyThere() {
        assertEquals(DayHours(540, 1020), nextHours(emptyList(), endOfDay = true))
        assertEquals(DayHours(720, 840), nextHours(listOf(DayHours(540, 720)), endOfDay = true))
        assertEquals(DayHours(720, 780), nextHours(listOf(DayHours(540, 720), DayHours(780, 1080)), endOfDay = true))
        // Open from 22:00 to 02:00: the evening is taken, the morning is free.
        assertEquals(DayHours(540, 660), nextHours(listOf(DayHours(1320, 120)), endOfDay = false))
        assertNull(nextHours(listOf(DayHours(0, 1440)), endOfDay = true))
    }
}
