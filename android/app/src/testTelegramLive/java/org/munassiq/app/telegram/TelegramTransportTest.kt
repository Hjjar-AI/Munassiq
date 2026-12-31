package org.munassiq.app.telegram

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import javax.net.ssl.SSLHandshakeException

class TelegramTransportTest {
    private val anchor = Instant.parse("2026-01-05T05:00:00Z")
    private val link = Connection("fixture", listOf("123456", "a".repeat(26)).joinToString(":"), -1001234567890,
        encodeSecret(ByteArray(32)), ownerId)

    @Test
    fun replacementProofRecognizesTheSameMoveAfterInviteSerialization() {
        val transport = TelegramTransport({ _, _, _, _ -> error("The invite proof is verified locally") }, { 1L })
        val target = link.copy(project = "replacement", group = -2, key = encodeSecret(ByteArray(32) { 1 }))
        val proof = transport.linkReplacement(link, target).copy(actor = null)
        val decoded = connection(JSONObject(proof.encode().toString()))
        assertTrue(transport.verifiesReplacement(link, decoded))
        assertFalse(transport.verifiesReplacement(link, target))
        assertFalse(transport.verifiesReplacement(link, decoded.copy(project = "unrelated")))
        assertFalse(transport.verifiesReplacement(link, decoded.copy(group = -3)))
        assertFalse(transport.verifiesReplacement(link.copy(project = "unrelated"), decoded))
    }

    @Test
    fun checksSupergroupAndPinRightsBeforeSetup() {
        var type = "supergroup"
        var pinRight = true
        val transport = TelegramTransport({ url, _, _, _ ->
            when (url.substringAfterLast('/')) {
                "getMe" -> ok(json("id" to 123456, "is_bot" to true))
                "getChat" -> ok(json("id" to link.group, "type" to type))
                "getChatMember" -> ok(json("status" to "administrator", "can_pin_messages" to pinRight))
                else -> error("Unexpected API method")
            }
        }, { 1L })
        transport.checkSetup(link)
        assertEquals(anchor, transport.estimatedTime())
        pinRight = false
        assertEquals(Problem.PIN_PERMISSION, assertThrows(CatalogFailure::class.java) { transport.checkSetup(link) }.problem)
        type = "group"
        assertEquals(Problem.SUPERGROUP, assertThrows(CatalogFailure::class.java) { transport.checkSetup(link) }.problem)
    }

    @Test
    fun distinguishesThrottlingMigrationAndTls() = runBlocking {
        var elapsed = 1L
        var requests = 0
        val transport = TelegramTransport({ _, _, _, _ ->
            ++requests
            when (requests) {
                1 -> response(429, json("parameters" to json("retry_after" to 5)))
                2 -> response(400, json("parameters" to json("migrate_to_chat_id" to -1001234567890L)))
                else -> throw SSLHandshakeException("fixture")
            }
        }, { elapsed })
        suspend fun expect(problem: Problem) {
            try { transport.pointer(link); fail("Expected $problem") }
            catch (error: CatalogFailure) { assertEquals(problem, error.problem) }
        }
        expect(Problem.RATE_LIMIT)
        expect(Problem.RATE_LIMIT)
        assertEquals(1, requests)
        elapsed += 5001
        expect(Problem.MIGRATED)
        expect(Problem.TLS)
    }

    @Test
    fun multipartUploadAndVerifiedSnapshotDownload() = runBlocking {
        val item = Snapshot(link.project, published = anchor, rota = ownerRota())
        val sealed = SealedCatalog.encrypt(SealedCatalog.snapshotKey(link),
            "munassiq-snapshot-1:${link.project}:${item.id}", item.encode().toString().encodeToByteArray())
        val transport = TelegramTransport({ url, mime, body, _ ->
            when (url.substringAfterLast('/')) {
                "sendDocument" -> {
                    assertTrue(mime.orEmpty().startsWith("multipart/form-data; boundary="))
                    val multipart = requireNotNull(body).decodeToString()
                    assertTrue(multipart.contains("name=\"chat_id\""))
                    assertTrue(multipart.contains(link.group.toString()))
                    assertTrue(multipart.contains("name=\"document\""))
                    ok(json("document" to json("file_id" to "uploaded")))
                }
                "getFile" -> ok(json("file_path" to "documents/catalog.bin"))
                "catalog.bin" -> TelegramResponse(200, anchor.toEpochMilli(), sealed)
                else -> error("Unexpected API method")
            }
        }, { 1L })
        val document = transport.upload(link, item)
        assertEquals(Document(item.id, "uploaded"), document)
        assertEquals(item, transport.download(link, document))
    }

    @Test
    fun discoversUniqueSupergroupsFromRecentMessagesAndMembershipUpdates() {
        fun chat(id: Long, type: String) = json("chat" to json("id" to id, "type" to type))
        val another = -1009876543210L
        val updates = JSONArray().put(json("message" to chat(link.group, "supergroup")))
            .put(json("my_chat_member" to chat(another, "supergroup")))
            .put(json("message" to chat(3456, "private")))
            .put(json("message" to chat(-9999, "group")))
            .put(json("message" to chat(link.group, "supergroup")))
            .put(json("channel_post" to chat(-1001111111111L, "channel")))
        val transport = TelegramTransport({ url, _, body, _ ->
            assertEquals("getUpdates", url.substringAfterLast('/'))
            val request = JSONObject(requireNotNull(body).decodeToString())
            assertEquals(0, request.getInt("timeout"))
            response(200, json("ok" to true, "result" to updates))
        }, { 1L })
        assertEquals(listOf(link.group, another), transport.discoverGroups(link.token))
    }

    @Test
    fun readsCurrentAndPreviousCatalogPinsAndDetectsAnOrdinaryPinnedMessage() = runBlocking {
        val index = json("format" to "munassiq-telegram-index-1", "project" to link.project,
            "current" to json("id" to "current", "file" to "catalog-current"),
            "previous" to json("id" to "previous", "file" to "catalog-previous"))
        var pin: JSONObject? = json("message_id" to 10, "from" to json("id" to 123456),
            "chat" to json("id" to link.group), "text" to index.toString())
        val transport = TelegramTransport({ url, _, _, _ ->
            when (url.substringAfterLast('/')) {
                "getMe" -> ok(json("id" to 123456, "is_bot" to true))
                "getChat" -> ok(json("id" to link.group, "type" to "supergroup", "pinned_message" to pin))
                else -> error("Unexpected API method")
            }
        }, { 1L })
        val expected = Pointer(10, Document("current", "catalog-current"), Document("previous", "catalog-previous"))
        assertEquals(expected, transport.pointer(link))
        pin = requireNotNull(pin).put("text", "Room changed to the main hall")
        val failure = runCatching { transport.pointer(link) }.exceptionOrNull() as? CatalogFailure
        assertEquals(Problem.FOREIGN_PIN, failure?.problem)
        pin = null
        assertNull(transport.pointer(link))
    }

    private fun ok(result: JSONObject) = response(200, json("ok" to true, "result" to result))
    private fun response(code: Int, body: JSONObject) = TelegramResponse(code, anchor.toEpochMilli(), body.toString().encodeToByteArray())
}
