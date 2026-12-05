package com.oldmermaidman.gomoku.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two people on one device: the rules are the same as against the computer — five in
 * a row, the draw, the renju bans for black — but each turn is one stone of whoever
 * holds the device, undo takes a single stone back, and a resignation or a fallen
 * flag decides the game between the two sides.
 */
class HotseatGameTest {

    private fun game(forbidden: Boolean = false) =
        GomokuGame(GomokuGame.BOARD_SIZE, Stone.BLACK, forbidden, hotseat = true)

    @Test
    fun oneUndoTakesBackExactlyOneStone() {
        // Black, white, black: a turn is a single stone here, not a whole round.
        val game = game()
        game.place(7, 7, Stone.BLACK)
        game.place(8, 8, Stone.WHITE)
        game.place(7, 8, Stone.BLACK)

        assertTrue(game.undo())

        assertEquals(2, game.history.size)
        assertEquals(Move(8, 8, Stone.WHITE), game.lastMove)
        assertTrue(game.isEmpty(7, 8))
        assertEquals(Stone.BLACK, game.currentTurn)
    }

    @Test
    fun undoReopensAFinishedGame() {
        val game = game()
        for (x in 3..7) game.place(x, 7, Stone.BLACK)
        assertTrue(game.gameOver)

        assertTrue(game.undo())

        assertFalse(game.gameOver)
        assertNull(game.winner)
        assertTrue(game.isEmpty(7, 7))
    }

    @Test
    fun eitherSideMayMove() {
        // The model judges no colour: the turn simply alternates.
        val game = game()

        assertEquals(PlaceOutcome.OK, game.place(7, 7, Stone.BLACK))
        assertEquals(Stone.WHITE, game.currentTurn)
        assertEquals(PlaceOutcome.OK, game.place(8, 8, Stone.WHITE))
        assertEquals(Stone.BLACK, game.currentTurn)
    }

    @Test
    fun theRenjuBanStillAppliesToBlack() {
        // The same double three that loses for black against the computer.
        val game = game(forbidden = true)
        game.place(5, 7, Stone.BLACK)
        game.place(6, 7, Stone.BLACK)
        game.place(7, 5, Stone.BLACK)
        game.place(7, 6, Stone.BLACK)

        val outcome = game.place(7, 7, Stone.BLACK)

        assertEquals(PlaceOutcome.FORBIDDEN, outcome)
        assertEquals(Stone.WHITE, game.winner)
        assertTrue(game.forbiddenLoss)
    }

    @Test
    fun resigningGivesTheGameToTheOtherSide() {
        val game = game()
        game.place(7, 7, Stone.BLACK)

        game.resign(Stone.BLACK)

        assertTrue(game.gameOver)
        assertEquals(Stone.WHITE, game.winner)
        assertTrue("there is no line to highlight", game.winningLine.isEmpty())
    }

    @Test
    fun theSideWhoseClockFallsLoses() {
        val game = game()
        game.place(7, 7, Stone.BLACK)

        game.timeExpired(Stone.WHITE)

        assertEquals(Stone.BLACK, game.winner)
        assertTrue(game.timeLoss)
        assertFalse(game.forbiddenLoss)
    }

    @Test
    fun theModeSurvivesEncodeDecode() {
        val game = game()
        game.place(7, 7, Stone.BLACK)
        game.timeExpired(Stone.BLACK)

        val restored = GomokuGame.decode(game.encode())

        assertTrue(restored != null)
        assertTrue(restored!!.hotseat)
        assertTrue(restored.timeLoss)
        assertEquals(Stone.WHITE, restored.winner)
    }

    @Test
    fun aGameSavedBeforeTheModeStillDecodes() {
        // V2 carries the timeout flag but no two-player flag: such a save was always
        // a game against the computer.
        val v2 = GomokuGame.decode("15;BLACK;0;NONE;0;0;V2;1;7,7,BLACK")

        assertTrue(v2 != null)
        assertFalse(v2!!.hotseat)
        assertTrue(v2.timeLoss)
        assertEquals(1, v2.history.size)
    }

    @Test
    fun aPreviewKeepsTheMode() {
        val game = game()
        game.place(7, 7, Stone.BLACK)

        val preview = game.positionAfter(0)

        assertTrue(preview.hotseat)
        assertTrue(preview.history.isEmpty())
    }

    @Test
    fun theResultIsNotAStatistic() {
        val game = game()
        for (x in 3..7) game.place(x, 7, Stone.BLACK)

        assertFalse("a game of two people is nobody's record", countedInStatistics(game))
        // The sides still have a result; it is simply not counted anywhere.
        assertEquals(GameResult.WIN, resultOf(game))
    }
}
