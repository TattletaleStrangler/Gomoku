package com.oldmermaidman.gomoku.ui

import com.oldmermaidman.gomoku.model.GomokuGame
import com.oldmermaidman.gomoku.model.Stone
import com.oldmermaidman.gomoku.model.TimeControl

/**
 * Everything the settings screen can change. It travels back to the main screen
 * as an activity result, so the game state stays owned by the view model.
 */
data class SettingsValues(
    val playerColor: Stone,
    /** True when two people share the device instead of a game against the computer. */
    val hotseat: Boolean,
    val forbidden: Boolean,
    val showNumbers: Boolean,
    val aiLevel: Int,
    val theme: Int,
    val soundEnabled: Boolean,
    val soundVolumeStep: Int,
    /** Game mode: the ordinal of a [com.oldmermaidman.gomoku.model.TimeControl]. */
    val gameMode: Int
)

/**
 * What the incoming values change about the game that is actually being played.
 *
 * The settings screen writes every value the moment it is chosen, so the stored
 * settings already hold the new ones by the time the result arrives. The comparison
 * therefore has to be against the running game: comparing with the settings would
 * never notice anything, and a new colour, opponent or control would only reach the
 * game on the next launch.
 */
data class SettingsChanges(
    val colour: Boolean,
    val opponent: Boolean,
    val timeControl: Boolean
) {
    /** True when the values belong to another match, which has to start over. */
    val newGame: Boolean get() = colour || opponent
}

/**
 * Compares these values with [game], whose clocks run on [timeControl]. A change of
 * colour or of the opponent is a different match; a change of the control only gives
 * the running game fresh clocks.
 */
fun SettingsValues.changes(game: GomokuGame, timeControl: TimeControl): SettingsChanges =
    SettingsChanges(
        colour = playerColor != game.playerColor,
        opponent = hotseat != game.hotseat,
        timeControl = TimeControl.byId(gameMode) != timeControl
    )
