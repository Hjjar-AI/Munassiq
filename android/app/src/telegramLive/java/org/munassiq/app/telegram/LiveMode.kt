package org.munassiq.app.telegram

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

private val modeLock = Any()
private var liveMode: LiveMode? = null
internal fun createTelegramMode(context: Context): TelegramMode = synchronized(modeLock) {
    liveMode ?: LiveMode(context.applicationContext).also { liveMode = it }
}

private const val workspaceName = "catalog-workspace"
private const val tileDirectory = "osm-listing-tiles-v1"
private const val localKeyAlias = "munassiq.telegram.workspace.v1"
private const val inviteFormat = "munassiq-telegram-invite-1"
private const val ownerBackupFormat = "munassiq-telegram-owner-backup-1"

internal fun readWidgetWorkspace(context: Context): Pair<Workspace, Instant> =
    sealedWorkspace(context.filesDir.resolve(workspaceName), localKeyAlias).read() to Instant.now()

// Confirm workspace removal before deleting the key needed to read it.
internal suspend fun resetTelegramLocalData(context: Context) {
    cancelTelegramNotifications(context)
    WorkspaceFile(context.filesDir.resolve(workspaceName)).reset()
    synchronized(modeLock) { liveMode = null }
    KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(localKeyAlias)
    OsmPreview.clearCache(context.cacheDir.resolve(tileDirectory))
}
internal fun encodeSecret(value: ByteArray): String = Base64.encode(value)
internal fun decodeSecret(value: String): ByteArray = Base64.decode(value)

internal object SealedCatalog {
    private val random = SecureRandom()
    fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)

    fun encrypt(key: SecretKey, associatedData: String, bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(associatedData.encodeToByteArray())
        return cipher.iv + cipher.doFinal(bytes)
    }

    fun decrypt(key: SecretKey, associatedData: String, bytes: ByteArray): ByteArray {
        requireCatalog(bytes.size >= 28, Problem.INVALID)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(associatedData.encodeToByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12)
    }

    fun snapshotKey(connection: Connection) = SecretKeySpec(decodeSecret(connection.key), "AES")

    // PBKDF2-HMAC-SHA256 with one output block. Android 7 lacks the SHA256 PBKDF2 factory.
    fun inviteKey(password: String, salt: ByteArray): SecretKey {
        requireCatalog(password.length in 12..256 && salt.size == 16, Problem.INPUT)
        val mac = Mac.getInstance("HmacSHA256")
        val passwordBytes = password.encodeToByteArray()
        try {
            mac.init(SecretKeySpec(passwordBytes, "HmacSHA256"))
            var block = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
            val output = block.copyOf()
            repeat(599999) {
                block = mac.doFinal(block)
                for (index in output.indices) output[index] = (output[index].toInt() xor block[index].toInt()).toByte()
            }
            return SecretKeySpec(output, "AES").also { output.fill(0) }
        } finally {
            passwordBytes.fill(0)
        }
    }
}

private class LiveMode(private val context: Context) : TelegramMode {
    override val demo = false
    private val workspaceFile = context.filesDir.resolve(workspaceName)
    private val store = sealedWorkspace(workspaceFile, localKeyAlias)
    private val maps = OsmPreview(context.cacheDir.resolve(tileDirectory))

    private val transport = TelegramTransport()
    override val session = CatalogSession(store, transport, transport::writeTime) {
        transport.estimatedTime() ?: Instant.now()
    }

    override suspend fun mapPreviewAtZoom(pin: MapPin, zoom: Int) = maps.render(pin, zoom)

    override fun trustedTime() = transport.estimatedTime()

    override fun updateNotifications() {
        syncTelegramNotifications(context, session.state)
        runCatching { CatalogWidgets.render(context) }
    }

    override fun markEventsShown(snapshot: Snapshot) {
        session.state.published?.let { markTelegramEventsShown(context, snapshot, it) }
    }

    override suspend fun discoverGroup(token: String) = transport.discoverGroups(token.trim())

