package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.net.dto.LobbyGameDto
import com.oldmermaidman.gomoku.ui.avatarLetter

/**
 * One row of the open-games list, structured (the sample in
 * samples/gomoku-ui-sample.html): who waits — an avatar, «nick · rating», under which
 * settings — the rule, clock and colour as badges, and the action spelled out.
 *
 * The old row was one line of dots («Kiro · 1312 · Фристайл · Блиц 3 + 2 · Чёрные»):
 * readable only if you already knew the format, and with no visible place to tap.
 * This class holds the shape as plain values; the screen maps the codes to labels,
 * so everything here stays testable on the JVM.
 */
data class LobbyRow(
    val nickname: String,
    val rating: Int?,
    /** `FREESTYLE` / `RENJU`. */
    val rule: String,
    /** `UNTIMED` / `CLASSIC` / `RAPID` / `BLITZ`. */
    val timeControl: String,
    /** `BLACK` / `WHITE` / `ANY` — the colour the creator took. */
    val creatorColor: String,
) {

    /** «Kiro · 1312»; only the rating when the nickname is somehow missing. */
    fun title(): String = when {
        nickname.isEmpty() && rating != null -> rating.toString()
        rating != null -> "$nickname · $rating"
        else -> nickname
    }

    /** The letter in the avatar circle, the same one the profile card shows. */
    fun avatar(): String = avatarLetter(nickname)

    companion object {

        fun from(dto: LobbyGameDto): LobbyRow = LobbyRow(
            nickname = dto.creatorNickname,
            rating = dto.creatorRating,
            rule = dto.rule,
            timeControl = dto.timeControl,
            creatorColor = dto.creatorColor,
        )
    }
}