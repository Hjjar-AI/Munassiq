package org.munassiq.app.telegram

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DemoWorkflowTest {
    @Test
    fun persistsReviewHandoffRestoreAndReset() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File.createTempFile("demo-test-", ".fixture", app.cacheDir).apply {
            check(delete() && mkdir())
        }
        val preferencesName = directory.name
        val context = object : ContextWrapper(app) {
            override fun getFilesDir() = directory
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences(preferencesName, mode)
        }
        try {
            var mode = createTelegramMode(context)
            val seeded = mode.session.state.published!!.listings
            val pin = MapPin(33.5138, 36.2765)
            val ownerListing = Listing("owner-service", ListingKind.SERVICE, title = "An owner listing", mapPin = pin)
            val original = mode.session.state.published!!
            val ordinary = original.copy(listings = original.listings.filterNot(Listing::hasExtendedFields), categories = emptyList(), schemaFloor = 1)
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
            mode.demoAction(DemoAction.RESET)
            assertEquals(seeded, mode.session.state.published!!.listings)
        } finally {
            app.deleteSharedPreferences(preferencesName)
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
