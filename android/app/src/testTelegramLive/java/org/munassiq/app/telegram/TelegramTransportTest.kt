package org.munassiq.app.telegram

import kotlinx.coroutines.runBlocking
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

    private fun ok(result: JSONObject) = response(200, json("ok" to true, "result" to result))
    private fun response(code: Int, body: JSONObject) = TelegramResponse(code, anchor.toEpochMilli(), body.toString().encodeToByteArray())
}
