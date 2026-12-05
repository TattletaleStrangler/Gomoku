package com.oldmermaidman.gomoku.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which clock is allowed to run. Against the computer only the human is timed; with
 * two people on one device the clock follows the side to move. A paused screen, a
 * thinking engine and a finished game stop it in both modes.
 */
class ClockTurnTest {

    private fun computerGame(player: Stone = Stone.BLACK) =
        GomokuGame(GomokuGame.BOARD_SIZE, player)

    @Test
    fun theHumanClockRunsOnlyOnTheHumanTurn() {
        val game = computerGame(Stone.BLACK)

        assertEquals(Stone.BLACK, clockSideToRun(game, screenPaused = false, thinking = false))

        game.place(7, 7, Stone.BLACK) // the engine is to move now
        assertNull(clockSideToRun(game, screenPaused = false, thinking = false))
    }

    @Test
    fun theComputerClockNeverRuns() {
        val game = computerGame(Stone.WHITE) // the human plays white

        assertNull(clockSideToRun(game, screenPaused = false, thinking = false))

        game.place(7, 7, Stone.BLACK)
        assertEquals(Stone.WHITE, clockSideToRun(game, screenPaused = false, thinking = false))
    }

    @Test
    fun inAGameOfTwoTheClockFollowsTheTurn() {
        val game = GomokuGame(GomokuGame.BOARD_SIZE, Stone.BLACK, hotseat = true)

        assertEquals(Stone.BLACK, clockSideToRun(game, screenPaused = false, thinking = false))

        game.place(7, 7, Stone.BLACK)
        assertEquals(Stone.WHITE, clockSideToRun(game, screenPaused = false, thinking = false))
    }

    @Test
    fun aPausedScreenStopsTheClock() {
        assertNull(clockSideToRun(computerGame(), screenPaused = true, thinking = false))
    }

    @Test
    fun aThinkingEngineStopsTheClock() {
        assertNull(clockSideToRun(computerGame(), screenPaused = false, thinking = true))
    }

    @Test
    fun aFinishedGameStopsTheClock() {
        val game = computerGame()
        for (x in 3..7) game.place(x, 7, Stone.BLACK)

        assertNull(clockSideToRun(game, screenPaused = false, thinking = false))
    }
}
