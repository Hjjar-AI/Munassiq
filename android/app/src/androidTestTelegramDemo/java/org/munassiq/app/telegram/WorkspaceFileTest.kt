package org.munassiq.app.telegram

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class WorkspaceFileTest {
    @Test
    fun failedCommitPreservesDraftAfterRestart() = withWorkspace { file ->
        val listing = Listing("service", ListingKind.SERVICE, title = "Draft before the failure")
        val previous = Workspace(drafts = mapOf(ownerId to Draft("initial", mapOf(listing.id to listing))))
        val candidate = Snapshot("fixture", parent = "initial", sequence = 2,
            published = Instant.EPOCH, listings = listOf(listing), rota = ownerRota())
        val next = previous.copy(attempt = Attempt("initial", candidate, ownerId))
        WorkspaceFile(file).write(previous)

        val failingStore = WorkspaceFile(file, rename = { _, _ ->
            throw ErrnoException("rename", OsConstants.EIO)
        })
        try {
            failingStore.write(next)
            fail("Expected the workspace write to report the failed rename")
        } catch (error: CatalogFailure) {
            assertEquals(Problem.STORAGE_WRITE, error.problem)
        }

        assertFalse(File(file.path + ".new").exists())
        val restarted = WorkspaceFile(file)
        assertEquals(previous, restarted.read())
        restarted.write(next)
        assertEquals(next, WorkspaceFile(file).read())
    }

    @Test
    fun legacyBackupTakesPrecedenceOverAnUnfinishedWrite() = withWorkspace { file ->
        val committed = Workspace(refreshed = Instant.EPOCH)
        WorkspaceFile(file).write(committed)
        val backup = File(file.path + ".bak")
        Os.rename(file.path, backup.path)
        file.writeText("interrupted legacy write")
        val staged = File(file.path + ".new")
        staged.writeText("interrupted staged write")

        val restarted = WorkspaceFile(file)
        assertEquals(committed, restarted.read())
        assertFalse(backup.exists())

        val next = committed.copy(refreshed = Instant.EPOCH.plusSeconds(1))
        restarted.write(next)
        assertEquals(next, WorkspaceFile(file).read())
        assertFalse(staged.exists())
    }

    private fun withWorkspace(action: (File) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File.createTempFile("workspace-test-", ".fixture", context.cacheDir).apply {
            check(delete() && mkdir())
        }
        try {
            action(directory.resolve("workspace"))
        } finally {
            directory.deleteRecursively()
        }
    }
}
