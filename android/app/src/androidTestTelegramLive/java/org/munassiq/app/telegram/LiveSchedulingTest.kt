package org.munassiq.app.telegram

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
    fun replacementRemindersUseTheNewStartAndAreImportedOnlyOnce() = withScheduler { fixture ->
        val source = "old-catalog"
        val id = fixture.listing.id
        val moved = fixture.listing.copy(start = fixture.now.plus(3, ChronoUnit.DAYS))
        val replacement = fixture.workspace.copy(
            published = fixture.snapshot.copy(listings = listOf(moved)), reminderSourceProject = source)
        fixture.preferences.reminder(source, id, 30)
        fixture.sync(replacement)
        assertEquals(30, fixture.preferences.reminders(fixture.project)[id])
        val start = requireNotNull(moved.start)
        assertEquals("${fixture.project}:$id:${start.minusSeconds(1800)}:$start", fixture.schedule())

        fixture.preferences.reminder(fixture.project, id, null)
        fixture.sync(replacement)
        assertNull(fixture.preferences.reminders(fixture.project)[id])
        assertNull(fixture.alarm())
    }

    @Test
    fun unchangedReminderIsReusedAndReschedulingOrRemovingFavoriteUpdatesAlarm() = withScheduler { fixture ->
        val listing = fixture.listing
        fixture.preferences.setFavoriteReminder(fixture.project, 30)
        fixture.preferences.applyFavoriteReminder(fixture.project, listing, fixture.now)
        fixture.sync()
        val first = fixture.alarm()
        val firstSchedule = fixture.schedule()
        assertNotNull(first)
        fixture.sync()
        assertEquals(first, fixture.alarm())
        assertEquals(firstSchedule, fixture.schedule())

        val rescheduled = listing.copy(start = requireNotNull(listing.start).plus(1, ChronoUnit.DAYS))
        val updated = fixture.workspace.copy(published = fixture.snapshot.copy(listings = listOf(rescheduled)))
        fixture.sync(updated)
        assertNotNull(fixture.alarm())
        assertNotEquals(firstSchedule, fixture.schedule())

        fixture.sync(updated.copy(bookmarks = emptySet()))
        assertNull(fixture.alarm())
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
        val prior = fixture.workspace.copy(published = fixture.snapshot.copy(listings = listOf(soon)))
        fixture.preferences.reminder(fixture.project, soon.id, 30)
        fixture.sync(prior)
        assertNull(fixture.alarm())

        fixture.sync(fixture.workspace)
        assertNotNull(fixture.alarm())
        fixture.preferences.reminder(fixture.project, soon.id, null)
        fixture.sync()
        assertNull(fixture.alarm())
    }

    @Test
    fun lostAlarmIsRecreatedFromTheSavedReminder() = withScheduler { fixture ->
        fixture.preferences.reminder(fixture.project, fixture.listing.id, 30)
        fixture.sync()
        val saved = fixture.schedule()
        val existing = requireNotNull(fixture.alarm())
        existing.cancel()
        assertNull(fixture.alarm())

        fixture.sync()
        assertNotNull(fixture.alarm())
        assertEquals(saved, fixture.schedule())
    }

    @Test
    fun bootRestoresAnUndeliveredAlarmWhoseEventHasNotStarted() = withScheduler { fixture ->
        fixture.preferences.reminder(fixture.project, fixture.listing.id, 30)
        fixture.sync()
        requireNotNull(fixture.alarm()).cancel()
        val afterLeadTime = requireNotNull(fixture.listing.start).minusSeconds(10 * 60L)

        fixture.sync(at = afterLeadTime)
        assertNull(fixture.alarm())
        fixture.sync(restoreOverdue = true, at = afterLeadTime)
        assertNotNull(fixture.alarm())
    }

    @Test
    fun foregroundCatalogMarksOnlyShownEventsForTheCurrentProject() = withScheduler { fixture ->
        fixture.preferences.setAlerts(fixture.project, 6, emptySet())
        fixture.sync()
        val shown = fixture.listing.copy(id = "shown")
        val unseen = fixture.listing.copy(id = "unseen")
        val current = fixture.snapshot.copy(listings = listOf(fixture.listing, shown, unseen))

        fixture.markShown(current.copy(project = "other", listings = listOf(unseen)), current)
        assertEquals(setOf(fixture.listing.id), fixture.seenEvents())
        fixture.markShown(current.copy(listings = listOf(shown)), current)
        assertEquals(setOf(fixture.listing.id, shown.id), fixture.seenEvents())
        assertEquals(listOf(unseen), newTelegramEvents(current.listings, fixture.seenEvents(), emptySet(), fixture.now))
    }

    @Test
    fun deliveryRefreshesAndSkipsMovedOrRemovedEvents() = withScheduler { fixture ->
        fun verify(updated: List<Listing>) = runBlocking {
            val mode = fixture.mode(updated)
            fixture.preferences.reminder(fixture.project, fixture.listing.id, 30)
            var notifications = 0
            fixture.deliver(mode) { _, _ -> notifications++ }
            assertEquals(updated, mode.session.state.published?.listings)
            assertEquals(0, notifications)
        }
        verify(listOf(fixture.listing.copy(start = fixture.listing.start?.plus(1, ChronoUnit.DAYS))))
        verify(emptyList())
    }

    @Test
    fun offlineDeliveryLabelsCachedDetailsAndDoesNotNotifyTwice() = withScheduler { fixture ->
        runBlocking {
            val mode = fixture.mode(unreachable = true)
            fixture.preferences.reminder(fixture.project, fixture.listing.id, 30)
            val notifications = mutableListOf<Pair<Listing, Boolean>>()
            repeat(2) { fixture.deliver(mode) { listing, cached -> notifications += listing to cached } }
            assertEquals(listOf(fixture.listing to true), notifications)
        }
    }

    @Test
    fun deliveryUsesCurrentDetailsAndSkipsEarlyOrDisabledReminders() = withScheduler { fixture ->
        runBlocking {
            val updated = fixture.listing.copy(location = "New room")
            val mode = fixture.mode(listOf(updated))
            val notifications = mutableListOf<Pair<Listing, Boolean>>()
            val capture: (Listing, Boolean) -> Unit = { listing, cached -> notifications += listing to cached }
            fixture.preferences.reminder(fixture.project, fixture.listing.id, 30)
            fixture.deliver(mode, at = fixture.now, notify = capture)
            fixture.preferences.reminder(fixture.project, fixture.listing.id, null)
            fixture.deliver(mode, notify = capture)
            assertTrue(notifications.isEmpty())
            fixture.preferences.reminder(fixture.project, fixture.listing.id, 30)
            fixture.deliver(mode, notify = capture)
            assertEquals(listOf(updated to false), notifications)
        }
    }

    private fun withScheduler(block: (SchedulerFixture) -> Unit) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("$suffix-$name", mode)
        }
        val manager = WorkManager.getInstance(app)
        val fixture = SchedulerFixture(context, manager)
        try {
            block(fixture)
        } finally {
            cancelTelegramNotifications(context)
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
        val snapshot = Snapshot(project, published = now, listings = listOf(listing),
            categories = listOf(Category("psychiatry", "Psychiatry"), Category("psychology", "Psychology")), rota = ownerRota())
        val workspace = Workspace(Connection(project, "", -1, ""), snapshot, bookmarks = setOf(listing.id))

        fun sync(state: Workspace = workspace, restoreOverdue: Boolean = false, at: Instant = now) =
            syncTelegramNotifications(context, state, restoreOverdue, at)
        fun alarm() = pendingReminderAlarm(context, listing.id)
        fun schedule() = context.getSharedPreferences("telegram-work", Context.MODE_PRIVATE).getString("reminder:${listing.id}", null)

        fun markShown(shown: Snapshot, current: Snapshot) = markTelegramEventsShown(context, shown, current)

        suspend fun deliver(mode: TelegramMode, at: Instant = requireNotNull(listing.start).minusSeconds(10 * 60L),
                            notify: (Listing, Boolean) -> Unit) =
            deliverTelegramReminder(context, mode, project, listing.id, listing.start.toString(), 30, now = { at }, notify = notify)

        fun mode(updated: List<Listing> = listOf(listing), unreachable: Boolean = false): TelegramMode {
            val remote = snapshot.copy(id = "next", parent = snapshot.id, sequence = 2, listings = updated)
            val transport = object : CatalogTransport {
                override suspend fun pointer(connection: Connection): Pointer {
                    if (unreachable) throw CatalogFailure(Problem.CONNECTION)
                    return Pointer(1, Document(remote.id, "next-file"), Document(snapshot.id, "previous-file"))
                }
                override suspend fun download(connection: Connection, document: Document) = remote
                override suspend fun upload(connection: Connection, snapshot: Snapshot): Document = error("Unexpected upload")
                override suspend fun commit(connection: Connection, base: Pointer?, document: Document): Unit = error("Unexpected commit")
            }
            val store = object : WorkspaceStore {
                private var state = workspace
                override fun read() = state
                override fun write(value: Workspace) { state = value }
                override fun reset() { state = Workspace() }
            }
            return object : TelegramMode {
                override val demo = false
                override val session = CatalogSession(store, transport) { now }
                override suspend fun create(token: String, group: String): Unit = error("Unexpected setup")
                override suspend fun importInvite(bytes: ByteArray, password: String): Unit = error("Unexpected import")
                override suspend fun exportInvite(actor: String?, password: String): ByteArray = error("Unexpected export")
            }
        }

        fun work(name: String) = manager.getWorkInfosForUniqueWork(name).get(10, TimeUnit.SECONDS)
            .filterNot { it.state.isFinished }

        fun seenEvents() = context.getSharedPreferences("telegram-work", Context.MODE_PRIVATE)
            .getStringSet("seen-events", emptySet()).orEmpty()
    }
}
