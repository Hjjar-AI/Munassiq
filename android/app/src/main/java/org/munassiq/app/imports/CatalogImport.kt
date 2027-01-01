package org.munassiq.app.imports

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.json.JSONObject
import org.munassiq.app.ui.normalizeCatalogPhone
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.text.Normalizer
import java.util.Locale
import java.util.zip.ZipInputStream

internal const val catalogImportMaxRows = 100
private const val fileLimit = 2 * 1024 * 1024
private const val expandedLimit = 6 * 1024 * 1024
private const val valueLimit = 4000

internal val catalogImportFields = listOf(
    "kind", "title", "description", "location", "starts_at", "ends_at", "speaker", "topic", "phone",
    "online_url", "registration_url", "latitude", "longitude", "service_type", "source_url"
)

internal data class CatalogImportRow(val number: Int, val fields: Map<String, String>) {
    operator fun get(field: String) = fields[field].orEmpty()
    val kind get() = when (val value = this["kind"].trim().lowercase(Locale.ROOT)) {
        "فعالية" -> "event"
        "خدمة" -> "service"
        else -> value
    }
    val title get() = this["title"]
    val startsAt get() = importInstant(this["starts_at"])
    val endsAt get() = importInstant(this["ends_at"])
    val description get() = listOf(this["description"], this["source_url"]).filter(String::isNotBlank).joinToString("\n\n")

    fun problems(): List<String> = buildList {
        if (kind !in setOf("event", "service")) add("kind")
        if (title.isBlank() || title.length > 160) add("title")
        if (description.length > 4000) add("description")
        if (this@CatalogImportRow["location"].length > 300) add("location")
        for (field in listOf("speaker", "topic")) if (this@CatalogImportRow[field].length > 160) add(field)
        val start = startsAt
        val end = endsAt
        if ((kind == "event" || this@CatalogImportRow["starts_at"].isNotBlank()) && start == null) add("starts_at")
        if (this@CatalogImportRow["ends_at"].isNotBlank() && (start == null || end == null || end <= start)) add("ends_at")
        val lat = this@CatalogImportRow["latitude"]
        val lon = this@CatalogImportRow["longitude"]
        if (lat.isNotBlank() || lon.isNotBlank()) {
            if (lat.toDoubleOrNull()?.let { it in -85.05112878..85.05112878 } != true) add("latitude")
            if (lon.toDoubleOrNull()?.let { it in -180.0..180.0 } != true) add("longitude")
        }
        for (field in listOf("online_url", "registration_url", "source_url")) {
            val value = this@CatalogImportRow[field]
            if (value.isNotBlank() && !runCatching {
                    val uri = java.net.URI(value)
                    value.length <= 500 && uri.scheme == "https" && uri.host != null && uri.userInfo == null
                }.getOrDefault(false)) add(field)
        }
        val phone = normalizeCatalogPhone(this@CatalogImportRow["phone"])
        if (phone.isNotEmpty() && !phone.matches(Regex("[+]?[0-9][0-9 -]{2,30}"))) add("phone")
        val type = this@CatalogImportRow["service_type"]
        if (type.isNotBlank() && (kind != "service" || type !in setOf("clinic", "center", "contact_office", "service_at_place"))) add("service_type")
        if (kind == "service") {
            for (field in listOf("starts_at", "ends_at", "speaker", "topic", "online_url", "registration_url")) {
                if (this@CatalogImportRow[field].isNotBlank()) add(field)
            }
        }
    }.distinct()

    fun encode() = JSONObject().put("number", number).put("fields", JSONObject(fields))

    companion object {
        fun decode(json: JSONObject): CatalogImportRow {
            val values = json.getJSONObject("fields")
            return CatalogImportRow(json.getInt("number"), catalogImportFields.associateWith { values.optString(it) })
        }
    }
}


private fun importInstant(text: String): Instant? {
    if (text.isBlank()) return null
    val value = text.trim().replace(' ', 'T')
    return runCatching { OffsetDateTime.parse(value).toInstant() }.getOrElse {
        runCatching { LocalDateTime.parse(value).toInstant(ZoneOffset.ofHours(3)) }.getOrNull()
    }
}

