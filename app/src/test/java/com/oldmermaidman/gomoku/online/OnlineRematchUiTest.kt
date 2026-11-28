package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.net.SocketState
import com.oldmermaidman.gomoku.net.dto.GameSnapshotDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rematch offer as the screen sees it (FEATURES.md): who asked, how long the answer
 * still counts, and how many offers the viewer has left.
 */
class OnlineRematchUiTest {

    private val deadline = "2026-11-21T03:20:21.482Z"

    private fun finishedGame(
        requestedBy: String? = null,
        deadline: String? = null,
        remaining: Int = 3,
        room: String? = null,
    ) = GameSnapshotDto(
        gameId = "g1",
        code = "K7M2QP",
        rule = "RENJU",
        timeControl = "RAPID",
        status = "FINISHED",
        you = "BLACK",
        result = "BLACK_WIN",
        finishReason = "FIVE",
        rematchGameId = room,
        rematchRequestedBy = requestedBy,
        rematchDeadline = deadline,
        rematchRemaining = remaining,
    )

    @Test
    fun `an offer of my own is pending, with the server deadline`() {
        val screen = buildOnlineGameUi(
            finishedGame(requestedBy = "BLACK", deadline = deadline, room = "room-1"),
            SocketState.OPEN,
        )!!

        val pending = screen.pendingRematch!!
        assertTrue(pending.requestedByMe)
        assertEquals(instantOf(deadline)!!.toEpochMilli(), pending.deadlineMs)
        assertEquals("room-1", screen.snapshot.rematchGameId)
    }

    @Test
    fun `an offer of the opponent is not mine to wait on`() {
        val screen = buildOnlineGameUi(
            finishedGame(requestedBy = "WHITE", deadline = deadline, room = "room-1"),
            SocketState.OPEN,
        )!!

        assertFalse(screen.pendingRematch!!.requestedByMe)
    }

    @Test
    fun `no offer means an empty panel, and the attempts are still counted`() {
        val screen = buildOnlineGameUi(
            finishedGame(remaining = 2, room = "room-1"),
            SocketState.OPEN,
        )!!

        assertNull(screen.pendingRematch)
        assertEquals(2, screen.rematchRemaining)
    }

    @Test
    fun `an offer with no deadline is treated as none at all`() {
        val screen = buildOnlineGameUi(
            finishedGame(requestedBy = "BLACK"),
            SocketState.OPEN,
        )!!

        assertNull(screen.pendingRematch)
    }
}
