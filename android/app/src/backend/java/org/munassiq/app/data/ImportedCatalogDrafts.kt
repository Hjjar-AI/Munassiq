package org.munassiq.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.munassiq.app.imports.CatalogImportRow
import java.util.UUID

internal data class ImportedCatalogDraft(val id: String, val row: CatalogImportRow)

internal class ImportedCatalogDrafts(context: Context) {
    private val values = context.getSharedPreferences("imported-catalog-drafts", Context.MODE_PRIVATE)

    fun list(owner: Long): List<ImportedCatalogDraft> = synchronized(lock) {
        val array = JSONArray(values.getString(owner.toString(), "[]"))
        List(array.length()) { index ->
            val entry = array.getJSONObject(index)
            ImportedCatalogDraft(entry.getString("id"), CatalogImportRow.decode(entry.getJSONObject("row")))
        }
    }

    fun add(owner: Long, rows: List<CatalogImportRow>) = synchronized(lock) {
        val entries = list(owner) + rows.map { ImportedCatalogDraft(UUID.randomUUID().toString(), it) }
        require(entries.size <= 500)
        check(values.edit().putString(owner.toString(), encode(entries)).commit())
    }

    fun remove(owner: Long, id: String) = synchronized(lock) {
        val entries = list(owner).filter { it.id != id }
        values.edit().putString(owner.toString(), encode(entries)).apply()
    }

    fun clear() = synchronized(lock) { values.edit().clear().apply() }

    private fun encode(entries: List<ImportedCatalogDraft>) = JSONArray(
        entries.map { JSONObject().put("id", it.id).put("row", it.row.encode()) }
    ).toString()

    private companion object {
        val lock = Any()
    }
}