internal fun readCatalogImport(context: Context, uri: Uri): List<CatalogImportRow> {
    val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readImportBytes(fileLimit) }
    return if (bytes.size >= 2 && bytes[0] == 80.toByte() && bytes[1] == 75.toByte()) {
        readCatalogWorkbook(bytes)
    } else {
        val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        if (text.trimStart().startsWith("#")) readCatalogMarkdown(text) else readCatalogCsv(text)
    }
}

/** Reads comma-separated contributor templates, including quoted commas, quotes and line breaks. */
internal fun readCatalogCsv(text: String): List<CatalogImportRow> {
    val records = mutableListOf<Pair<Int, List<String>>>()
    val fields = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var closed = false
    var line = 1
    var recordLine = 1

    fun finishField() {
        require(fields.size < catalogImportFields.size)
        fields += field.toString()
        field.clear()
        closed = false
    }

    fun finishRecord() {
        finishField()
        if (fields.any(String::isNotBlank)) {
            require(records.size <= catalogImportMaxRows)
            records += recordLine to fields.toList()
        }
        fields.clear()
    }

    for (character in text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')) {
        when {
            quoted && character == '"' -> { quoted = false; closed = true }
            quoted -> field.append(character)
            closed && character == '"' -> { field.append('"'); quoted = true; closed = false }
            character == ',' -> finishField()
            character == '\n' -> finishRecord()
            character == '"' && field.isEmpty() -> quoted = true
            else -> {
                require(!closed && character != '"')
                field.append(character)
            }
        }
        require(field.length <= valueLimit)
        if (character == '\n') {
            line++
            if (!quoted) recordLine = line
        }
    }
    require(!quoted)
    if (fields.isNotEmpty() || field.isNotEmpty() || closed) finishRecord()
    require(records.size >= 2)
    val headers = records.first().second.map { it.trim().lowercase(Locale.ROOT) }
    require(headers.containsAll(listOf("kind", "title")) &&
        headers.all { it in catalogImportFields } && headers.distinct().size == headers.size)
    return records.drop(1).map { (number, values) ->
        require(values.size == headers.size)
        CatalogImportRow(number, headers.zip(values.map(String::trim)).toMap())
    }
}

internal fun readCatalogMarkdown(text: String): List<CatalogImportRow> {
    val rows = mutableListOf<CatalogImportRow>()
    var number = 0
    var fields = mutableMapOf<String, String>()
    fun finish() {
        if (number == 0) return
        require(rows.size < catalogImportMaxRows)
        rows += CatalogImportRow(number, fields.toMap())
        fields = mutableMapOf()
    }
    text.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, raw ->
        val line = raw.trim()
        when {
            line.startsWith("## ") -> {
                finish()
                number = index + 1
                fields["kind"] = line.removePrefix("## ").lowercase(Locale.ROOT)
            }
            line.isBlank() || line.startsWith("# ") -> Unit
            else -> {
                require(number != 0 && ':' in line)
                val entry = line.removePrefix("- ")
                val key = entry.substringBefore(':').trim().lowercase(Locale.ROOT)
                val value = entry.substringAfter(':').trim()
                require(key in catalogImportFields && key !in fields && value.length <= valueLimit)
                fields[key] = value
            }
        }
    }
    finish()
    require(rows.isNotEmpty())
    return rows
}

internal fun readCatalogWorkbook(bytes: ByteArray): List<CatalogImportRow> {
    val included = mutableMapOf<String, ByteArray>()
    var remaining = expandedLimit
    var entryCount = 0
    ZipInputStream(ByteArrayInputStream(bytes)).use { archive ->
        while (true) {
            val entry = archive.nextEntry ?: break
            require(++entryCount <= 128)
            // Bound every ZIP entry before advancing, including unused worksheets and attachments.
            val payload = archive.readImportBytes(remaining)
            remaining -= payload.size
            if (entry.name in setOf("xl/worksheets/sheet1.xml", "xl/sharedStrings.xml")) {
                require(included.put(entry.name, payload) == null)
            }
        }
    }
    val shared = included["xl/sharedStrings.xml"]?.let(::readSharedStrings).orEmpty()
    val rows = readSheet(requireNotNull(included["xl/worksheets/sheet1.xml"]), shared)
    val headings = rows.first().second.mapValues { (_, value) -> value.trim().lowercase(Locale.ROOT) }
        .filterValues { it.isNotBlank() }
    require(headings.values.toSet().size == headings.size && headings.values.all { it in catalogImportFields } &&
        headings.values.containsAll(listOf("kind", "title")))
    return rows.drop(1).map { (number, cells) ->
        require(cells.keys.all { it in headings })
        CatalogImportRow(number, cells.mapKeys { (column, _) -> headings.getValue(column) })
    }.also { require(it.isNotEmpty()) }
}

