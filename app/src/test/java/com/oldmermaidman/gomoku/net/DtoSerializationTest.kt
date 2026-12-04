package com.oldmermaidman.gomoku.net

import com.oldmermaidman.gomoku.net.dto.BlockedPlayerDto
import com.oldmermaidman.gomoku.net.dto.ConfirmCodeRequest
import com.oldmermaidman.gomoku.net.dto.CreateGameRequest
import com.oldmermaidman.gomoku.net.dto.CredentialsRequest
import com.oldmermaidman.gomoku.net.dto.DeleteAccountRequest
import com.oldmermaidman.gomoku.net.dto.DrawDecisionRequest
import com.oldmermaidman.gomoku.net.dto.EmailRequest
import com.oldmermaidman.gomoku.net.dto.GameEventDto
import com.oldmermaidman.gomoku.net.dto.GameHistoryDto
import com.oldmermaidman.gomoku.net.dto.GameSnapshotDto
import com.oldmermaidman.gomoku.net.dto.JoinGameRequest
import com.oldmermaidman.gomoku.net.dto.LeaderboardRowDto
import com.oldmermaidman.gomoku.net.dto.LobbyGameDto
import com.oldmermaidman.gomoku.net.dto.MoveRequest
import com.oldmermaidman.gomoku.net.dto.PasswordChangeRequest
import com.oldmermaidman.gomoku.net.dto.PasswordResetConfirmRequest
import com.oldmermaidman.gomoku.net.dto.PasswordResetRequest
import com.oldmermaidman.gomoku.net.dto.QuickGameRequest
import com.oldmermaidman.gomoku.net.dto.RefreshTokenRequest
import com.oldmermaidman.gomoku.net.dto.RematchDecisionRequest
import com.oldmermaidman.gomoku.net.dto.ReportRequest
import com.oldmermaidman.gomoku.net.dto.UndoDecisionRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The DTOs against the shapes the server actually sends (TZ_BACKEND.md §7, §8).
 *
 * The backend omits null fields, so "a missing key" and "a null value" have to mean the
 * same thing to the client; every optional field therefore has a default.
 */
class DtoSerializationTest {

    private val json = NetJson

    @Test
    fun aSnapshotWithOmittedNullsIsDecoded() {
        val wire = """
            {
              "gameId": "6f1c",
              "code": "4821",
              "rule": "RENJU",
              "timeControl": "RAPID",
              "status": "ACTIVE",
              "black": {"userId": "a", "nickname": "ann"},
              "white": {"userId": "b", "nickname": "bob"},
              "you": "BLACK",
              "ply": 12,
              "turn": "BLACK",
              "moves": [{"ply":1,"x":7,"y":7,"color":"BLACK"}],
              "clocks": {"blackRemainingMs": 812340, "whiteRemainingMs": 795120, "running": "BLACK"},
              "serverTime": "2026-11-21T03:20:11.482Z",
              "result": "NONE",
              "finishReason": "NONE",
              "undoRemaining": 3
            }
        """.trimIndent()

        val snapshot = json.decodeFromString<GameSnapshotDto>(wire)

        assertEquals("6f1c", snapshot.gameId)
        assertEquals(1, snapshot.moves.size)
        assertEquals(7, snapshot.moves[0].x)
        assertEquals(812340L, snapshot.clocks?.blackRemainingMs)
        assertEquals(3, snapshot.undoRemaining)
        assertNull(snapshot.undo)
        assertNull(snapshot.lastUndoneMove)
        // An older server sends no flag at all: a live player must read as not deleted.
        assertFalse(snapshot.black!!.deleted)
    }

    /** The server flags an anonymised account in the snapshot and in the history. */
    @Test
    fun anAnonymisedPlayerIsFlagged() {
        val snapshot = json.decodeFromString<GameSnapshotDto>(
            """{"gameId":"g","white":{"nickname":"del_0123456789abcdef","deleted":true}}""",
        )
        assertEquals(true, snapshot.white?.deleted)

        val history = json.decodeFromString<List<GameHistoryDto>>(
            """[{"gameId":"g","opponentNickname":"del_0123456789abcdef","opponentDeleted":true}]""",
        )
        assertEquals(true, history[0].opponentDeleted)
    }

