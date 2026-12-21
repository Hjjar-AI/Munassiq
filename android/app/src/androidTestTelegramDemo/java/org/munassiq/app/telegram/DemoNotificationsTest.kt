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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DemoNotificationsTest {
    @Test
    fun advancedClockPostsOfflineReminderAndChecksNewEventsOnReconnection() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val session = UUID.randomUUID().toString()
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("$session-$name", mode)
        }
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
        try {
            clearDemoNotifications(context)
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
        } finally {
            clearDemoNotifications(context)
            app.deleteSharedPreferences("$session-demo-notifications")
            app.deleteSharedPreferences("$session-telegram-reader")
        }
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
