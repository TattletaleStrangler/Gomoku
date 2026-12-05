package com.oldmermaidman.gomoku.online

import androidx.annotation.StringRes
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.net.dto.GameHistoryDto
import com.oldmermaidman.gomoku.net.dto.GameSnapshotDto
import com.oldmermaidman.gomoku.ui.ruleName
import com.oldmermaidman.gomoku.ui.timeName

/**
 * One row of the online history, as both the list and the top of the replay draw it
 * (FEATURES.md, B2; the owner's item 7).
 *
 * The formatter returns resource ids and plain values rather than a ready string: it
 * needs no `Context`, so the wording and the badge are checked by a JVM test instead of
 * through the UI.
 */
data class OnlineHistoryRowUi(
    /** The badge label: [R.string.history_result_win] and its two siblings. */
    @param:StringRes val resultRes: Int,
    /** Which theme colour the badge paints — a win, a loss or a draw. */
    val outcome: OnlineOutcome,
    /** The opponent's nickname, or an empty string when the server has none. */
    val opponentName: String,
    /** True when the opponent is unknown: the row shows [R.string.blocks_deleted]. */
    val opponentDeleted: Boolean,
    /** The opponent's Elo, or null when the server sent none (or the player is deleted). */
    val opponentRating: Int?,
    @param:StringRes val ruleRes: Int,
    @param:StringRes val timeRes: Int,
    /** The viewer's Elo change; null for a casual game, which reads "no rating". */
    val ratingDelta: Int?,
    /** How many moves were made. */
    val moveCount: Int,
    /** The instant the game finished, as the server sent it; null when unknown. */
    val finishedAt: String? = null,
)

/** The row of one finished game, as `GET /games/history` returns it. */
fun buildHistoryRow(game: GameHistoryDto): OnlineHistoryRowUi = historyRow(
    result = game.result,
    you = game.you,
    rule = game.rule,
    timeControl = game.timeControl,
    ranked = game.ranked,
    opponentName = game.opponentNickname,
    opponentRating = game.opponentRating,
    opponentDeleted = game.opponentDeleted,
    ratingDelta = game.ratingDelta,
    moveCount = game.moveCount,
    finishedAt = game.finishedAt,
)

/**
 * The same row for the replay screen, which has a whole [GameSnapshotDto] rather than a
 * history entry: the opponent and the viewer's rating change are the two players of the
 * snapshot, and the move count is the length of its move list.
 */
fun buildHistoryRow(snapshot: GameSnapshotDto): OnlineHistoryRowUi {
    val opponent = when (snapshot.you) {
        "BLACK" -> snapshot.white
        "WHITE" -> snapshot.black
        else -> null
    }
    val viewer = when (snapshot.you) {
        "BLACK" -> snapshot.black
        "WHITE" -> snapshot.white
        else -> null
    }
    return historyRow(
        result = snapshot.result,
        you = snapshot.you,
        rule = snapshot.rule,
        timeControl = snapshot.timeControl,
        ranked = snapshot.ranked,
        opponentName = opponent?.nickname,
        opponentRating = opponent?.rating,
        opponentDeleted = opponent?.deleted == true,
        ratingDelta = viewer?.ratingDelta,
        moveCount = snapshot.moves.size,
    )
}

private fun historyRow(
    result: String,
    you: String?,
    rule: String,
    timeControl: String,
    ranked: Boolean,
    opponentName: String?,
    opponentRating: Int?,
    opponentDeleted: Boolean,
    ratingDelta: Int?,
    moveCount: Int,
    finishedAt: String? = null,
): OnlineHistoryRowUi {
    val outcome = historyOutcome(result, you)
    // The server marks an anonymised account explicitly: its nickname is a `del_`
    // placeholder, not a name, and the rating next to it is not worth showing either.
    // The blank-name fallback stays for a server that sends no player at all.
    val deleted = opponentDeleted || opponentName.isNullOrBlank()
    return OnlineHistoryRowUi(
        resultRes = when (outcome) {
            OnlineOutcome.YOU_WIN -> R.string.history_result_win
            OnlineOutcome.YOU_LOSE -> R.string.history_result_loss
            OnlineOutcome.DRAW -> R.string.history_result_draw
            OnlineOutcome.NONE -> R.string.online_game_over
        },
        outcome = outcome,
        opponentName = opponentName.orEmpty(),
        opponentDeleted = deleted,
        opponentRating = if (deleted) null else opponentRating,
        ruleRes = ruleName(rule),
        timeRes = timeName(timeControl),
        ratingDelta = if (ranked) ratingDelta else null,
        moveCount = moveCount,
        finishedAt = finishedAt,
    )
}

/**
 * The result from the viewer's side. A value the server never explains stays
 * [OnlineOutcome.NONE] instead of a made-up win or loss; the badge then takes the
 * neutral colour.
 */
private fun historyOutcome(result: String, you: String?): OnlineOutcome = when {
    result == "DRAW" -> OnlineOutcome.DRAW
    result != "BLACK_WIN" && result != "WHITE_WIN" -> OnlineOutcome.NONE
    you != "BLACK" && you != "WHITE" -> OnlineOutcome.NONE
    (result == "BLACK_WIN" && you == "BLACK") || (result == "WHITE_WIN" && you == "WHITE") ->
        OnlineOutcome.YOU_WIN
    else -> OnlineOutcome.YOU_LOSE
}
