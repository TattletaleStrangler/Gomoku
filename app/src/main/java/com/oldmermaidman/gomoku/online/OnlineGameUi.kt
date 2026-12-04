package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.model.GomokuGame
import com.oldmermaidman.gomoku.model.Move
import com.oldmermaidman.gomoku.model.Stone
import com.oldmermaidman.gomoku.net.SocketState
import com.oldmermaidman.gomoku.net.dto.GameSnapshotDto
import java.time.Instant

/** What the result means for the player who is looking at the screen. */
enum class OnlineOutcome { NONE, YOU_WIN, YOU_LOSE, DRAW }

/** Why the game ended, as far as the screen cares. */
enum class OnlineFinish { NONE, FIVE, FORBIDDEN, TIMEOUT, RESIGN, ABANDON, AGREE }

/**
 * The nickname of the other player in a snapshot, or an empty string when the server
 * has not filled it in yet. The replay screen uses it to name the player it is about to
 * block, the live screen takes the name from its own state.
 */
fun opponentNickname(snapshot: GameSnapshotDto, you: Stone): String =
    (if (you == Stone.BLACK) snapshot.white else snapshot.black)?.nickname.orEmpty()

/** A pending undo request, with the server deadline converted to epoch milliseconds. */
data class PendingUndo(
    val requestedByMe: Boolean,
    val ply: Int,
    val deadlineMs: Long,
)

/** A pending draw offer, with the server deadline converted to epoch milliseconds. */
data class PendingDraw(
    val requestedByMe: Boolean,
    val deadlineMs: Long,
)

/** A pending rematch offer, with the server deadline converted to epoch milliseconds. */
data class PendingRematch(
    val requestedByMe: Boolean,
    val deadlineMs: Long,
)

/**
 * Everything the online game screen draws, derived from one server snapshot.
 *
 * The board is a plain [GomokuGame] filled with [GomokuGame.replay]: no rule is judged
 * locally, because the server already did. Only presentation is derived here — the
 * winning line for the highlight, the ghost of an undone stone, whose turn it is — so
 * the same snapshot always produces the same screen.
 */
data class OnlineGameUi(
    val snapshot: GameSnapshotDto,
    val board: GomokuGame,
    val you: Stone,
    val opponent: String,
    /** True when the opponent anonymised the account: the name is a `del_` placeholder. */
    val opponentDeleted: Boolean,
    val ghost: Move?,
    val winningLine: List<Move>,
    val yourTurn: Boolean,
    val finished: Boolean,
    /** True for a quick-play game: it moved the rating and was never joined by a code. */
    val ranked: Boolean,
    val outcome: OnlineOutcome,
    val finish: OnlineFinish,
    /** The viewer's Elo change, set only after a ranked game has finished. */
    val ratingDelta: Int?,
    /** True when a rematch of this finished game has already been offered. */
    val rematchOffered: Boolean,
    val undoRemaining: Int,
    val pendingUndo: PendingUndo?,
    /** The pending draw offer, or null; the panel shows it the same way as an undo. */
    val pendingDraw: PendingDraw?,
    /** How many draw offers the viewer still has. */
    val drawRemaining: Int,
    /** The pending rematch offer, or null; the panel shows it like an undo request. */
    val pendingRematch: PendingRematch?,
    /** How many rematch offers the viewer still has. */
    val rematchRemaining: Int,
    val socket: SocketState,
    /** True while a command is on its way; the board ignores taps then. */
    val busy: Boolean,
) {

    /**
     * The «Ещё» panel offers the room code only while there is a code worth passing on:
     * a ranked game is found by quick match, not by its code (the hub hides the same
     * button for a ranked room), and a finished game has nothing left to join.
     */
    val canShareCode: Boolean get() = !finished && !ranked
}

/**
 * How long an undo request stays possible after a move (FEATURES.md). The server owns
 * the real deadline; this only decides when the button greys out.
 */
