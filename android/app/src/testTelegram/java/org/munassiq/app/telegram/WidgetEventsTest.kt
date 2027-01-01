package org.munassiq.app.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class WidgetEventsTest {
    private val now = Instant.parse("2026-12-21T08:00:00Z")
    private fun event(id: String, start: Long, end: Long? = null) =
        Listing(id, ListingKind.EVENT, start = now.plusSeconds(start), end = end?.let(now::plusSeconds))

    @Test
    fun ongoingEventsStayUntilTheyEnd() {
        val listings = listOf(event("later", 600), event("ended", -600, 0), event("running", -600, 300))
        val snapshot = Snapshot(project = "p", published = now, listings = listings, rota = Rota(emptyMap()))
        assertEquals(listOf("running", "later"), widgetEvents(Workspace(published = snapshot), false, now).map { it.id })
    }

    @Test
    fun redrawFollowsTheNextStartOrEnd() {
        assertEquals(now.plusSeconds(300), nextWidgetChange(listOf(event("running", -600, 300), event("later", 600)), now))
        assertNull(nextWidgetChange(emptyList(), now))
    }
}
