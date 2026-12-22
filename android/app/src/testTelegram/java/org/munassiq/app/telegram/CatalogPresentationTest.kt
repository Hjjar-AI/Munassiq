package org.munassiq.app.telegram

import org.junit.Assert.*
import org.junit.Test
import org.munassiq.app.ui.catalogCalendarDate
import org.munassiq.app.ui.catalogClock
import org.munassiq.app.ui.catalogDateTime
import org.munassiq.app.ui.catalogHijri
import org.munassiq.app.ui.technicalText
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

class CatalogPresentationTest {
    @Test
    fun damascusWeekIncludesFridayAndResetsSaturday() {
        val saturday = LocalDate.of(2026, 12, 19)
        assertTrue(sameCatalogWeek(saturday, saturday))
        assertTrue(sameCatalogWeek(saturday, saturday.plusDays(6)))
        assertFalse(sameCatalogWeek(saturday.minusDays(1), saturday))
        assertFalse(sameCatalogWeek(saturday.plusDays(7), saturday))
    }

    @Test
    fun damascusWeekCanCrossTheGregorianYear() {
        val friday = LocalDate.of(2027, 1, 1)
        assertTrue(sameCatalogWeek(LocalDate.of(2026, 12, 26), friday))
        assertFalse(sameCatalogWeek(LocalDate.of(2027, 1, 2), friday))
    }

    @Test
    fun archiveDelayUsesDamascusMidnightAndDoesNotArchiveUndatedServices() {
        val end = Instant.parse("2026-12-31T20:30:00Z")
        val event = Listing(kind = ListingKind.EVENT, start = end.minusSeconds(3600), end = end)
        assertEquals(end, archiveAt(event, -1))
        assertEquals(Instant.parse("2026-12-31T21:00:00Z"), archiveAt(event, 0))
        assertEquals(Instant.parse("2027-01-02T21:00:00Z"), archiveAt(event, 2))
        assertNull(archiveAt(Listing(kind = ListingKind.SERVICE), 0))
    }

    @Test
    fun openNowHandlesSplitHoursAndTheEndOfTheDay() {
        val hours = ServiceHours("Asia/Damascus", mapOf(DayOfWeek.FRIDAY to listOf(
            HoursWindow(8 * 60, 12 * 60),
            HoursWindow(18 * 60, 1440)
        )))
        hours.validate()
        val noon = Instant.parse("2026-12-18T09:00:00Z")
        val midnight = Instant.parse("2026-12-18T21:00:00Z")
        assertTrue(hours.isOpen(noon.minusSeconds(1)))
        assertFalse(hours.isOpen(noon))
        assertTrue(hours.isOpen(midnight.minusSeconds(1)))
        assertFalse(hours.isOpen(midnight))
    }

    @Test
    fun overlappingHoursFailButAdjacentRangesAreAccepted() {
        val day = DayOfWeek.SATURDAY
        val adjacent = ServiceHours("Asia/Damascus", mapOf(day to listOf(HoursWindow(540, 600), HoursWindow(600, 660))))
        adjacent.validate()
        assertThrows(CatalogFailure::class.java) {
            adjacent.copy(weekly = mapOf(day to listOf(HoursWindow(540, 620), HoursWindow(600, 660)))).validate()
        }
        assertThrows(CatalogFailure::class.java) { adjacent.copy(zone = "Unknown/Area").validate() }
    }

    @Test
    fun ongoingHasAnExclusiveEndAndRequiresBothDates() {
        val starts = Instant.parse("2026-12-19T05:00:00Z")
        val ends = starts.plusSeconds(1800)
        val listing = Listing(kind = ListingKind.EVENT, start = starts, end = ends)
        assertFalse(listing.isOngoing(starts.minusSeconds(1)))
        assertTrue(listing.isOngoing(starts))
        assertTrue(listing.isOngoing(ends.minusSeconds(1)))
        assertFalse(listing.isOngoing(ends))
        assertFalse(listing.copy(end = null).isOngoing(starts))
        assertFalse(listing.copy(kind = ListingKind.SERVICE).isOngoing(starts))
    }

    @Test
    fun arabicSearchHandlesCombiningMarksDifferentAlefsAndDigits() {
        assertEquals(catalogSearchKey("إدارة ١٢"), catalogSearchKey("ادَارة 12"))
        assertEquals(catalogSearchKey("مَسْؤُول"), catalogSearchKey("مسؤول"))
        assertTrue(catalogSearchKey("  ").isBlank())
    }

    @Test
    fun bilingualDateDisplayUsesWesternDigitsWithDistinctLocalizedText() {
        val time = LocalDateTime.of(2026, 12, 31, 23, 45)
        val english = catalogDateTime(time, Locale.US)
        val arabic = catalogDateTime(time, Locale.forLanguageTag("ar"))
        assertTrue(english.contains("2026"))
        assertTrue(arabic.contains("2026"))
        assertTrue(arabic.none { it in '٠'..'٩' })
        assertNotEquals(english, arabic)
        val hijri = catalogHijri(time.toLocalDate(), Locale.forLanguageTag("ar"))
        assertTrue(hijri.isNotBlank())
        assertTrue(hijri.any { it in '0'..'9' })
    }

    @Test
    fun directionIsolationPreservesTheUnderlyingTechnicalText() {
        val raw = "+963 11 123 4567"
        val isolated = technicalText(raw)
        assertEquals('\u2066', isolated.first())
        assertEquals('\u2069', isolated.last())
        assertEquals(raw, isolated.drop(1).dropLast(1))
    }

    @Test
    fun arabicEventDatesKeepTheDayAndTheTimePeriodTogether() {
        val arabic = Locale.forLanguageTag("ar")
        val date = LocalDate.of(2026, 1, 5)
        assertEquals("5 يناير 2026", catalogCalendarDate(date, arabic))
        assertEquals("\u2067\u20661:00\u2069\u00a0م\u2069", catalogClock(LocalTime.of(13, 0), arabic, false))
        assertEquals("\u2067\u206612:00\u2069\u00a0ص\u2069", catalogClock(LocalTime.MIDNIGHT, arabic, false))
        assertEquals("\u206613:00\u2069", catalogClock(LocalTime.of(13, 0), arabic, true))
        assertEquals("\u206612:00\u00a0PM\u2069", catalogClock(LocalTime.NOON, Locale.US, false))
    }

    @Test
    fun dottedLectureNumbersStayLeftToRightInEveryTitlePosition() {
        val titles = listOf(
            "5.1.4 النوم والصحة النفسية", "5.1.4 Clinical interviews",
            "الموافقة (5.1.4) والسرية", "Mental Health Assessment (5.1.4) in Older Adults",
            "قراءة الأبحاث 5.1.4", "Clinical interviews 5.1.4"
        )
        for (title in titles) {
            assertEquals(title.replace("5.1.4", "\u20665.1.4\u2069"), telegramListingTitle(title))
        }
        assertEquals("\u20665.1.4\u2069 and \u20665.1.5\u2069", telegramListingTitle("5.1.4 and 5.1.5"))
        assertEquals("Workshop A5.1.4", telegramListingTitle("Workshop A5.1.4"))
    }

    @Test
    fun projectedPointRemainsStableAcrossTheAntimeridian() {
        val frame = MapViewport.around(MapPin(33.5, 179.9999))
        val selected = frame.pin(0.75, 0.25)
        assertTrue(selected.longitude < 0)
        assertEquals(0.75, frame.position(selected).first, 0.000001)
        assertEquals(0.25, frame.position(selected).second, 0.000001)
    }
}
