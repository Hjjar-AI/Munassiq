package org.munassiq.app.telegram

import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.KeyStore
import java.security.cert.Certificate
import java.time.Instant
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

@RunWith(AndroidJUnit4::class)
class LiveFixturesTest {
    @Test
    fun ownerVerificationPersistsInSealedWorkspaceAndResetRemovesIt() = runBlocking {
        val directory = fixtureDirectory()
        val alias = "munassiq.instrumented.${UUID.randomUUID()}"
        val file = directory.resolve("workspace")
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            val now = Instant.parse("2026-01-05T05:00:00Z")
            val link = Connection("fixture", "fixture-token", -1, "fixture-key", ownerId)
            val transport = MemoryCatalog()
            val session = CatalogSession(sealedWorkspace(file, alias), transport) { now }
            session.bootstrap(link)
            val (owner, recovery) = session.ownerBackup { "fixture-recovery-secret" }
            assertFalse(sealedWorkspace(file, alias).read().ownerRecovery!!.verified)
            session.verifyOwnerBackup(owner, recovery)
            val restarted = sealedWorkspace(file, alias)
            assertTrue(restarted.read().ownerRecovery!!.verified)
            assertFalse(file.readBytes().decodeToString().contains(recovery))
            restarted.reset()
            keyStore.deleteEntry(alias)
            assertNull(sealedWorkspace(file, alias).read().connection)
            assertFalse(file.exists())
            val restored = CatalogSession(sealedWorkspace(file, alias), transport) { now }
            restored.restoreOwner(owner, recovery)
            assertEquals(owner, restored.state.connection)
            assertTrue(restored.state.ownerRecovery!!.verified)
        } finally {
            keyStore.deleteEntry(alias)
            directory.deleteRecursively()
        }
    }

    @Test
    fun tileResponseIsCachedWithinItsFreshnessWindow() = runBlocking {
        val directory = fixtureDirectory()
        val bytes = tileBytes()
        var calls = 0
        try {
            val previews = OsmPreview(directory) { address ->
                calls++
                tileResponse(address, 200, mapOf("Cache-Control" to "max-age=3600", "ETag" to "fixture"), bytes)
            }
            val pin = MapPin(33.51, 36.27)
            val first = previews.render(pin)
            val initialCalls = calls
            assertEquals(mapPreviewWidth, first.width)
            assertTrue(initialCalls > 0)
            assertEquals(mapPreviewHeight, previews.render(pin).height)
            assertEquals(initialCalls, calls)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun expiredTilesRevalidateAndReuseTheImageWhenProviderReturnsNotModified() = runBlocking {
        val directory = fixtureDirectory()
        val bytes = tileBytes()
        val pin = MapPin(33.51, 36.27)
        val originallyLoaded = mutableSetOf<String>()
        val revalidated = mutableSetOf<String>()
        try {
            OsmPreview(directory) { address ->
                originallyLoaded += address
                tileResponse(address, 200, mapOf("Cache-Control" to "max-age=0", "ETag" to "demo-tag"), bytes)
            }.render(pin)
            assertTrue(originallyLoaded.isNotEmpty())

            val reloaded = OsmPreview(directory) { address ->
                revalidated += address
                tileResponse(address, 304, mapOf("Cache-Control" to "max-age=3600"), onStatus = {
                    assertEquals("demo-tag", getRequestProperty("If-None-Match"))
                })
            }.render(pin)
            assertEquals(originallyLoaded, revalidated)
            assertEquals(mapPreviewWidth, reloaded.width)
            assertEquals(mapPreviewHeight, OsmPreview(directory) {
                error("Revalidated tile made an unnecessary network request")
            }.render(pin).height)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun throttledMapDoesNotImmediatelyRetryAndNoStoreTilesAreNeverSaved() = runBlocking {
        val directory = fixtureDirectory()
        val pin = MapPin(33.51, 36.27)
        try {
            var requests = 0
            val throttled = OsmPreview(directory) { address ->
                requests++
                tileResponse(address, 429, mapOf("Retry-After" to "60"))
            }
            repeat(2) { assertTrue(runCatching { throttled.render(pin) }.exceptionOrNull() is IOException) }
            assertEquals(1, requests)

            val bytes = tileBytes()
            val uncached = OsmPreview(directory) { address ->
                requests++
                tileResponse(address, 200, mapOf("Cache-Control" to "no-store"), bytes)
            }
            uncached.render(pin)
            val requestsPerRender = requests - 1
            assertTrue(requestsPerRender > 0)
            assertTrue(directory.listFiles().orEmpty().isEmpty())
            uncached.render(pin)
            assertEquals(1 + 2 * requestsPerRender, requests)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun unusableTileCanBeRetriedWithoutCachingTheFailedResponse() = runBlocking {
        val directory = fixtureDirectory()
        val pin = MapPin(33.51, 36.27)
        val bytes = tileBytes()
        var firstAddress: String? = null
        val requested = mutableListOf<String>()
        try {
            val map = OsmPreview(directory) { address ->
                requested += address
                val payload = if (firstAddress == null) {
                    firstAddress = address
                    "Temporary upstream page".encodeToByteArray()
                } else bytes
                tileResponse(address, 200, mapOf("Cache-Control" to "max-age=3600"), payload)
            }
            assertTrue(runCatching { map.render(pin) }.exceptionOrNull() is IOException)
            assertTrue(directory.listFiles().orEmpty().isEmpty())
            assertEquals(mapPreviewWidth, map.render(pin).width)
            assertEquals(2, requested.count { it == firstAddress })
            val fetched = requested.size
            map.render(pin)
            assertEquals(fetched, requested.size)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun sharedInviteExposesTheInviteMimeTypeAndExactFileContents() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = app.cacheDir.resolve("telegram-invites").resolve(UUID.randomUUID().toString())
        check(directory.mkdirs())
        val file = directory.resolve("Clinical teaching.mnsq")
        val sample = "Fixture invite file".encodeToByteArray()
        try {
            file.writeBytes(sample)
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.invites", file)
            assertEquals("content", uri.scheme)
            assertEquals(telegramInviteMime, app.contentResolver.getType(uri))
            val opened = checkNotNull(app.contentResolver.openInputStream(uri)).use { it.readBytes() }
            assertArrayEquals(sample, opened)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun tileBytes(): ByteArray {
        val tile = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        return try {
            ByteArrayOutputStream().use { out ->
                check(tile.compress(Bitmap.CompressFormat.PNG, 100, out))
                out.toByteArray()
            }
        } finally {
            tile.recycle()
        }
    }

    private fun tileResponse(
        address: String,
        status: Int,
        headers: Map<String, String>,
        bytes: ByteArray? = null,
        onStatus: HttpsURLConnection.() -> Unit = {}
    ): HttpsURLConnection = object : HttpsURLConnection(URL(address)) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getCipherSuite() = "fixture"
        override fun getLocalCertificates(): Array<Certificate>? = null
        override fun getServerCertificates(): Array<Certificate>? = null
        override fun getResponseCode(): Int {
            onStatus()
            return status
        }
        override fun getInputStream() = checkNotNull(bytes).inputStream()
        override fun getHeaderField(name: String?) = headers[name]
    }

    private fun fixtureDirectory() = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        .resolve("telegram-fixture-${UUID.randomUUID()}").apply { check(mkdir()) }

    private class MemoryCatalog : CatalogTransport {
        private val files = mutableMapOf<String, Snapshot>()
        private var pin: Pointer? = null
        override suspend fun pointer(connection: Connection) = pin
        override suspend fun download(connection: Connection, document: Document) = files.getValue(document.id)
        override suspend fun upload(connection: Connection, snapshot: Snapshot): Document {
            files[snapshot.id] = snapshot
            return Document(snapshot.id, snapshot.id)
        }
        override suspend fun commit(connection: Connection, base: Pointer?, document: Document) {
            check(base == pin)
            pin = Pointer(1, document, base?.current)
        }
    }
}
