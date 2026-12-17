package org.munassiq.app.telegram

import android.system.ErrnoException
import android.system.Os
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException

internal class WorkspaceFile(
    private val file: File,
    private val seal: (ByteArray) -> ByteArray = { it },
    private val open: (ByteArray) -> ByteArray = { it },
    private val rename: (File, File) -> Unit = { source, destination -> Os.rename(source.path, destination.path) }
) : WorkspaceStore {
    private val staged = File(file.path + ".new")
    private val backup = File(file.path + ".bak")

    override fun read(): Workspace = synchronized(fileLock) {
        restoreLegacyBackup()
        val bytes = try {
            file.inputStream().readBounded(workspaceLimit)
        } catch (_: FileNotFoundException) {
            if (file.exists()) throw CatalogFailure(Problem.STORAGE)
            return@synchronized Workspace()
        }
        workspace(JSONObject(open(bytes).decodeToString(throwOnInvalidSequence = true)))
    }

    override fun write(value: Workspace): Unit = synchronized(fileLock) {
        restoreLegacyBackup()
        try {
            val bytes = seal(value.encode().toString().encodeToByteArray())
            requireCatalog(bytes.size <= workspaceLimit, Problem.STORAGE_WRITE)
            staged.outputStream().use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            // Renaming in the same directory replaces the workspace only after the new file is synced and closed.
            rename(staged, file)
        } catch (error: CancellationException) {
            throw error
        } catch (error: CatalogFailure) {
            throw error
        } catch (error: Exception) {
            throw CatalogFailure(Problem.STORAGE_WRITE, error)
        } finally {
            staged.delete()
        }
    }

    override fun reset(): Unit = synchronized(fileLock) {
        val directory = file.absoluteFile.parentFile ?: throw CatalogFailure(Problem.STORAGE)
        for (candidate in listOf(staged, backup, file)) {
            if (!candidate.delete()) {
                val remaining = directory.list() ?: throw CatalogFailure(Problem.STORAGE)
                requireCatalog(candidate.name !in remaining, Problem.STORAGE)
            }
        }
    }

    private fun restoreLegacyBackup() {
        // On older Android versions AtomicFile kept the last committed workspace in the .bak file.
        if (backup.exists()) {
            try {
                rename(backup, file)
            } catch (error: ErrnoException) {
                throw CatalogFailure(Problem.STORAGE, error)
            }
        }
    }

    private companion object {
        val fileLock = Any()
    }
}