const val UNDO_WINDOW_MS = 2_000L

/** The colour a server wire value names; [Stone.EMPTY] for anything else. */
fun stoneOf(wire: String?): Stone = when (wire) {
    "BLACK" -> Stone.BLACK
    "WHITE" -> Stone.WHITE
    else -> Stone.EMPTY
}

/**
 * When the local undo window closes after [next].
 *
 * The window opens only when the snapshot shows **our own** stone as the last move and
 * the opponent is to answer — never for the player who still has to move. It closes as
 * soon as the opponent plays, and opens again after our next move, which is why this is
 * recomputed on every snapshot rather than once per game.
 *
 * [currentWindowUntilMs] is kept when the snapshot carries no new move (for example the
 * socket echo of the move we have just applied), so a duplicate does not restart the
 * two seconds.
 */
fun nextUndoWindow(
    previous: GameSnapshotDto?,
    next: GameSnapshotDto,
    receivedAtMs: Long,
    currentWindowUntilMs: Long,
    windowMs: Long = UNDO_WINDOW_MS,
): Long {
    val you = stoneOf(next.you)
    val last = next.moves.lastOrNull()
    val ownMoveIsLast = you != Stone.EMPTY && last != null && stoneOf(last.color) == you
    val opponentToMove = you != Stone.EMPTY && stoneOf(next.turn) != you
    if (next.status != "ACTIVE" || !ownMoveIsLast || !opponentToMove) return 0L
    val sameMoves = previous != null && previous.moves.size == next.moves.size
    return if (sameMoves) currentWindowUntilMs else receivedAtMs + windowMs
}

/**
 * Whether the local player may ask the opponent to take the last move back at [nowMs].
 *
 * FEATURES.md: the request is possible only in the two seconds after **our own** move,
 * when the opponent is the one to answer, once per move and at most three times per
 * game. The server re-checks every one of these; the client uses the same rule to decide
 * when the button is live, so the player who still has to move never sees it enabled.
 *
 * [undoWindowUntilMs] is the monotonic moment the local window closes, derived in
 * [com.oldmermaidman.gomoku.online.OnlineGameViewModel] from the snapshot's arrival.
 */
fun canRequestUndo(
    screen: OnlineGameUi,
    nowMs: Long,
    undoWindowUntilMs: Long,
): Boolean =
    !screen.busy &&
        !screen.finished &&
        screen.snapshot.status == "ACTIVE" &&
        screen.pendingUndo == null &&
        // An undo request and a draw offer wait for the same single answer: the server
        // rejects the second one with REQUEST_ALREADY_PENDING, so the button must not
        // offer it while a draw is on the table either.
        screen.pendingDraw == null &&
        screen.undoRemaining > 0 &&
        !screen.yourTurn &&
        screen.snapshot.moves.isNotEmpty() &&
        nowMs <= undoWindowUntilMs

/** Parses an ISO-8601 instant; null when the server sent something unexpected. */
fun instantOf(wire: String?): Instant? =
    wire?.let { runCatching { Instant.parse(it) }.getOrNull() }

/**
 * Builds the screen state from a snapshot. Returns null when the snapshot belongs to a
 * viewer whose colour is unknown — the app never has a use for that, but it keeps the
 * builder total.
 */
