package com.oldmermaidman.gomoku.net

import android.util.Log
import com.oldmermaidman.gomoku.net.dto.BlockedPlayerDto
import com.oldmermaidman.gomoku.net.dto.ConfirmCodeRequest
import com.oldmermaidman.gomoku.net.dto.CreateGameRequest
import com.oldmermaidman.gomoku.net.dto.CredentialsRequest
import com.oldmermaidman.gomoku.net.dto.CrashReportRequest
import com.oldmermaidman.gomoku.net.dto.DeleteAccountRequest
import com.oldmermaidman.gomoku.net.dto.DrawDecisionRequest
import com.oldmermaidman.gomoku.net.dto.EmailRequest
import com.oldmermaidman.gomoku.net.dto.ErrorDto
import com.oldmermaidman.gomoku.net.dto.GameHistoryDto
import com.oldmermaidman.gomoku.net.dto.GameSnapshotDto
import com.oldmermaidman.gomoku.net.dto.JoinGameRequest
import com.oldmermaidman.gomoku.net.dto.LeaderboardRowDto
import com.oldmermaidman.gomoku.net.dto.LobbyGameDto
import com.oldmermaidman.gomoku.net.dto.MoveRequest
import com.oldmermaidman.gomoku.net.dto.PasswordChangeRequest
import com.oldmermaidman.gomoku.net.dto.PasswordResetConfirmRequest
import com.oldmermaidman.gomoku.net.dto.PasswordResetRequest
import com.oldmermaidman.gomoku.net.dto.ProfileDto
import com.oldmermaidman.gomoku.net.dto.QuickGameRequest
import com.oldmermaidman.gomoku.net.dto.RematchDecisionRequest
import com.oldmermaidman.gomoku.net.dto.ReportRequest
import com.oldmermaidman.gomoku.net.dto.RefreshTokenRequest
import com.oldmermaidman.gomoku.net.dto.TokenDto
import com.oldmermaidman.gomoku.net.dto.UndoDecisionRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * The REST half of the network layer (TZ §11.3): registration, rooms and moves.
 *
 * Every call is a suspending function that runs on [Dispatchers.IO] and either returns
 * the parsed DTO or throws an [ApiException]. A 401 is answered with one automatic
 * refresh and one retry; when the refresh fails the session is dropped and the caller
 * is told to show the sign-in screen.
 *
 * The socket is [GameSocket]'s business; commands always go over REST, exactly as the
 * server expects.
 */
