package org.munassiq.app.telegram

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.munassiq.app.R
import org.munassiq.app.withDisplayLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DemoNotificationsTest {
    @Test
    fun advancedClockPostsOfflineReminderAndChecksNewEventsOnReconnection() = withNotifications { context ->
        val manager = context.getSystemService(NotificationManager::class.java)
        val project = "notification-fixture"
        val clock = Instant.parse("2026-01-05T05:00:00Z")
        val saved = Listing(id = "saved", kind = ListingKind.EVENT, title = "A saved lecture", start = clock.plusSeconds(3600))
        val newLecture = saved.copy(id = "new", start = clock.plusSeconds(7200), categoryIds = setOf("psychiatry"))
        val filtered = newLecture.copy(id = "filtered", categoryIds = setOf("psychology"))
        val snapshot = Snapshot(project, published = clock, listings = listOf(saved), rota = ownerRota())
        val initial = Workspace(Connection(project, "", -1, ""), snapshot, bookmarks = setOf(saved.id))
        val updated = initial.copy(published = snapshot.copy(listings = listOf(saved, newLecture, filtered)))
        val demo = DemoNotifications(context)
        val preferences = TelegramPreferences(context)
        val reminderId = saved.id.hashCode()
        val alertId = "telegram-new-events".hashCode()
        preferences.setAlerts(project, 1, setOf("psychiatry"))
        preferences.reminder(project, saved.id, 15)
        demo.sync(initial, clock)
        demo.advance(updated, clock, clock.plusSeconds(1800), online = true)
        assertTrue(manager.activeNotifications.isEmpty())

        demo.advance(updated, clock.plusSeconds(1800), clock.plusSeconds(3600), online = false)
        waitForNotifications(manager, setOf(reminderId))
        demo.advance(updated, clock.plusSeconds(3600), clock.plusSeconds(5400), online = true)
        waitForNotifications(manager, setOf(reminderId, alertId))
        val alert = manager.activeNotifications.single { it.id == alertId }
        val text = context.withDisplayLanguage(westernDigits = true).resources.getQuantityString(R.plurals.tg_new_listings, 1, 1)
        assertEquals(text, alert.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())

        manager.cancelAll()
        waitForNotifications(manager, emptySet())
        demo.advance(updated, clock.plusSeconds(5400), clock.plusSeconds(9000), online = true)
        assertTrue(manager.activeNotifications.isEmpty())
        assertTrue(postTelegramTestNotification(context))
        waitForNotifications(manager, setOf(telegramTestNotificationId))
        if (Build.VERSION.SDK_INT >= 26) {
            assertEquals("telegram-event-reminders", manager.activeNotifications.single().notification.channelId)
        }
    }

    @Test
    fun rescheduledLectureRemindsAtItsNewDueTimeExactlyOnce() = withNotifications { context ->
        val manager = context.getSystemService(NotificationManager::class.java)
        val demo = DemoNotifications(context)
        val preferences = TelegramPreferences(context)
        val now = Instant.parse("2026-01-05T05:00:00Z")
        val project = "rescheduled-lecture"
        val original = Listing("lecture", ListingKind.EVENT, title = "Clinical interviews", start = now.plusSeconds(1800))
        val rescheduled = original.copy(start = now.plusSeconds(3600))
        val snapshot = Snapshot(project, published = now, listings = listOf(original), rota = ownerRota())
        val initial = Workspace(Connection(project, "", -1, ""), snapshot, bookmarks = setOf(original.id))
        val updated = initial.copy(published = snapshot.copy(listings = listOf(rescheduled)))
        preferences.setFavoriteReminder(project, 15)
        preferences.applyFavoriteReminder(project, original, now)
        demo.sync(initial, now)

        val due = requireNotNull(rescheduled.start).minusSeconds(900)
        demo.advance(updated, now, due.minusSeconds(1), online = false)
        assertNotificationsStay(manager, emptySet())
        demo.advance(updated, due.minusSeconds(1), due, online = false)
        waitForNotifications(manager, setOf(original.id.hashCode()))
        manager.cancelAll()
        waitForNotifications(manager, emptySet())
        demo.advance(updated, due, due.plusSeconds(1), online = false)
        assertNotificationsStay(manager, emptySet())
    }

    @Test
    fun removingFavoriteOrTurningItsReminderOffSuppressesDueAlerts() = withNotifications { context ->
        val manager = context.getSystemService(NotificationManager::class.java)
        val preferences = TelegramPreferences(context)
        val demo = DemoNotifications(context)
        val now = Instant.parse("2026-01-05T05:00:00Z")
        val project = "cancelled-reminders"
        val removed = Listing("removed", ListingKind.EVENT, title = "Removed favorite", start = now.plusSeconds(1800))
        val disabled = removed.copy(id = "disabled", title = "Reminder turned off")
        val kept = removed.copy(id = "kept", title = "Kept reminder")
        val snapshot = Snapshot(project, published = now, listings = listOf(removed, disabled, kept), rota = ownerRota())
        val initial = Workspace(Connection(project, "", -1, ""), snapshot, bookmarks = setOf(removed.id, disabled.id, kept.id))
        for (event in snapshot.listings) preferences.reminder(project, event.id, 15)
        demo.sync(initial, now)
        preferences.reminder(project, disabled.id, null)
        demo.advance(initial.copy(bookmarks = initial.bookmarks - removed.id), now, now.plusSeconds(900), online = false)
        val expected = setOf(kept.id.hashCode())
        waitForNotifications(manager, expected)
        assertNotificationsStay(manager, expected)
    }

    @Test
    fun changingDefaultAffectsOnlyNewFavoritesAndOnlyTheCurrentCatalog() = withNotifications { context ->
        val preferences = TelegramPreferences(context)
        val now = Instant.parse("2026-01-05T05:00:00Z")
        val first = Listing("first", ListingKind.EVENT, title = "First lecture", start = now.plusSeconds(7200))
        val second = first.copy(id = "second")
        val third = first.copy(id = "third")
        assertEquals(60, preferences.favoriteReminder("catalog-a"))
        preferences.applyFavoriteReminder("catalog-a", first, now)
        preferences.setFavoriteReminder("catalog-a", 15)
        preferences.applyFavoriteReminder("catalog-a", second, now)
        preferences.applyFavoriteReminder("catalog-b", first, now)
        preferences.setFavoriteReminder("catalog-a", null)
        preferences.applyFavoriteReminder("catalog-a", third, now)

        val restarted = TelegramPreferences(context)
        assertNull(restarted.favoriteReminder("catalog-a"))
        assertEquals(mapOf(first.id to 60, second.id to 15), restarted.reminders("catalog-a"))
        assertEquals(60, restarted.favoriteReminder("catalog-b"))
        assertEquals(mapOf(first.id to 60), restarted.reminders("catalog-b"))
    }

    private fun withNotifications(block: (Context) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val session = UUID.randomUUID().toString()
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("$session-$name", mode)
        }
        try {
            clearDemoNotifications(context)
            waitForNotifications(context.getSystemService(NotificationManager::class.java), emptySet())
            block(context)
        } finally {
            clearDemoNotifications(context)
            app.deleteSharedPreferences("$session-demo-notifications")
            app.deleteSharedPreferences("$session-telegram-reader")
        }
    }

    private fun assertNotificationsStay(manager: NotificationManager, expected: Set<Int>) {
        // Notification Manager receives posts asynchronously.
        val deadline = SystemClock.elapsedRealtime() + 300
        do {
            assertEquals(expected, manager.activeNotifications.map { it.id }.toSet())
            SystemClock.sleep(25)
        } while (SystemClock.elapsedRealtime() < deadline)
    }

    private fun waitForNotifications(manager: NotificationManager, expected: Set<Int>) {
        val deadline = SystemClock.elapsedRealtime() + 5_000
        do {
            if (manager.activeNotifications.map { it.id }.toSet() == expected) return
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        assertEquals(expected, manager.activeNotifications.map { it.id }.toSet())
    }
}
