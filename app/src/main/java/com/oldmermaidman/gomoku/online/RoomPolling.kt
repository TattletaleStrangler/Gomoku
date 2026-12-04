package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.net.ApiError

/**
 * True when a failed poll means the waiting room itself is gone: it was closed from the
 * other device, swept after its TTL, lost with a server restart, or the account is no
 * longer one of its players.
 *
 * <p>Such an answer must end the waiting screen — otherwise the loop retries a room that
 * cannot come back every two seconds and the player sits in "waiting for an opponent"
 * forever. Everything else (no network, a 5xx, a hiccup) is worth another poll.
 */
fun waitingRoomVanished(error: ApiError): Boolean = when (error) {
    ApiError.GAME_NOT_FOUND,
    ApiError.ROOM_NOT_FOUND,
    ApiError.NOT_A_PARTICIPANT -> true
    else -> false
}