package com.oldmermaidman.gomoku.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mapping from the server's error codes to the client's enum (TZ_BACKEND.md §7.3).
 *
 * A code the client does not know must not crash it or be shown raw: it becomes
 * [ApiError.UNKNOWN], and the generic message is used.
 */
class ApiErrorTest {

    @Test
    fun knownCodesAreMapped() {
        assertEquals(ApiError.CELL_OCCUPIED, ApiError.fromWire("CELL_OCCUPIED"))
        assertEquals(ApiError.UNDO_TOO_LATE, ApiError.fromWire("UNDO_TOO_LATE"))
        assertEquals(ApiError.UNDO_LIMIT_REACHED, ApiError.fromWire("UNDO_LIMIT_REACHED"))
        assertEquals(ApiError.NICKNAME_TAKEN, ApiError.fromWire("NICKNAME_TAKEN"))
        assertEquals(ApiError.PAYLOAD_TOO_LARGE, ApiError.fromWire("PAYLOAD_TOO_LARGE"))
        assertEquals(ApiError.METHOD_NOT_ALLOWED, ApiError.fromWire("METHOD_NOT_ALLOWED"))
    }

    /**
     * Every code of the server's own `ApiError` (TZ_BACKEND.md §7) must have a message
     * here. A code added on the server and forgotten in the app is shown as "unknown
     * error", and no other test would notice it: the protocol stays green while the
     * player reads a generic line (BUGS.md, B12).
     */
    @Test
    fun everyServerCodeIsMapped() {
        val serverCodes = listOf(
            "VALIDATION_FAILED", "NICKNAME_TAKEN", "EMAIL_TAKEN", "CODE_INVALID",
            "BAD_CREDENTIALS", "TOKEN_INVALID", "TOKEN_EXPIRED", "ACCOUNT_DELETED",
            "UNAUTHORIZED", "NOT_A_PARTICIPANT", "NOT_FOUND", "GAME_NOT_FOUND",
            "ROOM_NOT_FOUND", "ROOM_FULL", "SELF_JOIN", "ACTIVE_GAME_EXISTS",
            "GAME_FINISHED", "REMATCH_NOT_ALLOWED", "REMATCH_NOT_REQUESTED",
            "REMATCH_LIMIT_REACHED", "NOT_YOUR_TURN", "WRONG_PLY", "CELL_OCCUPIED",
            "FORBIDDEN_MOVE", "OUT_OF_BOARD", "UNDO_NOT_ALLOWED", "UNDO_TOO_LATE",
            "UNDO_LIMIT_REACHED", "UNDO_ALREADY_REQUESTED", "UNDO_NOT_REQUESTED",
            "DRAW_ALREADY_REQUESTED", "DRAW_NOT_REQUESTED", "DRAW_LIMIT_REACHED",
            "REQUEST_ALREADY_PENDING", "BANNED", "RATE_LIMITED", "PAYLOAD_TOO_LARGE",
            "METHOD_NOT_ALLOWED", "INTERNAL_ERROR",
        )

        val unknown = serverCodes.filter { ApiError.fromWire(it) == ApiError.UNKNOWN }
        assertTrue("codes without a translation: $unknown", unknown.isEmpty())
    }

    @Test
    fun anUnknownCodeBecomesUnknown() {
        assertEquals(ApiError.UNKNOWN, ApiError.fromWire("SOMETHING_NEW"))
        assertEquals(ApiError.UNKNOWN, ApiError.fromWire(null))
        assertEquals(ApiError.UNKNOWN, ApiError.fromWire(""))
    }

    @Test
    fun everyCodeHasAMessage() {
        ApiError.entries.forEach { error ->
            assertTrue("$error has no message", error.messageRes != 0)
        }
    }

    @Test
    fun onlySessionFailuresAreAuthFailures() {
        assertTrue(ApiException(ApiError.TOKEN_EXPIRED).isAuthFailure)
        assertTrue(ApiException(ApiError.TOKEN_INVALID).isAuthFailure)
        assertTrue(ApiException(ApiError.UNAUTHORIZED).isAuthFailure)
        assertTrue(ApiException(ApiError.ACCOUNT_DELETED).isAuthFailure)
        assertFalse(ApiException(ApiError.CELL_OCCUPIED).isAuthFailure)
        assertFalse(ApiException(ApiError.NETWORK).isAuthFailure)
    }
}