    @Test
    fun aPendingUndoAndAGhostAreDecoded() {
        val wire = """
            {
              "gameId": "g", "code": "0317", "rule": "FREESTYLE", "timeControl": "UNTIMED",
              "status": "ACTIVE", "you": "WHITE", "ply": 3, "turn": "WHITE",
              "moves": [
                {"ply":1,"x":0,"y":0,"color":"BLACK"},
                {"ply":2,"x":1,"y":1,"color":"WHITE"}
              ],
              "clocks": {},
              "serverTime": "2026-11-21T03:20:11.482Z",
              "result": "NONE", "finishReason": "NONE", "undoRemaining": 2,
              "undo": {"requestedBy": "WHITE", "deadline": "2026-11-21T03:20:14.482Z", "ply": 2},
              "lastUndoneMove": {"ply": 2, "x": 1, "y": 1, "color": "WHITE"}
            }
        """.trimIndent()

        val snapshot = json.decodeFromString<GameSnapshotDto>(wire)

        assertEquals("WHITE", snapshot.undo?.requestedBy)
        assertEquals(2, snapshot.undo?.ply)
        assertEquals(1, snapshot.lastUndoneMove?.x)
        // An untimed game sends an empty clocks object, not a missing one.
        assertNull(snapshot.clocks?.blackRemainingMs)
        assertNull(snapshot.clocks?.whiteRemainingMs)
    }

    @Test
    fun aPongCarriesNoGame() {
        val event = json.decodeFromString<GameEventDto>("""{"type":"PONG"}""")
        assertEquals("PONG", event.type)
        assertNull(event.game)
    }

    /**
     * The request bodies of the account endpoints — the half of the protocol the client
     * sends rather than receives. No other test spells these out, and a renamed field
     * would otherwise reach the server as a 400 with no test pointing at the cause.
     */
    @Test
    fun theAccountRequestsMatchTheWire() {
        assertEquals(
            """{"nickname":"ann","password":"password-123"}""",
            json.encodeToString(CredentialsRequest("ann", "password-123")),
        )
        assertEquals("""{"refreshToken":"r"}""", json.encodeToString(RefreshTokenRequest("r")))
        assertEquals(
            """{"password":"password-123"}""",
            json.encodeToString(DeleteAccountRequest("password-123")),
        )
        assertEquals(
            """{"email":"a@b.co","password":"password-123"}""",
            json.encodeToString(EmailRequest("a@b.co", "password-123")),
        )
        assertEquals("""{"code":"482912"}""", json.encodeToString(ConfirmCodeRequest("482912")))
        assertEquals(
            """{"nickname":"ann","email":"a@b.co"}""",
            json.encodeToString(PasswordResetRequest("ann", "a@b.co")),
        )
        assertEquals(
            """{"nickname":"ann","code":"482912","newPassword":"new-password-456"}""",
            json.encodeToString(PasswordResetConfirmRequest("ann", "482912", "new-password-456")),
        )
        // The device's own refresh token is optional: without it the server revokes every
        // session, so the key must disappear rather than travel as null.
        assertEquals(
            """{"currentPassword":"password-123","newPassword":"new-password-456"}""",
            json.encodeToString(PasswordChangeRequest("password-123", "new-password-456")),
        )
        assertEquals(
            """{"currentPassword":"password-123","newPassword":"new-password-456","refreshToken":"r"}""",
            json.encodeToString(PasswordChangeRequest("password-123", "new-password-456", "r")),
        )
    }

    @Test
    fun theGameRequestsMatchTheWire() {
        assertEquals("""{"ply":1,"x":7,"y":7}""", json.encodeToString(MoveRequest(1, 7, 7)))
        assertEquals("""{"accept":false}""", json.encodeToString(UndoDecisionRequest(false)))
    }

    @Test
    fun theColourIsSentOnlyWhenThePlayerChoseOne() {
        assertEquals(
            """{"rule":"FREESTYLE","timeControl":"UNTIMED","color":"ANY"}""",
            json.encodeToString(CreateGameRequest("FREESTYLE", "UNTIMED", "ANY")),
        )
        assertEquals(
            """{"rule":"FREESTYLE","timeControl":"UNTIMED"}""",
            json.encodeToString(CreateGameRequest("FREESTYLE", "UNTIMED")),
        )
        assertEquals(
            """{"code":"0317","color":"WHITE"}""",
            json.encodeToString(JoinGameRequest("0317", "WHITE")),
        )
        assertEquals(
            """{"code":"0317"}""",
            json.encodeToString(JoinGameRequest("0317")),
        )
    }

    @Test
    fun theQuickMatchAndLobbyDtosMatchTheWire() {
        assertEquals(
            """{"rule":"FREESTYLE","timeControl":"RAPID"}""",
            json.encodeToString(QuickGameRequest("FREESTYLE", "RAPID")),
        )
        assertEquals(
            """{"rule":"FREESTYLE","timeControl":"RAPID","color":"WHITE"}""",
            json.encodeToString(QuickGameRequest("FREESTYLE", "RAPID", "WHITE")),
        )
        assertEquals(
            """{"rule":"FREESTYLE","timeControl":"RAPID","visibility":"PUBLIC"}""",
            json.encodeToString(CreateGameRequest("FREESTYLE", "RAPID", visibility = "PUBLIC")),
        )

        val lobby = json.decodeFromString<List<LobbyGameDto>>(
            """[{"gameId":"g","code":"0317","rule":"RENJU","timeControl":"BLITZ","creatorColor":"ANY","creatorNickname":"ann"}]""",
        )
        assertEquals(1, lobby.size)
        assertEquals("0317", lobby[0].code)
        assertEquals("ann", lobby[0].creatorNickname)
        assertEquals("ANY", lobby[0].creatorColor)
    }

