package org.munassiq.app.telegram

import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException

internal class WorkspaceFile(
    private val file: File,
    private val seal: (ByteArray) -> ByteArray = { it },
    private val open: (ByteArray) -> ByteArray = { it }
) : WorkspaceStore {
    private val atomic = AtomicFile(file)

    override fun read(): Workspace {
        val bytes = try {
            atomic.openRead().readBounded(workspaceLimit)
        } catch (_: FileNotFoundException) {
            if (atomic.baseFile.exists()) throw CatalogFailure(Problem.INVALID)
            return Workspace()
        }
        return workspace(JSONObject(open(bytes).decodeToString(throwOnInvalidSequence = true)))
    }

    override fun write(value: Workspace) {
        val bytes = seal(value.encode().toString().encodeToByteArray())
        requireCatalog(bytes.size <= workspaceLimit, Problem.INVALID)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (error: Exception) {
            atomic.failWrite(output)
            throw error
        }
    }

    override fun reset() {
        atomic.delete()
        val remaining = file.absoluteFile.parentFile?.list() ?: throw CatalogFailure(Problem.STORAGE)
        val name = file.name
        requireCatalog(remaining.none { it == name || it == "$name.bak" || it == "$name.new" }, Problem.STORAGE)
    }
}
