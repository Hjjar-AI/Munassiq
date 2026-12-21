package org.munassiq.app.telegram

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class CatalogAlertsTest {
    private val now = Instant.parse("2026-12-21T08:00:00Z")
    private val lecture = Listing("lecture", ListingKind.EVENT, title = "Clinical interviews",
        start = now.plusSeconds(1800), categoryIds = setOf("psychiatry", "clinical-training"))

    @Test
    fun alertsIncludeOngoingLecturesAndExcludeEndedOrUndatedListings() {
        val ongoing = lecture.copy(id = "ongoing", start = now.minusSeconds(600), end = now.plusSeconds(1))
        val ended = ongoing.copy(id = "ended", end = now)
        val instantEvent = lecture.copy(id = "at-start", start = now)
        val undated = lecture.copy(id = "undated", start = null)
        val service = lecture.copy(id = "service", kind = ListingKind.SERVICE)

        assertEquals(listOf(ongoing, lecture),
            newTelegramEvents(listOf(ongoing, ended, instantEvent, undated, service, lecture), emptySet(), emptySet(), now))
    }

    @Test
    fun selectedCategoriesMatchAnyCategoryAndKnownIdsDoNotAlertTwice() {
        val known = lecture.copy(id = "seen", title = "Updated lecture title")
        val other = lecture.copy(id = "other", categoryIds = setOf("psychology"))
        val uncategorized = lecture.copy(id = "uncategorized", categoryIds = emptySet())
        val listings = listOf(known, other, uncategorized, lecture)

        assertEquals(listOf(lecture),
            newTelegramEvents(listings, setOf(known.id), setOf("clinical-training"), now))
        assertEquals(listOf(other, uncategorized, lecture),
            newTelegramEvents(listings, setOf(known.id), emptySet(), now))
    }
}
