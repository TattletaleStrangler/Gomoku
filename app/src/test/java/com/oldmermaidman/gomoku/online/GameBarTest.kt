package com.oldmermaidman.gomoku.online

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The contextual action bar of an online game: which buttons exist in which state.
 * The rule the bar exists to keep — never five equal buttons — is this table.
 */
class GameBarTest {

    @Test
    fun `while the game runs the bar offers undo, draw and resign`() {
        val bar = GameBar.of(finished = false, rematchPending = false, rematchTries = 3)

        assertTrue(bar.undo)
        assertTrue(bar.draw)
        assertTrue(bar.resign)
        assertFalse(bar.rematch)
        assertTrue(bar.more)
    }

    @Test
    fun `once the game is over only the rematch and the panel remain`() {
        val bar = GameBar.of(finished = true, rematchPending = false, rematchTries = 3)

        assertFalse(bar.undo)
        assertFalse(bar.draw)
        assertFalse(bar.resign)
        assertTrue(bar.rematch)
        assertTrue(bar.more)
    }

    @Test
    fun `a pending rematch offer hides its own button — the panel answers it`() {
        val pending = GameBar.of(finished = true, rematchPending = true, rematchTries = 3)
        val exhausted = GameBar.of(finished = true, rematchPending = false, rematchTries = 0)

        assertFalse(pending.rematch)
        assertFalse(exhausted.rematch)
        assertTrue(pending.more)
        assertTrue(exhausted.more)
    }
}