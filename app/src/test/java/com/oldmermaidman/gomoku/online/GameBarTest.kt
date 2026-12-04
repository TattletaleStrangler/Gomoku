package com.oldmermaidman.gomoku.online

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The contextual action bar of an online game: which buttons exist in which state.
 * The rule the bar exists to keep — never five equal buttons — is this table.
 *
 * The «Ещё» panel is not in the model: it is always there (copy, report and block live
 * behind it), so a boolean for it could only ever be true and was removed in 1.41.
 */
class GameBarTest {

    @Test
    fun `while the game runs the bar offers undo, draw and resign`() {
        val bar = GameBar.of(finished = false, rematchPending = false, rematchRemaining = 3)

        assertTrue(bar.undo)
        assertTrue(bar.draw)
        assertTrue(bar.resign)
        assertFalse(bar.rematch)
    }

    @Test
    fun `once the game is over only the rematch remains`() {
        val bar = GameBar.of(finished = true, rematchPending = false, rematchRemaining = 3)

        assertFalse(bar.undo)
        assertFalse(bar.draw)
        assertFalse(bar.resign)
        assertTrue(bar.rematch)
    }

    @Test
    fun `a pending rematch offer hides its own button — the panel answers it`() {
        val pending = GameBar.of(finished = true, rematchPending = true, rematchRemaining = 3)
        val exhausted = GameBar.of(finished = true, rematchPending = false, rematchRemaining = 0)

        assertFalse(pending.rematch)
        assertFalse(exhausted.rematch)
    }
}