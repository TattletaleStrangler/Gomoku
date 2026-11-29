package com.oldmermaidman.gomoku.online

/**
 * The room code: four digits, so it fits in one short message and is easy to say, send
 * and type by hand.
 *
 * The same rule is enforced by the server (`JoinGameRequest` accepts `[0-9]{4}`); this
 * check only saves the round trip when the player typed something else. Keeping it a
 * plain function means it can be tested on the JVM without Android.
 */
object RoomCode {

    private val PATTERN = Regex("^[0-9]{4}$")

    /** What is sent to the server: no spaces around what the player pasted. */
    fun normalize(raw: String): String = raw.trim()

    /** True when [code] is exactly four digits. */
    fun isValid(code: String): Boolean = PATTERN.matches(code)
}