    @Test
    fun theHistoryRowReadsFromTheWire() {
        val rows = json.decodeFromString<List<GameHistoryDto>>(
            """[{"gameId":"g","rule":"RENJU","timeControl":"BLITZ","ranked":true,""" +
                """"result":"WHITE_WIN","finishReason":"RESIGN","you":"WHITE",""" +
                """"opponentNickname":"ann","opponentRating":1184,"ratingDelta":16,""" +
                """"moveCount":24}]""",
        )

        assertEquals(1, rows.size)
        assertEquals("WHITE", rows[0].you)
        assertEquals(16, rows[0].ratingDelta)
        assertEquals(1184, rows[0].opponentRating)
        assertEquals(24, rows[0].moveCount)
    }

    @Test
    fun theLeaderboardRowReadsFromTheWire() {
        val rows = json.decodeFromString<List<LeaderboardRowDto>>(
            """[{"rank":1,"userId":"u","nickname":"ann","rating":2032,"wins":7,"losses":2,"draws":1}]""",
        )

        assertEquals(1, rows.size)
        assertEquals(1, rows[0].rank)
        assertEquals("ann", rows[0].nickname)
        assertEquals(2032, rows[0].rating)
        assertEquals(7L, rows[0].wins)
    }

    @Test
    fun theRematchOfferComesFromTheSnapshot() {
        val dto = json.decodeFromString<GameSnapshotDto>(
            """{"gameId":"g","status":"FINISHED","rematchGameId":"r"}""",
        )

        assertEquals("r", dto.rematchGameId)
    }

    @Test
    fun theReportRequestCarriesTheReason() {
        assertEquals("""{"reason":"CHEATING"}""", json.encodeToString(ReportRequest("CHEATING")))
    }

    @Test
    fun theDrawOfferComesFromTheSnapshot() {
        val dto = json.decodeFromString<GameSnapshotDto>(
            """{"gameId":"g","status":"ACTIVE","drawRemaining":2,""" +
                """"draw":{"requestedBy":"BLACK","deadline":"2026-11-21T03:20:14.482Z"}}""",
        )

        assertEquals(2, dto.drawRemaining)
        assertEquals("BLACK", dto.draw?.requestedBy)
    }

    @Test
    fun theDrawDecisionCarriesTheAnswer() {
        assertEquals("""{"accept":true}""", json.encodeToString(DrawDecisionRequest(true)))
    }

    @Test
    fun theBlockListComesWithNames() {
        val rows = json.decodeFromString<List<BlockedPlayerDto>>(
            """[{"userId":"u1","nickname":"bob","blockedAt":"2026-11-26T18:00:00Z"}]""",
        )

        assertEquals(1, rows.size)
        assertEquals("u1", rows[0].userId)
        assertEquals("bob", rows[0].nickname)
        assertEquals("2026-11-26T18:00:00Z", rows[0].blockedAt)
    }

    @Test
    fun anUnknownFieldDoesNotBreakTheClient() {
        val snapshot = json.decodeFromString<GameSnapshotDto>("""{"gameId":"g","newField":42}""")
        assertEquals("g", snapshot.gameId)
        assertEquals("NONE", snapshot.result)
    }

    /** A finished game with a rematch on the table: who asked, until when, and how many are left. */
    @Test
    fun aPendingRematchOfferIsDecoded() {
        val wire = """
            {
              "gameId": "6f1c",
              "code": "4821",
              "rule": "RENJU",
              "timeControl": "RAPID",
              "status": "FINISHED",
              "you": "BLACK",
              "result": "BLACK_WIN",
              "finishReason": "FIVE",
              "rematchGameId": "9a2b",
              "rematchRequestedBy": "BLACK",
              "rematchDeadline": "2026-11-21T03:20:21.482Z",
              "rematchRemaining": 2
            }
        """.trimIndent()

        val snapshot = json.decodeFromString<GameSnapshotDto>(wire)

        assertEquals("9a2b", snapshot.rematchGameId)
        assertEquals("BLACK", snapshot.rematchRequestedBy)
        assertEquals("2026-11-21T03:20:21.482Z", snapshot.rematchDeadline)
        assertEquals(2, snapshot.rematchRemaining)
    }

    /** The answer to a rematch offer: the body the server expects. */
    @Test
    fun aRematchDecisionIsEncoded() {
        assertEquals("""{"accept":true}""", json.encodeToString(RematchDecisionRequest(true)))
        assertEquals("""{"accept":false}""", json.encodeToString(RematchDecisionRequest(false)))
    }
}