    private fun destination(token: String, group: String): Connection {
        val id = group.trim().toLongOrNull() ?: throw CatalogFailure(Problem.GROUP)
        val candidate = Connection(UUID.randomUUID().toString(), token.trim(), id,
            encodeSecret(SealedCatalog.randomBytes(32)), ownerId)
        transport.checkSetup(candidate)
        return candidate
    }

    override suspend fun create(token: String, group: String) = session.bootstrap(destination(token, group))

    override suspend fun importCatalog(token: String, group: String, bytes: ByteArray) {
        val contents = portableCatalog(bytes)
        session.beginMove(destination(token, group), contents)
    }

    override suspend fun importInvite(bytes: ByteArray, password: String) {
        val (selected, secret) = openInviteFile(bytes, password)
        if (secret == null) session.join(selected) else session.restoreOwner(selected, secret)
    }

    override suspend fun switchInvite(bytes: ByteArray, password: String) {
        val (selected, secret) = openInviteFile(bytes, password)
        requireCatalog(secret == null, Problem.FILE)
        session.switchCatalog(selected)
    }

    override suspend fun verifyOwnerBackup(bytes: ByteArray, password: String) {
        val (selected, secret) = openInviteFile(bytes, password)
        session.verifyOwnerBackup(selected, secret ?: throw CatalogFailure(Problem.FILE))
    }

    private fun openInviteFile(bytes: ByteArray, password: String): Pair<Connection, String?> {
        val envelope = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        val format = envelope.getString("format")
        if (listOf(inviteFormat, ownerBackupFormat).any { supported ->
                val prefix = supported.dropLast(1)
                format.startsWith(prefix) && (format.removePrefix(prefix).toIntOrNull() ?: 0) > 1
            }) throw CatalogFailure(Problem.OUTDATED)
        requireCatalog(format == inviteFormat || format == ownerBackupFormat, Problem.FILE)
        val salt = decodeSecret(envelope.getString("salt"))
        val encrypted = decodeSecret(envelope.getString("data"))
        requireCatalog(salt.size == 16 && encrypted.size >= 28, Problem.FILE)
        val data = try {
            SealedCatalog.decrypt(SealedCatalog.inviteKey(password, salt), format, encrypted)
        } catch (_: AEADBadTagException) {
            throw CatalogFailure(Problem.PASSWORD)
        }
        try {
            val payload = JSONObject(data.decodeToString(throwOnInvalidSequence = true))
            val selected = connection(if (format == inviteFormat) payload else payload.getJSONObject("connection"))
            TelegramTransport.validateConnection(selected)
            val secret = if (format == ownerBackupFormat) payload.getString("recovery").also {
                requireCatalog(decodeSecret(it).size == 32, Problem.FILE)
            } else null
            return selected to secret
        } finally {
            data.fill(0)
        }
    }

    override suspend fun exportInvite(actor: String?, password: String): ByteArray {
        return sealExport(inviteFormat, password) { session.invite(actor).encode() }
    }

    override suspend fun exportOwnerBackup(password: String): ByteArray {
        return sealExport(ownerBackupFormat, password) {
            val (selected, recovery) = session.ownerBackup { encodeSecret(SealedCatalog.randomBytes(32)) }
            json("connection" to selected.encode(), "recovery" to recovery)
        }
    }

    private suspend fun sealExport(format: String, password: String, payload: suspend () -> JSONObject): ByteArray {
        val salt = SealedCatalog.randomBytes(16)
        val key = SealedCatalog.inviteKey(password, salt)
        val content = payload().toString().encodeToByteArray()
        try {
            val sealed = SealedCatalog.encrypt(key, format, content)
            return json("format" to format, "salt" to encodeSecret(salt),
                "data" to encodeSecret(sealed)).toString().encodeToByteArray()
        } finally {
            content.fill(0)
        }
    }
}

internal fun sealedWorkspace(file: File, alias: String): WorkspaceFile {
    fun localKey(create: Boolean): SecretKey {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val present = keystore.getKey(alias, null) as? SecretKey
        if (present != null) return present
        requireCatalog(create && !file.exists(), Problem.STORAGE)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }
    return WorkspaceFile(file,
        seal = { SealedCatalog.encrypt(localKey(true), alias, it) },
        open = { SealedCatalog.decrypt(localKey(false), alias, it) })
}
