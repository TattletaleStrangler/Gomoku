package com.oldmermaidman.gomoku.ui

import com.oldmermaidman.gomoku.model.GomokuGame
import com.oldmermaidman.gomoku.model.Stone
import com.oldmermaidman.gomoku.model.TimeControl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The settings screen stores every value as soon as it is chosen, so the game cannot
 * detect a change by comparing the result with the settings — they already match. It
 * has to compare with the game that is being played; these tests pin that down.
 */
class SettingsChangesTest {

    private fun game(hotseat: Boolean = false, colour: Stone = Stone.BLACK) =
        GomokuGame(GomokuGame.BOARD_SIZE, colour, hotseat = hotseat)

    private fun values(
        hotseat: Boolean = false,
        colour: Stone = Stone.BLACK,
        control: TimeControl = TimeControl.NONE
    ) = SettingsValues(
        playerColor = colour,
        hotseat = hotseat,
        forbidden = false,
        showNumbers = true,
        aiLevel = 0,
        theme = 0,
        soundEnabled = true,
        soundVolumeStep = 2,
        gameMode = control.ordinal
    )

    @Test
    fun theSameValuesChangeNothing() {
        val changes = values().changes(game(), TimeControl.NONE)

        assertFalse(changes.newGame)
        assertFalse(changes.colour)
        assertFalse(changes.opponent)
        assertFalse(changes.timeControl)
    }

    @Test
    fun choosingTwoPlayersStartsANewGame() {
        val changes = values(hotseat = true).changes(game(), TimeControl.NONE)

        assertTrue("another opponent is another match", changes.opponent)
        assertTrue(changes.newGame)
        assertFalse("the colour did not change", changes.colour)
    }

    @Test
    fun goingBackToTheComputerStartsANewGame() {
        val changes = values(hotseat = false).changes(game(hotseat = true), TimeControl.NONE)

        assertTrue(changes.opponent)
        assertTrue(changes.newGame)
    }

    @Test
    fun changingTheColourStartsANewGame() {
        val changes = values(colour = Stone.WHITE).changes(game(), TimeControl.NONE)

        assertTrue(changes.colour)
        assertTrue(changes.newGame)
        assertFalse(changes.opponent)
    }

    @Test
    fun changingTheControlOnlyResetsTheClocks() {
        val changes = values(control = TimeControl.BLITZ).changes(game(), TimeControl.NONE)

        assertTrue(changes.timeControl)
        assertFalse("the same match, new clocks", changes.newGame)
    }

    @Test
    fun theSameControlIsNotAChange() {
        val changes = values(control = TimeControl.RAPID).changes(game(), TimeControl.RAPID)

        assertFalse(changes.timeControl)
        assertFalse(changes.newGame)
    }
}