private fun readSharedStrings(bytes: ByteArray): List<String> {
    val cursor = importXml(bytes)
    val strings = mutableListOf<String>()
    while (cursor.next() != XmlPullParser.END_DOCUMENT) {
        if (cursor.eventType == XmlPullParser.START_TAG && cursor.name == "si") strings += cursor.readTextParts("si", "t")
    }
    return strings
}

private fun readSheet(bytes: ByteArray, shared: List<String>): List<Pair<Int, Map<String, String>>> {
    val cursor = importXml(bytes)
    val rows = mutableListOf<Pair<Int, Map<String, String>>>()
    var lastNumber = 0
    while (cursor.next() != XmlPullParser.END_DOCUMENT) {
        if (cursor.eventType != XmlPullParser.START_TAG || cursor.name != "row") continue
        val number = requireNotNull(cursor.getAttributeValue(null, "r")?.toIntOrNull())
        require(number > lastNumber)
        lastNumber = number
        val cells = mutableMapOf<String, String>()
        while (!(cursor.next() == XmlPullParser.END_TAG && cursor.name == "row")) {
            require(cursor.eventType != XmlPullParser.END_DOCUMENT)
            if (cursor.eventType != XmlPullParser.START_TAG || cursor.name != "c") continue
            val column = requireNotNull(cursor.getAttributeValue(null, "r")).takeWhile(Char::isLetter)
            require(column.isNotEmpty())
            val type = cursor.getAttributeValue(null, "t")
            val text = cursor.readTextParts("c", if (type == "inlineStr") "t" else "v")
            val value = if (type == "s") shared[text.toInt()] else text
            if (value.isNotBlank()) {
                require(value.length <= valueLimit && cells.put(column, value.trim()) == null)
            }
        }
        if (cells.isNotEmpty()) {
            require(rows.size <= catalogImportMaxRows)
            rows += number to cells
        }
    }
    return rows.also { require(it.isNotEmpty()) }
}

private fun importXml(bytes: ByteArray) = Xml.newPullParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    setInput(ByteArrayInputStream(bytes), null)
}

private fun XmlPullParser.readTextParts(end: String, part: String): String = buildString {
    while (!(next() == XmlPullParser.END_TAG && name == end)) {
        require(eventType != XmlPullParser.END_DOCUMENT)
        if (eventType == XmlPullParser.START_TAG) {
            require(name != "f")
            if (name == part) append(nextText())
        }
    }
}

private fun InputStream.readImportBytes(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(count <= limit - output.size())
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

internal data class CatalogImportName(val kind: String, val title: String) {
    val key = catalogImportNameKey(title)
}

internal fun similarCatalogImportNames(left: CatalogImportName, right: CatalogImportName): Boolean {
    if (left.kind != right.kind) return false
    val a = left.key
    val b = right.key
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    val length = maxOf(a.length, b.length)
    val budget = if (length >= 5) maxOf(1, length * 15 / 100) else 0
    if (budget == 0 || kotlin.math.abs(a.length - b.length) > budget) return false
    var previous = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val next = IntArray(b.length + 1)
        next[0] = i + 1
        for (j in b.indices) next[j + 1] = minOf(next[j] + 1, previous[j + 1] + 1,
            previous[j] + if (a[i] == b[j]) 0 else 1)
        previous = next
    }
    return previous.last() <= budget
}

private fun catalogImportNameKey(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
    .replace(Regex("\\p{M}+"), "").replace('ى', 'ي').replace('ة', 'ه').replace('ٱ', 'ا').replace('ـ', ' ')
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
