package org.munassiq.app.telegram

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LiveSchedulingTest {
    @Test
    fun unchangedReminderIsReusedAndReschedulingOrRemovingFavoriteUpdatesWork() = withScheduler { fixture ->
        val listing = fixture.listing
        val name = "telegram-reminder:${listing.id}"
        fixture.preferences.setFavoriteReminder(fixture.project, 30)
        fixture.preferences.applyFavoriteReminder(fixture.project, listing, fixture.now)
        fixture.sync()
        val first = fixture.work(name).single()
        assertEquals(WorkInfo.State.ENQUEUED, first.state)
        fixture.sync()
        assertEquals(first.id, fixture.work(name).single().id)

        val rescheduled = listing.copy(start = requireNotNull(listing.start).plus(1, ChronoUnit.DAYS))
        val updated = fixture.workspace.copy(published = fixture.snapshot.copy(listings = listOf(rescheduled)))
        fixture.sync(updated)
        val replacement = fixture.work(name).single()
        assertEquals(WorkInfo.State.ENQUEUED, replacement.state)
        assertNotEquals(first.id, replacement.id)
        assertTrue(replacement.nextScheduleTimeMillis > first.nextScheduleTimeMillis)

        fixture.sync(updated.copy(bookmarks = emptySet()))
        assertTrue(fixture.work(name).isEmpty())
    }

    @Test
    fun changingAlertCategoriesSeedsExistingEventsAndTurningAlertsOffCancelsPolling() = withScheduler { fixture ->
        val name = "telegram-catalog-alerts"
        fixture.preferences.setAlerts(fixture.project, 6, setOf("psychiatry"))
        fixture.sync()
        val first = fixture.work(name).single()
        fixture.sync()
        assertEquals(first.id, fixture.work(name).single().id)

        val other = fixture.listing.copy(id = "other", categoryIds = setOf("psychology"))
        fixture.preferences.setAlerts(fixture.project, 6, setOf("psychology"))
        fixture.sync(fixture.workspace.copy(published = fixture.snapshot.copy(listings = listOf(fixture.listing, other))))
        assertNotEquals(first.id, fixture.work(name).single().id)
        assertEquals(setOf(fixture.listing.id, other.id), fixture.seenEvents())

        fixture.preferences.setAlerts(fixture.project, 0, emptySet())
        fixture.sync()
        assertTrue(fixture.work(name).isEmpty())
    }

    @Test
    fun reminderWhoseLeadTimeHasPassedWaitsForANewFutureStart() = withScheduler { fixture ->
        val soon = fixture.listing.copy(start = fixture.now.plus(10, ChronoUnit.MINUTES))
        val name = "telegram-reminder:${soon.id}"
        val prior = fixture.workspace.copy(published = fixture.snapshot.copy(listings = listOf(soon)))
        fixture.preferences.reminder(fixture.project, soon.id, 30)
        fixture.sync(prior)
        assertTrue(fixture.work(name).isEmpty())

        fixture.sync(fixture.workspace)
        assertEquals(WorkInfo.State.ENQUEUED, fixture.work(name).single().state)
        fixture.preferences.reminder(fixture.project, soon.id, null)
        fixture.sync()
        assertTrue(fixture.work(name).isEmpty())
    }

    private fun withScheduler(block: (SchedulerFixture) -> Unit) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("$suffix-$name", mode)
        }
        val manager = WorkManager.getInstance(app)
        try {
            block(SchedulerFixture(context, manager))
        } finally {
            manager.cancelAllWorkByTag("telegram-catalog").result.get(10, TimeUnit.SECONDS)
            app.deleteSharedPreferences("$suffix-telegram-work")
            app.deleteSharedPreferences("$suffix-telegram-reader")
        }
    }

    private class SchedulerFixture(private val context: Context, private val manager: WorkManager) {
        val now = Instant.now()
        val project = UUID.randomUUID().toString()
        val preferences = TelegramPreferences(context)
        val listing = Listing(UUID.randomUUID().toString(), ListingKind.EVENT, title = "Clinical interviews",
            start = now.plus(2, ChronoUnit.DAYS), categoryIds = setOf("psychiatry"))
        val snapshot = Snapshot(project, published = now, listings = listOf(listing), rota = ownerRota())
        val workspace = Workspace(Connection(project, "", -1, ""), snapshot, bookmarks = setOf(listing.id))

        fun sync(state: Workspace = workspace) = syncTelegramNotifications(context, state)

        fun work(name: String) = manager.getWorkInfosForUniqueWork(name).get(10, TimeUnit.SECONDS)
            .filterNot { it.state.isFinished }

        fun seenEvents() = context.getSharedPreferences("telegram-work", Context.MODE_PRIVATE)
            .getStringSet("seen-events", emptySet()).orEmpty()
    }
}
