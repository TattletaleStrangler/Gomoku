package com.oldmermaidman.gomoku.net

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * [ApiClient] against a real HTTP server, [MockWebServer] (TZ §11.3).
 *
 * These are JVM tests: the client talks to a local socket, so the refresh and retry
 * paths are exercised for real rather than against a mock.
 */
class ApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: ApiClient
    private lateinit var tokens: FakeSessionStore

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokens = FakeSessionStore()
        client = ApiClient(server.url("/"), tokens, OkHttpClient(), NetJson)
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun registerStoresTheSession() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(201).setBody(
                """{"accessToken":"a","refreshToken":"r","expiresIn":900,""" +
                    """"user":{"id":"u","nickname":"ann"}}"""
            )
        )

        val session = client.register("ann", "password-123")

        assertEquals("a", session.accessToken)
        assertEquals("ann", tokens.session()?.nickname)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/auth/register", request.path)
        assertTrue(request.body.readUtf8().contains("\"nickname\":\"ann\""))
    }

    @Test
    fun anExpiredTokenIsRefreshedBeforeTheCall() = runBlocking {
        tokens.save(Session("old", "refresh-1", 0L, "u", "ann"))
        server.enqueue(
            MockResponse().setBody(
                """{"accessToken":"new","refreshToken":"refresh-2","expiresIn":900,""" +
                    """"user":{"id":"u","nickname":"ann"}}"""
            )
        )
        server.enqueue(
            MockResponse().setBody("""{"id":"u","nickname":"ann","stats":{"wins":1,"losses":2,"draws":3}}""")
        )

        val profile = client.profile()

        assertEquals("ann", profile.nickname)
        assertEquals(1L, profile.stats.wins)
        assertEquals("new", tokens.session()?.accessToken)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("Bearer new", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun a401IsRetriedOnceAfterARefresh() = runBlocking {
        tokens.save(Session("a", "refresh-1", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":"TOKEN_EXPIRED"}"""))
        server.enqueue(
            MockResponse().setBody(
                """{"accessToken":"b","refreshToken":"refresh-2","expiresIn":900,""" +
                    """"user":{"id":"u","nickname":"ann"}}"""
            )
        )
        server.enqueue(MockResponse().setBody("""{"id":"u","nickname":"ann","stats":{}}"""))

        client.profile()

        assertEquals("/api/v1/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/me", server.takeRequest().path)
    }

    @Test
    fun aRejectedRefreshSignsThePlayerOut() = runBlocking {
        tokens.save(Session("a", "refresh-1", 0L, "u", "ann"))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":"TOKEN_INVALID"}"""))

        try {
            client.profile()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiError.TOKEN_INVALID, e.error)
        }
        assertNull(tokens.session())
    }

    @Test
    fun theErrorCodeAndDetailsAreMapped() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(
            MockResponse().setResponseCode(409).setBody(
                """{"code":"CELL_OCCUPIED","message":"taken","details":{"x":7,"y":7}}"""
            )
        )

        try {
            client.move("g", 12, 7, 7)
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiError.CELL_OCCUPIED, e.error)
            assertEquals(7, e.details?.get("x")?.jsonPrimitive?.int)
        }
    }

    @Test
    fun aMoveSendsTheExpectedPly() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(MockResponse().setBody(SNAPSHOT))

        client.move("g", 12, 7, 7)

        val request = server.takeRequest()
        assertEquals("/api/v1/games/g/moves", request.path)
        assertEquals("""{"ply":12,"x":7,"y":7}""", request.body.readUtf8())
    }

    @Test
    fun aNetworkFailureIsReportedAsNetwork() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.shutdown()

        try {
            client.profile()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiError.NETWORK, e.error)
        }
    }

    // ---- email and password reset (server V11) ------------------------------

    @Test
    fun savingAnEmailSendsTheAddressAndThePassword() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(
            MockResponse().setBody(
                """{"id":"u","nickname":"ann","stats":{},"pendingEmail":"owner@example.com"}"""
            )
        )

        val profile = client.saveEmail("owner@example.com", "password-123")

        assertEquals("owner@example.com", profile.pendingEmail)
        assertNull(profile.email)
        val request = server.takeRequest()
        assertEquals("/api/v1/me/email", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"email\":\"owner@example.com\""))
        assertTrue(body.contains("\"password\":\"password-123\""))
    }

    @Test
    fun confirmingTheEmailPostsTheSixDigits() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(
            MockResponse().setBody(
                """{"id":"u","nickname":"ann","stats":{},"email":"owner@example.com"}"""
            )
        )

        val profile = client.confirmEmail("482912")

        assertEquals("owner@example.com", profile.email)
        assertNull(profile.pendingEmail)
        val request = server.takeRequest()
        assertEquals("/api/v1/me/email/confirm", request.path)
        assertEquals("""{"code":"482912"}""", request.body.readUtf8())
    }

    @Test
    fun changingThePasswordCarriesTheCurrentOneAndTheSession() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(MockResponse().setResponseCode(204))

        client.changePassword("password-123", "new-password-456")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/me/password", request.path)
        assertEquals("Bearer a", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"currentPassword\":\"password-123\""))
        assertTrue(body.contains("\"newPassword\":\"new-password-456\""))
        // The device's own refresh token goes along, so the server keeps this session
        // and ends every other one.
        assertTrue(body.contains("\"refreshToken\":\"r\""))
    }

    @Test
    fun a401WithNoCodeIsStillTreatedAsAnExpiredToken() = runBlocking {
        tokens.save(Session("a", "refresh-1", Long.MAX_VALUE, "u", "ann"))
        // A filter or a proxy may answer 401 without the JSON body the API uses.
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(
            MockResponse().setBody(
                """{"accessToken":"b","refreshToken":"refresh-2","expiresIn":900,""" +
                    """"user":{"id":"u","nickname":"ann"}}"""
            )
        )
        server.enqueue(MockResponse().setBody("""{"id":"u","nickname":"ann","stats":{}}"""))

        assertEquals("ann", client.profile().nickname)
        assertEquals("/api/v1/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/me", server.takeRequest().path)
    }

    @Test
    fun aWrongCurrentPasswordComesBackAsBadCredentials() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(
            MockResponse().setResponseCode(401).setBody("""{"code":"BAD_CREDENTIALS"}""")
        )

        try {
            client.changePassword("not-my-password", "new-password-456")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiError.BAD_CREDENTIALS, e.error)
        }

        // A 401 that names a wrong password is not an expired token: no refresh, no retry.
        assertEquals(1, server.requestCount)
    }

    @Test
    fun thePasswordResetCallsAreOpenAndCarryTheirBodies() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        client.requestPasswordReset("ann", "owner@example.com")

        var request = server.takeRequest()
        assertEquals("/api/v1/auth/password-reset/request", request.path)
        assertNull("an open call carries no token", request.getHeader("Authorization"))
        assertEquals(
            """{"nickname":"ann","email":"owner@example.com"}""",
            request.body.readUtf8(),
        )

        server.enqueue(MockResponse().setResponseCode(204))
        client.confirmPasswordReset("ann", "482912", "new-password-456")

        request = server.takeRequest()
        assertEquals("/api/v1/auth/password-reset/confirm", request.path)
        assertNull(request.getHeader("Authorization"))
        assertEquals(
            """{"nickname":"ann","code":"482912","newPassword":"new-password-456"}""",
            request.body.readUtf8(),
        )
    }

    @Test
    fun theNewErrorCodesAreMapped() = runBlocking {
        tokens.save(Session("a", "r", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(
            MockResponse().setResponseCode(409).setBody("""{"code":"EMAIL_TAKEN"}""")
        )
        try {
            client.saveEmail("taken@example.com", "password-123")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiError.EMAIL_TAKEN, e.error)
        }

        server.enqueue(
            MockResponse().setResponseCode(400).setBody("""{"code":"CODE_INVALID"}""")
        )
        try {
            client.confirmEmail("000000")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiError.CODE_INVALID, e.error)
        }
    }

    // ---- the sign-in gate of TZ §11.3 --------------------------------------

    @Test
    fun `a fresh session is returned without a request`() = runBlocking {
        tokens.save(Session("access", "refresh-1", System.currentTimeMillis() + 600_000, "u", "ann"))

        assertEquals("access", client.validSession()?.accessToken)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a stale session is exchanged by validSession`() = runBlocking {
        tokens.save(Session("old", "refresh-1", 0L, "u", "ann"))
        server.enqueue(
            MockResponse().setBody(
                """{"accessToken":"new","refreshToken":"refresh-2","expiresIn":900,""" +
                    """"user":{"id":"u","nickname":"ann"}}"""
            )
        )

        assertEquals("new", client.validSession()?.accessToken)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun `a rejected refresh leaves nobody signed in`() = runBlocking {
        tokens.save(Session("old", "refresh-1", 0L, "u", "ann"))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":"TOKEN_INVALID"}"""))

        assertNull(client.validSession())
        assertNull(tokens.session())
    }

    @Test
    fun `a network failure is reported, not treated as signed out`() = runBlocking {
        tokens.save(Session("old", "refresh-1", 0L, "u", "ann"))
        server.shutdown()

        try {
            client.validSession()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiError.NETWORK, e.error)
        }
        // The tokens survive: the player is offline, not logged out.
        assertTrue(tokens.hasSession())
    }

    @Test
    fun `forceRefresh spends the refresh token even for a fresh session`() = runBlocking {
        tokens.save(Session("access", "refresh-1", Long.MAX_VALUE, "u", "ann"))
        server.enqueue(
            MockResponse().setBody(
                """{"accessToken":"b","refreshToken":"refresh-2","expiresIn":900,""" +
                    """"user":{"id":"u","nickname":"ann"}}"""
            )
        )

        assertEquals("b", client.forceRefresh()?.accessToken)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test
    fun `logout forgets the session even when the server is unreachable`() = runBlocking {
        tokens.save(Session("a", "refresh-1", Long.MAX_VALUE, "u", "ann"))
        server.shutdown()

        client.logout()

        assertNull(tokens.session())
    }

    @Test
    fun `without a stored session there is nothing to refresh`() = runBlocking {
        assertNull(client.validSession())
        assertNull(client.forceRefresh())
        assertEquals(0, server.requestCount)
    }

    private companion object {
        const val SNAPSHOT = """
            {
              "gameId": "g", "code": "0317", "rule": "FREESTYLE", "timeControl": "UNTIMED",
              "status": "ACTIVE", "you": "BLACK", "ply": 12, "turn": "BLACK",
              "moves": [], "clocks": {}, "serverTime": "2026-11-21T03:20:11.482Z",
              "result": "NONE", "finishReason": "NONE", "undoRemaining": 3
            }
        """
    }
}

/** An in-memory [SessionStore], so the JVM tests do not need a Context. */
private class FakeSessionStore : SessionStore {

    private var value: Session? = null

    override fun session(): Session? = value

    override fun save(session: Session) {
        value = session
    }

    override fun clear() {
        value = null
    }

    override fun hasSession(): Boolean = value != null
}