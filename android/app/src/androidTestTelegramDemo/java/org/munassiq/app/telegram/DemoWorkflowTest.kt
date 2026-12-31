package org.munassiq.app.telegram

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DemoWorkflowTest {
    @Test
    fun persistsReviewHandoffRestoreAndReset() = withDemo { context ->
        var mode = createTelegramMode(context)
        assertNull(requireNotNull(mode.session.state.connection).actor)
        val seeded = mode.session.state.published!!.listings
        val pin = MapPin(33.5138, 36.2765)
        val ownerListing = Listing("owner-service", ListingKind.SERVICE, title = "An owner listing", mapPin = pin)
        val original = mode.session.state.published!!
        original.validate()
        val lectures = seeded.filter { it.kind == ListingKind.EVENT }
        val services = seeded.filter { it.kind == ListingKind.SERVICE }
        assertEquals(12, lectures.size)
        assertEquals(8, services.size)
        assertEquals(setOf("psychiatry", "psychology", "clinical-training"), original.categories.map(Category::id).toSet())
        assertTrue(lectures.all { it.description.isNotBlank() && it.speaker.isNotBlank() && it.end != null })
        assertTrue(lectures.any { it.title.startsWith("5.1.4 ") && it.title.any { char -> char in '\u0600'..'\u06ff' } })
        assertTrue(lectures.any { it.title.startsWith("5.1.5 Workshop") })
        assertTrue(lectures.any { " 7.2.1 " in it.title && it.title.any { char -> char in '\u0600'..'\u06ff' } })
        assertTrue(lectures.any { " 7.2.2 in Older Adults" in it.title })
        assertTrue(lectures.any { it.title.endsWith(" 8.3.1") && it.title.any { char -> char in '\u0600'..'\u06ff' } })
        assertTrue(lectures.any { it.title.endsWith("Supervised Feedback 8.3.2") })
        assertTrue(lectures.any { it.online.isNotBlank() && it.mapPin == null })
        assertTrue(lectures.any { it.registration.isNotBlank() && it.mapPin != null && it.pdf.isNotBlank() })
        assertEquals(2, lectures.count { it.end!! < mode.session.now() })
        assertTrue(services.all { it.hours != null && it.contactLinks.isNotEmpty() })
        assertTrue(services.any { it.price.isNotEmpty() && it.currency == "USD" })
        val prefs = TelegramPreferences(context)
        val now = mode.session.now()
        val future = lectures.first()
        mode.session.demoActor(original.editors.single().id)
        mode.session.bookmark(future.id)
        assertEquals(setOf(future.id), mode.session.state.bookmarks)
        mode.session.demoActor(ownerId)
        assertEquals(setOf(future.id), mode.session.state.bookmarks)
        mode.session.bookmark(future.id)
        assertTrue(mode.session.state.bookmarks.isEmpty())
        assertEquals(60, prefs.favoriteReminder(original.project))
        prefs.applyFavoriteReminder(original.project, services.first(), now)
        prefs.applyFavoriteReminder(original.project, future.copy(start = now.plusSeconds(3600)), now)
        assertTrue(prefs.reminders(original.project).isEmpty())
        prefs.applyFavoriteReminder(original.project, future, now)
        assertEquals(mapOf(future.id to 60), prefs.reminders(original.project))
        prefs.reminder(original.project, future.id, 30)
        prefs.setFavoriteReminder(original.project, 15)
        prefs.applyFavoriteReminder(original.project, future, now)
        assertEquals(mapOf(future.id to 30), prefs.reminders(original.project))
        val ordinary = original.copy(listings = listOf(ownerListing), categories = emptyList(), schemaFloor = 1)
        val legacy = ordinary.copy(listings = ordinary.listings.map { it.copy(mapPin = null) }).encode()
        assertEquals(1, legacy.getInt("schema"))
        assertTrue(snapshot(legacy).listings.none { it.mapPin != null })
        assertEquals(2, ordinary.encode().getInt("schema"))
        assertEquals(4, original.encode().getInt("schema"))
        mode.session.edit(ownerListing.id, ownerListing)
        mode.demoAction(DemoAction.INTERRUPT)
        expect(Problem.UNCERTAIN) { mode.session.publishDraft() }

        mode = createTelegramMode(context)
        assertNotNull(mode.session.state.attempt)
        mode.session.refresh()
        assertNull(mode.session.state.attempt)
        assertTrue(mode.session.state.published!!.listings.contains(ownerListing))

        mode.session.demoActor(null)
        expect(Problem.ACCESS) { mode.session.edit(ownerListing.id, null) }
        mode.demoAction(DemoAction.OFFLINE)
        expect(Problem.CONNECTION) { mode.session.refresh() }
        assertTrue(mode.session.state.published!!.listings.contains(ownerListing))
        mode.demoAction(DemoAction.OFFLINE)

        mode.demoAction(DemoAction.ADVANCE)
        mode.session.demoActor(mode.session.state.published!!.editors.single().id)
        val adminListing = Listing("admin-service", ListingKind.SERVICE, title = "An admin listing")
        mode.session.edit(adminListing.id, adminListing)
        mode.session.publishDraft()
        assertTrue(mode.session.state.published!!.listings.contains(adminListing))

        mode.demoAction(DemoAction.ADVANCE)
        mode.session.demoActor(ownerId)
        mode.session.restore()
        assertEquals(seeded + ownerListing, mode.session.state.published!!.listings)
        val backup = mode.exportOwnerBackup("")
        val savedClock = mode.session.now()
        mode.verifyOwnerBackup(backup, "")
        val invite = mode.sampleInvite(admin = false)
        expect(Problem.FILE) { mode.verifyOwnerBackup(invite, "") }
        expect(Problem.CONFLICT) { mode.importInvite(backup, "") }
        mode.demoAction(DemoAction.RESET)
        assertEquals(seeded, mode.session.state.published!!.listings)
        assertNull(requireNotNull(mode.session.state.connection).actor)
        assertEquals(60, prefs.favoriteReminder(original.project))
        assertTrue(prefs.reminders(original.project).isEmpty())
        mode.demoEnrollment()
        mode.importInvite(backup, "")
        assertEquals(ownerId, mode.session.state.connection?.actor)
        assertEquals(seeded + ownerListing, mode.session.state.published!!.listings)
        assertEquals(savedClock, mode.session.now())
        mode = createTelegramMode(context)
        mode.session.refresh()
        assertEquals(seeded + ownerListing, mode.session.state.published!!.listings)
        mode.session.demoActor(null)
        expect(Problem.ACCESS) { mode.exportOwnerBackup("") }
    }

    @Test
    fun competingPublicationKeepsLocalDraftForExplicitReviewAfterRestart() = withDemo { context ->
        var mode = createTelegramMode(context)
        mode.session.demoActor(ownerId)
        val original = requireNotNull(mode.session.state.published)
        val prior = original.listings.first()
        val edit = prior.copy(title = "Revised clinical lecture")
        mode.session.edit(edit.id, edit)
        mode.demoAction(DemoAction.RACE)
        expect(Problem.CONFLICT) { mode.session.publishDraft() }
        assertNull(mode.session.state.attempt)

        mode = createTelegramMode(context)
        mode.session.refresh()
        val competing = requireNotNull(mode.session.state.published)
        assertEquals(original.sequence + 1, competing.sequence)
        assertEquals(prior, competing.listings.first { it.id == prior.id })
        assertEquals(edit, mode.session.state.drafts[ownerId]?.changes?.get(edit.id))
        expect(Problem.CONFLICT) { mode.session.publishDraft() }

        mode.session.reviewDraft(reapply = true)
        mode.session.publishDraft()
        assertEquals(competing.id, mode.session.state.published?.parent)
        assertTrue(mode.session.state.drafts.isEmpty())
        assertEquals(competing.listings.map { if (it.id == edit.id) edit else it }, mode.session.state.published?.listings)
    }

    @Test
    fun invalidBackupLeavesEnrollmentIntactAndAValidBackupCanStillBeOpened() = withDemo { context ->
        val mode = createTelegramMode(context)
        mode.session.demoActor(ownerId)
        mode.demoAction(DemoAction.ADVANCE)
        val clock = mode.session.now()
        val catalog = requireNotNull(mode.session.state.published).listings
        val backup = mode.exportOwnerBackup("")
        val damaged = JSONObject(backup.decodeToString()).put("clock", "unreadable date")
            .toString().encodeToByteArray()
        mode.demoEnrollment()
        expect(Problem.FILE) { mode.importInvite(damaged, "") }
        assertNull(mode.session.state.connection)
        assertEquals(clock, mode.session.now())

        mode.importInvite(backup, "")
        val reopened = createTelegramMode(context)
        reopened.session.refresh()
        assertEquals(ownerId, reopened.session.state.connection?.actor)
        assertEquals(clock, reopened.session.now())
        assertEquals(catalog, reopened.session.state.published?.listings)
    }

    private fun withDemo(block: suspend (Context) -> Unit) = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File.createTempFile("demo-test-", ".fixture", app.cacheDir).apply {
            check(delete() && mkdir())
        }
        val preferencesName = directory.name
        val context = object : ContextWrapper(app) {
            override fun getFilesDir() = directory
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences("$preferencesName-$name", mode)
        }
        try {
            block(context)
        } finally {
            for (name in listOf("demo-controls", "demo-notifications", "telegram-reader", "display")) {
                app.deleteSharedPreferences("$preferencesName-$name")
            }
            directory.deleteRecursively()
        }
    }

    private suspend fun expect(problem: Problem, action: suspend () -> Unit) {
        try {
            action()
            fail("Expected $problem")
        } catch (error: CatalogFailure) {
            assertEquals(problem, error.problem)
        }
    }
}
