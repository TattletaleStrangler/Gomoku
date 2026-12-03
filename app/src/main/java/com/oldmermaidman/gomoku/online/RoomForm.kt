package com.oldmermaidman.gomoku.online

/**
 * What the separate room screens hand back to the hub.
 *
 * The forms live in their own activities (`OnlineCreateActivity`, `OnlineJoinActivity`)
 * and only collect a choice; the hub performs the request through `OnlineViewModel`,
 * so the waiting state, the errors and the polling stay in one place. These parsers are
 * the whole contract between the screens — pure strings, no `Intent`, so the rules are
 * testable: an unknown value means the caller must ignore the result rather than send
 * something the server would reject (TZ_BACKEND.md §9: rule, control and colour are
 * fixed sets, the code is `[0-9]{4}`).
 */
data class RoomSetup(
    val rule: String,
    val timeControl: String,
    /** `BLACK` / `WHITE` / `ANY` — the colour the creator takes. */
    val color: String,
)

data class RoomJoin(
    val code: String,
    /** The joiner's wish; null means "no preference" and is omitted from the request. */
    val color: String?,
)

object RoomForm {

    private val RULES = setOf("FREESTYLE", "RENJU")
    private val TIMES = setOf("UNTIMED", "CLASSIC", "RAPID", "BLITZ")
    private val CREATE_COLORS = setOf("BLACK", "WHITE", "ANY")
    private val JOIN_COLORS = setOf("BLACK", "WHITE")

    /** Null when any value is missing or not one of the server's sets. */
    fun setupFrom(rule: String?, timeControl: String?, color: String?): RoomSetup? {
        if (rule == null || timeControl == null || color == null) return null
        if (rule !in RULES || timeControl !in TIMES || color !in CREATE_COLORS) return null
        return RoomSetup(rule, timeControl, color)
    }

    /** Null when the code is not exactly four digits or the colour is unknown. */
    fun joinFrom(code: String?, color: String?): RoomJoin? {
        val normalized = code?.let { RoomCode.normalize(it) } ?: return null
        if (!RoomCode.isValid(normalized)) return null
        if (color != null && color !in JOIN_COLORS) return null
        return RoomJoin(normalized, color)
    }
}