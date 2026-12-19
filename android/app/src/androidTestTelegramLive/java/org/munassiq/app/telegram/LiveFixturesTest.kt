package org.munassiq.app.telegram

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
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
        val tile = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().use { out ->
            tile.compress(Bitmap.CompressFormat.PNG, 100, out)
            tile.recycle()
            out.toByteArray()
        }
        var calls = 0
        try {
            val previews = OsmPreview(directory) { address ->
                calls++
                object : HttpsURLConnection(URL(address)) {
                    override fun connect() = Unit
                    override fun disconnect() = Unit
                    override fun usingProxy() = false
                    override fun getCipherSuite() = "fixture"
                    override fun getLocalCertificates(): Array<Certificate>? = null
                    override fun getServerCertificates(): Array<Certificate>? = null
                    override fun getResponseCode() = 200
                    override fun getInputStream() = bytes.inputStream()
                    override fun getHeaderField(name: String?) = when (name) {
                        "Cache-Control" -> "max-age=3600"
                        "ETag" -> "fixture"
                        else -> null
                    }
                }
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
