package org.munassiq.app.telegram

import android.os.SystemClock
import org.json.JSONObject
import java.net.URL
import java.time.Instant
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

internal class TelegramTransport : CatalogTransport {
    private var botToken: String? = null
    private var botId = 0L
    private var retryAt = 0L
    private data class ServerTime(val reported: Instant, val observed: Long)
    @Volatile private var serverTime: ServerTime? = null

    fun estimatedTime(): Instant? {
        val anchor = serverTime ?: return null
        val age = SystemClock.elapsedRealtime() - anchor.observed
        return anchor.reported.plusMillis(age).takeIf { age in 0..60_000 }
    }

    fun writeTime(): Instant = estimatedTime() ?: throw CatalogFailure(Problem.CONNECTION)

    private fun request(url: String, type: String? = null, body: ByteArray? = null, limit: Int): ByteArray {
        requireCatalog(SystemClock.elapsedRealtime() >= retryAt, Problem.RATE_LIMIT)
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
            if (status == 429) {
                val error = connection.errorStream?.readBounded(64 * 1024)?.decodeToString()
                val retry = runCatching { JSONObject(error.orEmpty()).optJSONObject("parameters")?.optLong("retry_after") }.getOrNull()
                retryAt = SystemClock.elapsedRealtime() + (retry ?: 10L).coerceIn(1, 86_400) * 1000
                throw CatalogFailure(Problem.RATE_LIMIT)
            }
            requireCatalog(status in 200..299, if (status in 400..499) Problem.ACCESS else Problem.CONNECTION)
            val date = connection.getHeaderFieldDate("Date", 0L)
            serverTime = if (date > 0) ServerTime(Instant.ofEpochMilli(date), SystemClock.elapsedRealtime()) else null
            return connection.inputStream.readBounded(limit)
        } finally {
            connection.disconnect()
        }
    }

    private fun api(connection: Connection, method: String, parameters: JSONObject = JSONObject()): JSONObject =
        envelope(request("$origin/bot${connection.token}/$method", "application/json",
            parameters.toString().encodeToByteArray(), 1024 * 1024))

    private fun envelope(bytes: ByteArray): JSONObject {
        val response = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        requireCatalog(response.getBoolean("ok"), Problem.CONNECTION)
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

    override suspend fun pointer(connection: Connection): Pointer? {
        validateConnection(connection)
        val id = bot(connection)
        val chat = api(connection, "getChat", json("chat_id" to connection.group))
        requireCatalog(chat.getLong("id") == connection.group && chat.getString("type") in setOf("group", "supergroup") &&
            chat.optional("username") == null && (chat.optJSONArray("active_usernames")?.length() ?: 0) == 0, Problem.ACCESS)
        val pin = chat.optJSONObject("pinned_message") ?: return null
        requireCatalog(pin.optJSONObject("from")?.optLong("id") == id &&
            pin.optJSONObject("chat")?.optLong("id") == connection.group && pin.isNull("forward_origin"), Problem.INVALID)
        val content = JSONObject(pin.getString("text"))
        requireCatalog(content.getString("format") == indexFormat && content.getString("project") == connection.project, Problem.INVALID)
        return Pointer(pin.getLong("message_id"), document(content.getJSONObject("current")),
            content.optJSONObject("previous")?.let(::document))
    }

    override suspend fun download(connection: Connection, document: Document): Snapshot {
        val path = api(connection, "getFile", json("file_id" to document.file)).getString("file_path")
        requireCatalog(path.matches(Regex("[A-Za-z0-9_/-]+[A-Za-z0-9_./-]*")) &&
            path.split('/').none { it == ".." || it.isEmpty() }, Problem.INVALID)
        val encrypted = request("$origin/file/bot${connection.token}/$path", limit = snapshotLimit + 28)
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
            "multipart/form-data; boundary=$boundary", prefix + encrypted + suffix, 128 * 1024))
        return Document(snapshot.id, message.getJSONObject("document").getString("file_id"))
    }

    override suspend fun commit(connection: Connection, base: Pointer?, document: Document) {
        val index = json("format" to indexFormat, "project" to connection.project,
            "current" to document.encode(), "previous" to base?.current?.encode()).toString()
        val parameters = json("chat_id" to connection.group, "text" to index)
        if (base == null) {
            val membership = api(connection, "getChatMember", json("chat_id" to connection.group, "user_id" to bot(connection)))
            requireCatalog(membership.getString("status") == "administrator" &&
                membership.optBoolean("can_pin_messages"), Problem.ACCESS)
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

        fun validateConnection(connection: Connection) {
            requireCatalog(connection.token.matches(Regex("[0-9]{5,20}:[A-Za-z0-9_-]{20,100}")) &&
                connection.group < 0 && connection.project.matches(Regex("[a-zA-Z0-9-]{1,64}")) &&
                decodeSecret(connection.key).size == 32, Problem.INPUT)
        }
    }
}
