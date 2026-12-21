package org.munassiq.app.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import org.munassiq.app.data.ApiClient
import org.munassiq.app.data.ApiFailure
import org.munassiq.app.data.CacheDao
import org.munassiq.app.data.CacheDatabase
import org.munassiq.app.data.CachedResponse
import org.munassiq.app.data.Repository
import org.munassiq.app.data.SessionVault
import java.io.File
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class BackendLocalDataTest {
    @Test
    fun cachedQueriesAreIsolatedByAccountAndOnlyMatchingRowsAreReplaced() = runBlocking {
        withCache { cache ->
            val search = "events/?q=interviews"
            val otherSearch = "events/?q=psychology"
            cache.put(CachedResponse("guest", search, "public", 1))
            cache.put(CachedResponse("11", search, "account 11", 1))
            cache.put(CachedResponse("11", otherSearch, "alternate query", 2))
            cache.put(CachedResponse("22", search, "account 22", 3))
            cache.put(CachedResponse("11", search, "updated account 11", 4))

            assertEquals("public", cache.read("guest", search)?.body)
            assertEquals("updated account 11", cache.read("11", search)?.body)
            assertEquals("alternate query", cache.read("11", otherSearch)?.body)
            assertEquals("account 22", cache.read("22", search)?.body)
            assertNull(cache.read("22", otherSearch))
        }
    }

    @Test
    fun cacheExpiresOldRowsAndKeepsTheNewest250() = runBlocking {
        withCache { cache ->
            val cutoff = 100L
            cache.put(CachedResponse("guest", "events/old/", "expired", cutoff - 1))
            for (index in 0..250) {
                cache.put(CachedResponse("guest", "events/$index/", "$index", cutoff + index))
            }
            cache.expire(cutoff)
            assertNull(cache.read("guest", "events/old/"))
            assertEquals("0", cache.read("guest", "events/0/")?.body)

            cache.trim()
            assertNull(cache.read("guest", "events/0/"))
            for (index in 1..250) {
                assertEquals("$index", cache.read("guest", "events/$index/")?.body)
            }
        }
    }

    @Test
    fun signingOutWithNoServerStillClearsSessionPrivateCacheAndExports() = runBlocking {
        check(BuildConfig.IS_VALIDATION)
        val directory = File.createTempFile("backend-sign-out-", ".fixture", app.cacheDir).apply {
            check(delete() && mkdir())
        }
        val context = object : ContextWrapper(app) {
            override fun getCacheDir() = directory
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("${directory.name}-$name", mode)
        }
        try {
            withCache { cache ->
                val vault = SessionVault(context)
                val repository = Repository(context, ApiClient(vault), vault, cache)
                val path = "me/registrations/"
                val exports = directory.resolve("exports").apply { check(mkdir()) }
                exports.resolve("roster.csv").writeText("fixture data")
                vault.save(JSONObject().put("access_token", "fixture")
                    .put("user", JSONObject().put("id", 42)))
                cache.put(CachedResponse("42", path, "[]", System.currentTimeMillis()))
                assertEquals(42L, repository.user()?.getLong("id"))

                assertFalse(repository.signOut())
                assertNull(vault.read())
                assertNull(cache.read("42", path))
                assertFalse(exports.exists())
            }
        } finally {
            app.deleteSharedPreferences("${directory.name}-sessions")
            directory.deleteRecursively()
        }
    }

    @Test
    fun nestedServerErrorsLocalizeKnownMessagesAndKeepUserAuthoredReasons() {
        val configuration = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("ar")) }
        val arabic = app.createConfigurationContext(configuration)
        val detail = """{"email":["Enter a valid email address.","Enter a valid email address."],"reason":"Contact support about the duplicate listing."}"""
        val errors = localizedError(arabic, ApiFailure(400, detail)).lines()
        assertEquals(2, errors.size)
        assertEquals("${arabic.getString(R.string.email)}: ${arabic.getString(R.string.invalid_email)}", errors[0])
        assertEquals("${arabic.getString(R.string.reason)}: Contact support about the duplicate listing.", errors[1])
        assertEquals(arabic.getString(R.string.rate_limit_error), localizedError(arabic, ApiFailure(429, "")))
    }

    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun withCache(block: suspend (CacheDao) -> Unit) {
        val database = Room.inMemoryDatabaseBuilder(app, CacheDatabase::class.java).build()
        try {
            block(database.responses())
        } finally {
            database.close()
        }
    }
}
