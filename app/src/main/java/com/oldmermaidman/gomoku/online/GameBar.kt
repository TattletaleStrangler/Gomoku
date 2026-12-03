package com.oldmermaidman.gomoku.online

/**
 * What the action bar of an online game shows (the sample in
 * samples/gomoku-ui-sample.html): contextual, never five equal buttons.
 *
 * While the game runs: undo, draw and resign — the three things a player can do to
 * the running game — plus the «Ещё» panel. Once it is over: the rematch, the one
 * thing worth doing next, plus the same panel (code, report, block). While our own
 * rematch offer is pending the panel is not the way to answer it — the board panel
 * already is — so the button steps aside, exactly as it did before this model existed.
 */
data class GameBar(
    val undo: Boolean,
    val draw: Boolean,
    val resign: Boolean,
    val rematch: Boolean,
    /** The «Ещё» panel is never gone: copy, report and block live behind it. */
    val more: Boolean = true,
) {

    companion object {

        fun of(finished: Boolean, rematchPending: Boolean, rematchTries: Int): GameBar =
            if (finished) {
                GameBar(
                    undo = false,
                    draw = false,
                    resign = false,
                    rematch = !rematchPending && rematchTries > 0,
                )
            } else {
                GameBar(undo = true, draw = true, resign = true, rematch = false)
            }
    }
}