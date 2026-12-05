package com.oldmermaidman.gomoku.model

/**
 * The side whose clock is running right now, or null when no clock may run.
 *
 * Against the computer only the human is timed: the engine has its own per-move
 * budget and cannot flag, so its clock never starts. With two people on one device
 * the clock follows whoever is to move, exactly as on a chess clock.
 *
 * A finished game, a screen the player has left and a thinking engine all stop the
 * clock — the first because the result is already decided, the second because time
 * spent away is not thinking time, the third because the computer is the one
 * spending it.
 */
fun clockSideToRun(game: GomokuGame, screenPaused: Boolean, thinking: Boolean): Stone? {
    if (screenPaused || thinking || game.gameOver) return null
    // Against the computer the human's clock runs only on the human's turn.
    if (!game.hotseat && game.currentTurn != game.playerColor) return null
    return game.currentTurn
}
