package org.munassiq.app.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class BackendDeviceActionsTest {
    @Test
    fun calendarHandoffPreservesBothInstantsForAnOvernightLecture() {
        val context = recordingContext()
        val title = "مقابلات سريرية · Clinical interviews"
        val row = JSONObject().put("payload", JSONObject().put("title", title))
            .put("starts_at", "2026-12-31T23:30:00+03:00").put("ends_at", "2027-01-01T00:30:00+03:00")
        DeviceActions.calendar(context, row)

        val intent = context.started.single()
        assertEquals(Intent.ACTION_INSERT, intent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, intent.data)
        assertEquals(title, intent.getStringExtra(CalendarContract.Events.TITLE))
        assertEquals(Instant.parse("2026-12-31T20:30:00Z").toEpochMilli(),
            intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1))
        assertEquals(Instant.parse("2026-12-31T21:30:00Z").toEpochMilli(),
            intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1))
    }

    @Test
    fun sharingKeepsTheBilingualTitleAndLinkAndFileViewingGrantsReadAccess() {
        val context = recordingContext()
        val title = "علم النفس · Clinical workshop"
        val url = "https://example.org/events/42"
        DeviceActions.share(context, title, url)
        val chooser = context.started.single()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val share = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("text/plain", share.type)
        assertEquals("$title\n$url", share.getStringExtra(Intent.EXTRA_TEXT))

        val file = Uri.parse("content://org.munassiq.app.files/exports/workshop.pdf")
        DeviceActions.external(context, file, "application/pdf")
        val view = context.started.last()
        assertEquals(Intent.ACTION_VIEW, view.action)
        assertEquals(file, view.data)
        assertEquals("application/pdf", view.type)
        assertTrue(view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    private fun recordingContext() = RecordingContext(InstrumentationRegistry.getInstrumentation().targetContext)

    private class RecordingContext(base: Context) : ContextWrapper(base) {
        val started = mutableListOf<Intent>()
        override fun startActivity(intent: Intent) {
            started += intent
        }
    }
}