fun buildOnlineGameUi(
    snapshot: GameSnapshotDto,
    socket: SocketState,
    busy: Boolean = false,
): OnlineGameUi? {
    val you = stoneOf(snapshot.you)
    if (you == Stone.EMPTY) return null

    val board = GomokuGame(GomokuGame.BOARD_SIZE, you, snapshot.rule == "RENJU")
    for (move in snapshot.moves) {
        val color = stoneOf(move.color)
        if (color == Stone.EMPTY) continue
        if (move.x !in 0 until board.size || move.y !in 0 until board.size) continue
        board.replay(move.x, move.y, color)
    }

    val finished = snapshot.status == "FINISHED" || snapshot.status == "ABANDONED"
    val outcome = outcomeOf(snapshot.result, you)
    val finish = finishOf(snapshot.finishReason)
    val winningLine = if (outcome != OnlineOutcome.NONE && finish == OnlineFinish.FIVE) {
        board.winningLineOf(if (outcome == OnlineOutcome.YOU_WIN) you else you.opponent())
    } else {
        emptyList()
    }

    // The ghost is the requester's own stone; it is drawn only while the cell is free,
    // because once they play again the server forgets it.
    val ghost = snapshot.lastUndoneMove
        ?.takeIf { it.x in 0 until board.size && it.y in 0 until board.size }
        ?.takeIf { board.board[it.y][it.x] == Stone.EMPTY }
        ?.let { Move(it.x, it.y, stoneOf(it.color)) }
        ?.takeIf { it.color != Stone.EMPTY }

    val pending = snapshot.undo?.let { undo ->
        val deadline = instantOf(undo.deadline)?.toEpochMilli() ?: return@let null
        PendingUndo(
            requestedByMe = stoneOf(undo.requestedBy) == you,
            ply = undo.ply,
            deadlineMs = deadline,
        )
    }

    val pendingDraw = snapshot.draw?.let { draw ->
        val deadline = instantOf(draw.deadline)?.toEpochMilli() ?: return@let null
        PendingDraw(
            requestedByMe = stoneOf(draw.requestedBy) == you,
            deadlineMs = deadline,
        )
    }

    val pendingRematch = snapshot.rematchRequestedBy?.let { by ->
        val deadline = instantOf(snapshot.rematchDeadline)?.toEpochMilli()
        if (deadline == null) {
            null
        } else {
            PendingRematch(requestedByMe = stoneOf(by) == you, deadlineMs = deadline)
        }
    }

    val opponentPlayer = if (you == Stone.BLACK) snapshot.white else snapshot.black

    return OnlineGameUi(
        snapshot = snapshot,
        board = board,
        you = you,
        opponent = opponentPlayer?.nickname.orEmpty(),
        opponentDeleted = opponentPlayer?.deleted == true,
        ghost = ghost,
        winningLine = winningLine,
        yourTurn = snapshot.status == "ACTIVE" && stoneOf(snapshot.turn) == you,
        finished = finished,
        ranked = snapshot.ranked,
        outcome = outcome,
        finish = finish,
        ratingDelta = when (you) {
            Stone.BLACK -> snapshot.black?.ratingDelta
            Stone.WHITE -> snapshot.white?.ratingDelta
            else -> null
        },
        rematchOffered = snapshot.rematchGameId != null,
        undoRemaining = snapshot.undoRemaining.coerceAtLeast(0),
        pendingUndo = pending,
        pendingDraw = pendingDraw,
        drawRemaining = snapshot.drawRemaining.coerceAtLeast(0),
        pendingRematch = pendingRematch,
        rematchRemaining = snapshot.rematchRemaining.coerceAtLeast(0),
        socket = socket,
        busy = busy,
    )
}

private fun outcomeOf(result: String, you: Stone): OnlineOutcome = when {
    result == "DRAW" -> OnlineOutcome.DRAW
    result.isEmpty() || result == "NONE" -> OnlineOutcome.NONE
    result == if (you == Stone.BLACK) "BLACK_WIN" else "WHITE_WIN" -> OnlineOutcome.YOU_WIN
    else -> OnlineOutcome.YOU_LOSE
}

private fun finishOf(reason: String?): OnlineFinish = when (reason) {
    "FIVE" -> OnlineFinish.FIVE
    "FORBIDDEN" -> OnlineFinish.FORBIDDEN
    "TIMEOUT" -> OnlineFinish.TIMEOUT
    "RESIGN" -> OnlineFinish.RESIGN
    "ABANDON" -> OnlineFinish.ABANDON
    "AGREE" -> OnlineFinish.AGREE
    else -> OnlineFinish.NONE
}