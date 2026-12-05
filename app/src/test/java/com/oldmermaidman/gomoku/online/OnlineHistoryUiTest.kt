package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.net.dto.GameHistoryDto
import com.oldmermaidman.gomoku.net.dto.GameSnapshotDto
import com.oldmermaidman.gomoku.net.dto.MoveDto
import com.oldmermaidman.gomoku.net.dto.PlayerDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [buildHistoryRow] — the pure translation from a server entry to the row the history
 * list and the replay header draw. No Android types are involved, so the badge and the
 * values the screen depends on are checked here rather than through the UI.
 */
class OnlineHistoryUiTest {

    private fun game(
        result: String = "BLACK_WIN",
        you: String? = "BLACK",
        ranked: Boolean = true,
        opponentNickname: String = "vikvik",
        opponentRating: Int? = 1244,
        opponentDeleted: Boolean = false,
        ratingDelta: Int? = 12,
        moveCount: Int = 10,
        rule: String = "RENJU",
        timeControl: String = "BLITZ",
        finishedAt: String? = "2026-12-05T12:00:00Z",
    ) = GameHistoryDto(
        gameId = "g",
        rule = rule,
        timeControl = timeControl,
        ranked = ranked,
        result = result,
        you = you,
        opponentNickname = opponentNickname,
        opponentRating = opponentRating,
        opponentDeleted = opponentDeleted,
        ratingDelta = ratingDelta,
        moveCount = moveCount,
        finishedAt = finishedAt,
    )

    @Test
    fun theWinnerSeesTheWinBadge() {
        val row = buildHistoryRow(game(result = "BLACK_WIN", you = "BLACK"))

        assertEquals(R.string.history_result_win, row.resultRes)
        assertEquals(OnlineOutcome.YOU_WIN, row.outcome)
    }

    @Test
    fun theLoserSeesTheLossBadge() {
        val row = buildHistoryRow(game(result = "BLACK_WIN", you = "WHITE"))

        assertEquals(R.string.history_result_loss, row.resultRes)
        assertEquals(OnlineOutcome.YOU_LOSE, row.outcome)
    }

    @Test
    fun aDrawSeesTheDrawBadge() {
        val row = buildHistoryRow(game(result = "DRAW", you = "WHITE", ratingDelta = 0))

        assertEquals(R.string.history_result_draw, row.resultRes)
        assertEquals(OnlineOutcome.DRAW, row.outcome)
    }

    /** The owner's rule: a game by code is not ranked, so it reads "no rating". */
    @Test
    fun aCasualGameHasNoRatingChange() {
        val row = buildHistoryRow(game(ranked = false, ratingDelta = 12))

        assertNull(row.ratingDelta)
    }

    /**
     * A deleted account keeps a `del_` placeholder as its nickname and its rating, so
     * the row must rely on the server's flag rather than on an empty name (BUGS.md, B9).
     */
    @Test
    fun anAnonymisedOpponentIsMarkedDeleted() {
        val row = buildHistoryRow(
            game(
                opponentNickname = "del_0123456789abcdef",
                opponentRating = 1200,
                opponentDeleted = true,
            )
        )

        assertTrue(row.opponentDeleted)
        assertEquals("del_0123456789abcdef", row.opponentName)
        assertNull(row.opponentRating)
    }

    /** A server that sends no opponent at all still gets the same "deleted" reading. */
    @Test
    fun aMissingOpponentIsTreatedAsDeleted() {
        val row = buildHistoryRow(game(opponentNickname = "", opponentRating = null))

        assertTrue(row.opponentDeleted)
        assertEquals("", row.opponentName)
        assertNull(row.opponentRating)
    }

    @Test
    fun anOpponentWhoIsStillThereIsNotDeleted() {
        assertFalse(buildHistoryRow(game()).opponentDeleted)
    }

    @Test
    fun anOpponentWithoutARatingKeepsItNull() {
        val row = buildHistoryRow(game(opponentRating = null))

        assertEquals("vikvik", row.opponentName)
        assertNull(row.opponentRating)
    }

    @Test
    fun theRowCarriesTheFactsOfTheGame() {
        val row = buildHistoryRow(game(moveCount = 10))

        assertEquals(1244, row.opponentRating)
        assertEquals(12, row.ratingDelta)
        assertEquals(10, row.moveCount)
        assertEquals(R.string.online_rule_renju, row.ruleRes)
        assertEquals(R.string.online_time_blitz, row.timeRes)
    }

    /**
     * A row without a date is a row you cannot find the game by: the finished
     * instant travels to the UI untouched, and the screen formats it per locale
     * (UI_REVIEW §9.3).
     */
    @Test
    fun theRowCarriesTheDayTheGameEnded() {
        assertEquals("2026-12-05T12:00:00Z", buildHistoryRow(game()).finishedAt)
        assertNull(buildHistoryRow(game(finishedAt = null)).finishedAt)
    }

    /** The replay header must read exactly like the row of the same game. */
    @Test
    fun theReplayBuildsTheSameRowFromASnapshot() {
        val snapshot = GameSnapshotDto(
            gameId = "g",
            rule = "RENJU",
            timeControl = "BLITZ",
            status = "FINISHED",
            ranked = true,
            you = "BLACK",
            result = "BLACK_WIN",
            black = PlayerDto(nickname = "me", rating = 1256, ratingDelta = 12),
            white = PlayerDto(nickname = "vikvik", rating = 1244, ratingDelta = -12),
            moves = List(10) { MoveDto(ply = it + 1, x = it, y = 0, color = "BLACK") },
        )

        val row = buildHistoryRow(snapshot)

        assertEquals(R.string.history_result_win, row.resultRes)
        assertEquals("vikvik", row.opponentName)
        assertEquals(1244, row.opponentRating)
        assertEquals(12, row.ratingDelta)
        assertEquals(10, row.moveCount)
    }
}
