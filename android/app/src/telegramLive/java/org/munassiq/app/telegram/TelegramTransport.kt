package org.munassiq.app.telegram

import android.os.SystemClock
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.time.Instant
import java.util.Locale
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException

internal data class TelegramResponse(val status: Int, val date: Long, val bytes: ByteArray)

internal class TelegramTransport(
    private val requestHttp: (String, String?, ByteArray?, Int) -> TelegramResponse = ::requestTelegram,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime
) : CatalogTransport {
    private var botToken: String? = null
    private var botId = 0L
    private var retryAt = 0L
    private data class ServerTime(val reported: Instant, val observed: Long)
    @Volatile private var serverTime: ServerTime? = null

    fun estimatedTime(): Instant? {
        val anchor = serverTime ?: return null
        val age = elapsed() - anchor.observed
        return anchor.reported.plusMillis(age).takeIf { age in 0..60_000 }
    }

    fun writeTime(): Instant = estimatedTime() ?: throw CatalogFailure(Problem.CONNECTION)

    private fun request(url: String, type: String? = null, body: ByteArray? = null, limit: Int,
                        method: String = ""): ByteArray {
        requireCatalog(elapsed() >= retryAt, Problem.RATE_LIMIT)
        val response = try {
            requestHttp(url, type, body, limit)
        } catch (_: SSLException) {
            throw CatalogFailure(Problem.TLS)
        } catch (_: IOException) {
            throw CatalogFailure(Problem.CONNECTION)
        }
        if (response.status !in 200..299) {
            val error = runCatching { JSONObject(response.bytes.decodeToString()) }.getOrNull()
            fail(response.status, error, method)
        }
        serverTime = if (response.date > 0) ServerTime(Instant.ofEpochMilli(response.date), elapsed()) else null
        return response.bytes
    }

    private fun fail(code: Int, error: JSONObject?, method: String): Nothing {
        val parameters = error?.optJSONObject("parameters")
        val description = error?.optString("description").orEmpty().lowercase(Locale.ROOT)
        if (code == 429) {
            val retry = parameters?.optLong("retry_after", 10L) ?: 10L
            retryAt = elapsed() + retry.coerceIn(1, 86_400) * 1000
        }
        throw CatalogFailure(when {
            code == 429 -> Problem.RATE_LIMIT
            parameters?.has("migrate_to_chat_id") == true || "upgraded to a supergroup" in description -> Problem.MIGRATED
            code == 401 || method == "getMe" && code == 404 -> Problem.TOKEN
            method == "pinChatMessage" && ("message to pin not found" in description || "message_id_invalid" in description) -> Problem.EMPTY
            "not enough rights" in description || "chat_admin_required" in description -> Problem.PIN_PERMISSION
            method == "getChat" && code in 400..499 -> Problem.GROUP
            code in 400..499 -> Problem.ACCESS
            else -> Problem.CONNECTION
        })
    }

    private fun api(connection: Connection, method: String, parameters: JSONObject = JSONObject()): JSONObject =
        envelope(request("$origin/bot${connection.token}/$method", "application/json",
            parameters.toString().encodeToByteArray(), 1024 * 1024, method), method)

    private fun envelope(bytes: ByteArray, method: String): JSONObject {
        val response = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        if (!response.getBoolean("ok")) fail(response.optInt("error_code", 500), response, method)
        // Boolean success (pin/unpin) has no object to inspect.
        return response.optJSONObject("result") ?: JSONObject()
    }

    private fun bot(connection: Connection): Long {
        if (botToken == connection.token) return botId
        val result = api(connection, "getMe")
        requireCatalog(result.getBoolean("is_bot") && result.getLong("id") > 0, Problem.INVALID)
        botId = result.getLong("id")
        botToken = connection.token
        return botId
    }

    private fun chat(connection: Connection): JSONObject {
        val chat = api(connection, "getChat", json("chat_id" to connection.group))
        requireCatalog(chat.getLong("id") == connection.group && chat.getString("type") in setOf("group", "supergroup") &&
            connection.group < 0, Problem.GROUP)
        requireCatalog(chat.optional("username") == null && (chat.optJSONArray("active_usernames")?.length() ?: 0) == 0,
            Problem.PUBLIC_GROUP)
        return chat
    }

    private fun requirePinRight(connection: Connection) {
        val membership = api(connection, "getChatMember", json("chat_id" to connection.group, "user_id" to bot(connection)))
        requireCatalog(membership.getString("status") == "administrator" &&
            membership.optBoolean("can_pin_messages"), Problem.PIN_PERMISSION)
    }

    fun checkSetup(connection: Connection) {
        validateConnection(connection)
        bot(connection)
        val chat = chat(connection)
        requireCatalog(chat.getString("type") == "supergroup", Problem.SUPERGROUP)
        requirePinRight(connection)
        requireCatalog(chat.isNull("pinned_message"), Problem.FOREIGN_PIN)
    }

    fun discoverGroups(token: String): List<Long> {
        requireCatalog(validToken(token), Problem.TOKEN)
        val method = "getUpdates"
        val bytes = request("$origin/bot$token/$method", "application/json",
            json("limit" to 100, "timeout" to 0).toString().encodeToByteArray(), 2 * 1024 * 1024, method)
        val response = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        if (!response.getBoolean("ok")) fail(response.optInt("error_code", 500), response, method)
        return response.getJSONArray("result").values { update ->
            (update.optJSONObject("my_chat_member") ?: update.optJSONObject("message"))
                ?.optJSONObject("chat")?.takeIf { it.optString("type") == "supergroup" }?.optLong("id")
        }.filterNotNull().filter { it < 0 }.distinct()
    }

    override suspend fun pointer(connection: Connection): Pointer? {
        validateConnection(connection)
        val id = bot(connection)
        val chat = chat(connection)
        val pin = chat.optJSONObject("pinned_message") ?: return null
        requireCatalog(pin.optJSONObject("from")?.optLong("id") == id &&
            pin.optJSONObject("chat")?.optLong("id") == connection.group && pin.isNull("forward_origin"), Problem.FOREIGN_PIN)
        val content = runCatching { JSONObject(pin.getString("text")) }.getOrNull()
            ?: throw CatalogFailure(Problem.FOREIGN_PIN)
        requireCatalog(content.optString("format") == indexFormat && content.optString("project") == connection.project,
            Problem.FOREIGN_PIN)
        return Pointer(pin.getLong("message_id"), document(content.getJSONObject("current")),
            content.optJSONObject("previous")?.let(::document))
    }

    override suspend fun download(connection: Connection, document: Document): Snapshot {
        val path = api(connection, "getFile", json("file_id" to document.file)).getString("file_path")
        requireCatalog(path.matches(Regex("[A-Za-z0-9_/-]+[A-Za-z0-9_./-]*")) &&
            path.split('/').none { it == ".." || it.isEmpty() }, Problem.INVALID)
        val encrypted = request("$origin/file/bot${connection.token}/$path", limit = snapshotLimit + 28, method = "download")
        val bytes = SealedCatalog.decrypt(SealedCatalog.snapshotKey(connection), aad(connection, document.id), encrypted)
        return snapshot(JSONObject(bytes.decodeToString(throwOnInvalidSequence = true)))
    }

    override suspend fun upload(connection: Connection, snapshot: Snapshot): Document {
        val bytes = snapshot.encode().toString().encodeToByteArray()
        requireCatalog(bytes.size <= snapshotLimit, Problem.INVALID)
        val encrypted = SealedCatalog.encrypt(SealedCatalog.snapshotKey(connection), aad(connection, snapshot.id), bytes)
        val boundary = UUID.randomUUID().toString()
        val prefix = ("--$boundary\r\n" +
            "Content-Disposition: form-data; name=\"chat_id\"\r\n\r\n${connection.group}\r\n" +
            "--$boundary\r\nContent-Disposition: form-data; name=\"disable_notification\"\r\n\r\ntrue\r\n" +
            "--$boundary\r\nContent-Disposition: form-data; name=\"document\"; filename=\"catalog.bin\"\r\n" +
            "Content-Type: application/octet-stream\r\n\r\n").encodeToByteArray()
        val suffix = "\r\n--$boundary--\r\n".encodeToByteArray()
        val message = envelope(request("$origin/bot${connection.token}/sendDocument",
            "multipart/form-data; boundary=$boundary", prefix + encrypted + suffix, 128 * 1024, "sendDocument"), "sendDocument")
        return Document(snapshot.id, message.getJSONObject("document").getString("file_id"))
    }

    override fun linkReplacement(source: Connection, destination: Connection): Connection =
        destination.copy(replacementProof = encodeSecret(SealedCatalog.encrypt(
            SealedCatalog.snapshotKey(source), replacementContext(source, destination), byteArrayOf(1))))

    override fun verifiesReplacement(source: Connection, destination: Connection): Boolean {
        val proof = destination.replacementProof ?: return false
        if (source.project == destination.project || source.group == destination.group || proof.length > 64) return false
        return try {
            val bytes = decodeSecret(proof)
            bytes.size == 29 && SealedCatalog.decrypt(SealedCatalog.snapshotKey(source),
                replacementContext(source, destination), bytes).contentEquals(byteArrayOf(1))
        } catch (_: java.security.GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun replacementContext(source: Connection, destination: Connection): String =
        listOf("munassiq-replacement-1", source.project, source.group, destination.project, destination.group, destination.key)
            .joinToString(":")

    override suspend fun commit(connection: Connection, base: Pointer?, document: Document) =
        writeIndex(connection, base, base?.current, document)

    override suspend fun repair(connection: Connection, expected: Pointer?, previous: Document, document: Document) =
        writeIndex(connection, expected, previous, document)

    override suspend fun repin(connection: Connection, pointer: Pointer) {
        requirePinRight(connection)
        requireCatalog(this.pointer(connection) == null, Problem.CONFLICT)
        api(connection, "pinChatMessage", json("chat_id" to connection.group,
            "message_id" to pointer.message, "disable_notification" to true))
    }

    private suspend fun writeIndex(connection: Connection, base: Pointer?, previous: Document?, document: Document) {
        val index = json("format" to indexFormat, "project" to connection.project,
            "current" to document.encode(), "previous" to previous?.encode()).toString()
        val parameters = json("chat_id" to connection.group, "text" to index)
        if (base == null) {
            requirePinRight(connection)
            val message = api(connection, "sendMessage", parameters.put("disable_notification", true))
            requireCatalog(pointer(connection) == null, Problem.CONFLICT)
            api(connection, "pinChatMessage", json("chat_id" to connection.group,
                "message_id" to message.getLong("message_id"), "disable_notification" to true))
        } else {
            api(connection, "editMessageText", parameters.put("message_id", base.message))
        }
    }

    private fun aad(connection: Connection, id: String) = "munassiq-snapshot-1:${connection.project}:$id"

    companion object {
        private const val origin = "https://api.telegram.org"
        private const val indexFormat = "munassiq-telegram-index-1"
        private val tokenPattern = Regex("[0-9]{5,20}:[A-Za-z0-9_-]{20,100}")
        private fun validToken(token: String) = token.matches(tokenPattern)

        fun validateConnection(connection: Connection) {
            requireCatalog(validToken(connection.token), Problem.TOKEN)
            requireCatalog(connection.group < 0, Problem.GROUP)
            requireCatalog(connection.project.matches(Regex("[a-zA-Z0-9-]{1,64}")) &&
                decodeSecret(connection.key).size == 32, Problem.INPUT)
        }
    }
}

private fun requestTelegram(url: String, type: String?, body: ByteArray?, limit: Int): TelegramResponse {
    val connection = URL(url).openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12_000
        connection.readTimeout = 15_000
        if (body != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", type)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        val bytes = if (status in 200..299) connection.inputStream.readBounded(limit)
            else connection.errorStream?.readBounded(64 * 1024) ?: byteArrayOf()
        return TelegramResponse(status, connection.getHeaderFieldDate("Date", 0L), bytes)
    } finally {
        connection.disconnect()
    }
}
