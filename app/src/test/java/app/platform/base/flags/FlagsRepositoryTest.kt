package app.platform.base.flags

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FlagsRepositoryTest {
    private class MemoryStore : FlagsStore {
        var text: String? = null
        override fun load(): String? = text
        override fun save(text: String) {
            this.text = text
        }
    }

    private var response: FlagsFetch = FlagsFetch.Body("""[{"key":"diagnostics","enabled":true,"channel":"beta"}]""")
    private var networkDown = false
    private var token: String? = "t"
    private var tokenError: IOException? = null
    private var apiCalls = 0

    private val flags = FeatureFlags("beta", MemoryStore())

    private val api = object : FlagsApi {
        override suspend fun fetch(accessToken: String): FlagsFetch {
            apiCalls++
            if (networkDown) throw IOException("offline")
            return response
        }
    }

    private val repository = FlagsRepository(
        api = api,
        flags = flags,
        accessToken = {
            tokenError?.let { throw it }
            token
        },
    )

    @Test
    fun serverResponseUpdatesFlags() = runBlocking {
        assertEquals(RefreshResult.Updated(true), repository.refresh())
        assertTrue(flags.isEnabled("diagnostics"))
    }

    @Test
    fun sameResponseTwiceReportsNoChange() = runBlocking {
        repository.refresh()
        assertEquals(RefreshResult.Updated(false), repository.refresh())
    }

    @Test
    fun cacheIsKeptWhenServerFails() = runBlocking {
        repository.refresh()
        response = FlagsFetch.Failed(500)
        assertEquals(RefreshResult.Failed(500), repository.refresh())
        assertTrue(flags.isEnabled("diagnostics"))
    }

    @Test
    fun cacheIsKeptWithoutNetwork() = runBlocking {
        repository.refresh()
        networkDown = true
        assertEquals(RefreshResult.NoNetwork, repository.refresh())
        assertTrue(flags.isEnabled("diagnostics"))
    }

    @Test
    fun notSignedInDoesNotCallTheServer() = runBlocking {
        token = null
        assertEquals(RefreshResult.NotSignedIn, repository.refresh())
        assertEquals(0, apiCalls)
        assertFalse(flags.isEnabled("diagnostics"))
    }

    @Test
    fun tokenNetworkErrorMeansNoNetwork() = runBlocking {
        tokenError = IOException("offline")
        assertEquals(RefreshResult.NoNetwork, repository.refresh())
        assertEquals(0, apiCalls)
    }

    @Test
    fun brokenResponseIsFailedWithZeroCodeAndKeepsCache() = runBlocking {
        repository.refresh()
        response = FlagsFetch.Body("""{"message":"oops"}""")
        assertEquals(RefreshResult.Failed(0), repository.refresh())
        assertTrue(flags.isEnabled("diagnostics"))
    }

    @Test
    fun flagDisabledOnServerIsDisabledInApp() = runBlocking {
        repository.refresh()
        response = FlagsFetch.Body("""[{"key":"diagnostics","enabled":false,"channel":"beta"}]""")
        assertEquals(RefreshResult.Updated(true), repository.refresh())
        assertFalse(flags.isEnabled("diagnostics"))
    }
}