class ApiClient(
    baseUrl: HttpUrl,
    private val tokens: SessionStore,
    private val http: OkHttpClient,
    private val json: Json = NetJson,
) {

    /** Everything under `/api/v1`; the prefix is added once, here. */
    private val apiBase: HttpUrl = baseUrl.newBuilder().addPathSegments("api/v1").build()

    /** The WebSocket endpoint (`GET /ws/game`), used by [GameSocket]. */
    val socketUrl: HttpUrl = baseUrl.newBuilder().addPathSegments("ws/game").build()

    /**
     * Serializes refreshes: a refresh token is single-use (the server rotates it), so
     * two concurrent refreshes would invalidate each other and sign the player out.
     */
    private val refreshMutex = Mutex()

    // ---------------------------------------------------------------- accounts

    /** Registers a new account and stores the session it returns. */
    suspend fun register(nickname: String, password: String): Session {
        val text = call(
            "POST",
            url("auth/register"),
            json.encodeToString(CredentialsRequest(nickname, password)),
            authorized = false,
        )
        return save(decode<TokenDto>(text))
    }

    /** Signs in and stores the session. */
    suspend fun login(nickname: String, password: String): Session {
        val text = call(
            "POST",
            url("auth/login"),
            json.encodeToString(CredentialsRequest(nickname, password)),
            authorized = false,
        )
        return save(decode<TokenDto>(text))
    }

    /**
     * Revokes the refresh token on the server and forgets the session locally. The
     * local tokens are dropped even when the server cannot be reached: staying signed
     * in on the device after the player asked to leave would be worse.
     */
    suspend fun logout() {
        val refresh = tokens.session()?.refreshToken
        try {
            if (refresh != null) {
                call(
                    "POST",
                    url("auth/logout"),
                    json.encodeToString(RefreshTokenRequest(refresh)),
                )
            }
        } catch (e: ApiException) {
            Log.w(TAG, "logout did not reach the server", e)
        } finally {
            tokens.clear()
        }
    }

    /** Deletes the account on the server and forgets the session. */
    suspend fun deleteAccount(password: String) {
        call("DELETE", url("auth/account"), json.encodeToString(DeleteAccountRequest(password)))
        tokens.clear()
    }

    /** The signed-in player's profile and record. */
    suspend fun profile(): ProfileDto = decode(call("GET", url("me")))

    /**
     * Starts saving an email on the profile: the password proves the session is yours
     * and a code goes to the address. Nothing is stored until [confirmEmail].
     */
    suspend fun saveEmail(email: String, password: String): ProfileDto = decode(
        call("POST", url("me/email"), json.encodeToString(EmailRequest(email, password))),
    )

    /** Confirms the pending address with the six digits from the letter. */
    suspend fun confirmEmail(code: String): ProfileDto = decode(
        call("POST", url("me/email/confirm"), json.encodeToString(ConfirmCodeRequest(code))),
    )

    /**
     * Changes the password under the current one. The refresh token of this device goes
     * with the request: the server keeps this session alive and ends every other one, so
     * a stolen token cannot survive the change.
     */
    suspend fun changePassword(currentPassword: String, newPassword: String) {
        call(
            "POST",
            url("me/password"),
            json.encodeToString(
                PasswordChangeRequest(
                    currentPassword = currentPassword,
                    newPassword = newPassword,
                    refreshToken = tokens.session()?.refreshToken,
                )
            ),
        )
    }

    /**
     * Asks for a password reset code. Open — the player is signed out by definition —
     * and always answered the same way, so it reveals nothing about the account.
     */
    suspend fun requestPasswordReset(nickname: String, email: String) {
        call(
            "POST",
            url("auth/password-reset/request"),
            json.encodeToString(PasswordResetRequest(nickname, email)),
            authorized = false,
        )
    }

    /** Replaces the password with the code from the letter; every session ends. */
    suspend fun confirmPasswordReset(nickname: String, code: String, newPassword: String) {
        call(
            "POST",
            url("auth/password-reset/confirm"),
            json.encodeToString(PasswordResetConfirmRequest(nickname, code, newPassword)),
            authorized = false,
        )
    }

    /** The top players by rating. */
    suspend fun leaderboard(limit: Int = 50): List<LeaderboardRowDto> = decode(
        call(
            "GET",
            url("leaderboard").newBuilder()
                .addQueryParameter("limit", limit.toString())
                .build(),
        ),
    )

    // ------------------------------------------------------------------- games

    /**
     * Sends one crash report the app kept from an earlier run. Open on the server (a
     * crash often happens before signing in) and never retried by itself: the journal
     * keeps the report until the next launch.
     */
    suspend fun sendCrash(report: CrashReportRequest) {
        call("POST", url("crash-reports"), json.encodeToString(report), authorized = false)
    }

    suspend fun createGame(
        rule: String,
        timeControl: String,
        color: String? = null,
        visibility: String? = null,
    ): GameSnapshotDto =
        decode(
            call(
                "POST",
                url("games"),
                json.encodeToString(CreateGameRequest(rule, timeControl, color, visibility)),
            ),
        )

    /** Quick match: joins the oldest public room with these settings, or opens one. */
    suspend fun quickGame(
        rule: String,
        timeControl: String,
        color: String? = null,
    ): GameSnapshotDto =
        decode(
            call(
                "POST",
                url("games/quick"),
                json.encodeToString(QuickGameRequest(rule, timeControl, color)),
            ),
        )

    /**
     * The open-games list, oldest first; every filter is optional. [color] is the colour
     * the **creator** took (or `ANY` for the rooms where the joiner still picks).
     */
    suspend fun lobby(
        rule: String? = null,
        timeControl: String? = null,
        color: String? = null,
    ): List<LobbyGameDto> {
        val builder = url("games/lobby").newBuilder()
        rule?.let { builder.addQueryParameter("rule", it) }
        timeControl?.let { builder.addQueryParameter("timeControl", it) }
        color?.let { builder.addQueryParameter("color", it) }
        return decode(call("GET", builder.build()))
    }

    /** The caller's finished games, newest first; the moves come from [game]. */
    suspend fun history(limit: Int = 20): List<GameHistoryDto> = decode(
        call(
            "GET",
            url("games/history").newBuilder()
                .addQueryParameter("limit", limit.toString())
                .build(),
        ),
    )

    suspend fun joinGame(code: String, color: String? = null): GameSnapshotDto =
        decode(call("POST", url("games/join"), json.encodeToString(JoinGameRequest(code, color))))

    suspend fun game(id: String): GameSnapshotDto = decode(call("GET", url("games/$id")))

    suspend fun move(id: String, ply: Int, x: Int, y: Int): GameSnapshotDto =
        decode(call("POST", url("games/$id/moves"), json.encodeToString(MoveRequest(ply, x, y))))

    suspend fun resign(id: String): GameSnapshotDto = decode(call("POST", url("games/$id/resign")))

    /** Offers a rematch of a finished game, or accepts the offer already made. */
    suspend fun rematch(id: String): GameSnapshotDto = decode(call("POST", url("games/$id/rematch")))

    suspend fun leave(id: String): GameSnapshotDto = decode(call("POST", url("games/$id/leave")))

    /** Stops being paired with the opponent of this game. */
    suspend fun block(id: String) {
        call("POST", url("games/$id/block"))
    }

    /** Reports the opponent of this game; [reason] is one of `NICKNAME`, `STALLING`, `CHEATING`, `OTHER`. */
    suspend fun report(id: String, reason: String) {
        call("POST", url("games/$id/report"), json.encodeToString(ReportRequest(reason)))
    }

    /** Everybody the caller has blocked, newest first (FEATURES.md). */
    suspend fun blocks(): List<BlockedPlayerDto> = decode(call("GET", url("blocks")))

    /** Lets one player back into matchmaking; unblocking twice is not an error. */
    suspend fun unblock(userId: String) {
        call("DELETE", url("blocks/$userId"))
    }

    /** Asks the opponent to take the last move back (FEATURES.md, online undo). */
    suspend fun requestUndo(id: String): GameSnapshotDto =
        decode(call("POST", url("games/$id/undo-request")))

    /** The opponent's answer to a pending request. */
    suspend fun decideUndo(id: String, accept: Boolean): GameSnapshotDto =
        decode(call("POST", url("games/$id/undo-decision"), json.encodeToString(UndoDecisionRequest(accept))))

    /** Offers a draw; the server gives the opponent ten seconds to answer. */
    suspend fun drawOffer(id: String): GameSnapshotDto =
        decode(call("POST", url("games/$id/draw-offer")))

    /** The opponent's answer to a draw offer. */
    suspend fun drawDecision(id: String, accept: Boolean): GameSnapshotDto =
        decode(call("POST", url("games/$id/draw-decision"), json.encodeToString(DrawDecisionRequest(accept))))

    /**
     * The opponent's answer to a rematch offer. Accepting returns the new game, the same
     * way the room of a rematch is returned; refusing returns the finished one.
     */
    suspend fun decideRematch(id: String, accept: Boolean): GameSnapshotDto =
        decode(call("POST", url("games/$id/rematch-decision"), json.encodeToString(RematchDecisionRequest(accept))))

    /** Withdraws the viewer's own rematch offer; the opponent's panel disappears. */
    suspend fun cancelRematch(id: String): GameSnapshotDto =
        decode(call("POST", url("games/$id/rematch-cancel")))

    // ----------------------------------------------------------------- session

    /**
     * A session whose access token is still good, refreshing it when needed. Null when
     * nobody is signed in or the refresh token was rejected; throws when the server
     * cannot be reached, so the caller can show "no connection" instead of "signed out".
     */
    suspend fun validSession(): Session? {
        val current = tokens.session() ?: return null
        if (current.isFresh(System.currentTimeMillis())) return current
        return try {
            refreshSession(current.accessToken)
        } catch (e: ApiException) {
            if (e.isAuthFailure) null else throw e
        }
    }

    /** Forces a refresh — used when the socket handshake is rejected as unauthorized. */
    suspend fun forceRefresh(): Session? {
        val current = tokens.session() ?: return null
        return try {
            refreshSession(current.accessToken)
        } catch (e: ApiException) {
            if (e.isAuthFailure) null else throw e
        }
    }

    // ---------------------------------------------------------------- internals

    /**
     * Exchanges the refresh token for a new pair. [stale] is the access token the failed
     * request used: when another thread has already refreshed, the stored token differs
     * and is returned instead of spending the refresh token a second time.
     */
    private suspend fun refreshSession(stale: String?): Session = refreshMutex.withLock {
        val current = tokens.session() ?: throw ApiException(ApiError.TOKEN_INVALID)
        if (stale != null && current.accessToken != stale) return@withLock current

        try {
            val text = call(
                "POST",
                url("auth/refresh"),
                json.encodeToString(RefreshTokenRequest(current.refreshToken)),
                authorized = false,
            )
            save(decode<TokenDto>(text))
        } catch (e: ApiException) {
            // A rejected refresh means the session is gone; drop the tokens here, once,
            // for every caller instead of in each of them.
            if (e.isAuthFailure) tokens.clear()
            throw e
        }
    }

    private fun save(token: TokenDto): Session {
        val now = System.currentTimeMillis()
        val session = Session(
            accessToken = token.accessToken,
            refreshToken = token.refreshToken,
            // expiresIn is seconds; a missing value leaves the token trusted for a
            // minute only, so the next call refreshes instead of failing.
            expiresAtMs = now + (token.expiresIn.takeIf { it > 0 } ?: 60L) * 1_000L,
            userId = token.user?.id.orEmpty(),
            nickname = token.user?.nickname.orEmpty(),
        )
        tokens.save(session)
        return session
    }

    private fun url(path: String): HttpUrl = apiBase.newBuilder().addPathSegments(path).build()

    /**
     * Performs one request and returns the response body as text.
     *
     * A 401 on an authorized call triggers exactly one refresh and one retry; a second
     * 401 is reported to the caller as an auth failure.
     */
    private suspend fun call(
        method: String,
        url: HttpUrl,
        body: String? = null,
        authorized: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        // Refresh before the call when the stored token is already past its lifetime:
        // a 401 round trip would otherwise be the normal path of every 16th minute.
        var access = if (authorized) {
            val session = tokens.session()
            if (session != null && !session.isFresh(System.currentTimeMillis())) {
                refreshSession(session.accessToken).accessToken
            } else {
                session?.accessToken
            }
        } else {
            null
        }
        var response = execute(method, url, body, access)

        if (response.code == 401 && authorized && tokenProblem(response)) {
            response.close()
            access = refreshSession(access).accessToken
            response = execute(method, url, body, access)
        }

        response.use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                Log.w(TAG, "$method ${url.encodedPath} -> ${r.code}: $text")
                throw errorFrom(r.code, text)
            }
            text
        }
    }

    private fun execute(method: String, url: HttpUrl, body: String?, access: String?): Response {
        val builder = Request.Builder().url(url)
        if (access != null) builder.header("Authorization", "Bearer $access")
        val requestBody = if (method == "GET") null else (body ?: "").toRequestBody(JSON_MEDIA)
        builder.method(method, requestBody)
        return try {
            http.newCall(builder.build()).execute()
        } catch (e: SocketTimeoutException) {
            throw ApiException(ApiError.TIMEOUT, e.message, cause = e)
        } catch (e: IOException) {
            throw ApiException(ApiError.NETWORK, e.message, cause = e)
        }
    }

    /**
     * True when a 401 means "this access token is no longer good" rather than "the
     * password you typed is wrong". The server answers `BAD_CREDENTIALS` with 401 too —
     * deleting the account, changing the email or the password all cost the current
     * password — and refreshing there would only spend the single-use refresh token on a
     * retry that cannot succeed.
     */
    private fun tokenProblem(response: Response): Boolean {
        val text = runCatching { response.peekBody(1_024).string() }.getOrNull().orEmpty()
        val code = runCatching { json.decodeFromString<ErrorDto>(text) }.getOrNull()?.code
        return code == null || code in TOKEN_PROBLEM_CODES
    }

    /** Turns an error response into an [ApiException]; the code is the contract. */
    private fun errorFrom(status: Int, text: String): ApiException {
        val dto = runCatching { json.decodeFromString<ErrorDto>(text) }.getOrNull()
        val code = dto?.code
        val error = when {
            code != null -> ApiError.fromWire(code)
            status == 401 -> ApiError.UNAUTHORIZED
            status == 429 -> ApiError.RATE_LIMITED
            status >= 500 -> ApiError.INTERNAL_ERROR
            else -> ApiError.UNKNOWN
        }
        return ApiException(error, dto?.message ?: text.take(200), dto?.details, status)
    }

    private inline fun <reified T> decode(text: String): T = try {
        json.decodeFromString<T>(text)
    } catch (e: Exception) {
        Log.w(TAG, "cannot parse the response", e)
        throw ApiException(ApiError.MALFORMED, e.message, cause = e)
    }

    private companion object {
        const val TAG = "ApiClient"
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        /** The codes a 401 can carry when the session itself is the problem. */
        val TOKEN_PROBLEM_CODES = setOf(
            "TOKEN_EXPIRED",
            "TOKEN_INVALID",
            "UNAUTHORIZED",
            "ACCOUNT_DELETED",
        )
    }
}
