package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.net.ApiError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When a failed poll ends the waiting screen (BUGS.md, B8).
 *
 * <p>The distinction is the whole point: a vanished room must be reported, a network
 * hiccup must be retried. Before this rule every failure was retried, so a room closed
 * elsewhere or lost with a server restart left the player in "waiting" forever.
 */
class RoomPollingTest {

    @Test
    fun `a room that no longer exists ends the wait`() {
        assertTrue(waitingRoomVanished(ApiError.GAME_NOT_FOUND))
        assertTrue(waitingRoomVanished(ApiError.ROOM_NOT_FOUND))
        assertTrue(waitingRoomVanished(ApiError.NOT_A_PARTICIPANT))
    }

    @Test
    fun `a temporary failure keeps the wait alive`() {
        assertFalse(waitingRoomVanished(ApiError.NETWORK))
        assertFalse(waitingRoomVanished(ApiError.TIMEOUT))
        assertFalse(waitingRoomVanished(ApiError.INTERNAL_ERROR))
        assertFalse(waitingRoomVanished(ApiError.RATE_LIMITED))
    }

    @Test
    fun `an expired session is reported, not retried`() {
        // The screen already ends the wait on an auth failure; it must not be mistaken
        // for a vanished room (the message differs: "session expired" vs "room closed").
        assertFalse(waitingRoomVanished(ApiError.TOKEN_EXPIRED))
    }
}