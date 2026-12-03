package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.net.dto.LobbyGameDto
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The shape of an open-games row: who is waiting, shown as «nick · rating» with an
 * avatar letter. The screen only maps the setting codes to labels — everything that
 * could be spelled wrongly lives here.
 */
class LobbyRowTest {

    private fun dto(nickname: String, rating: Int?): LobbyGameDto = LobbyGameDto(
        gameId = "g1",
        code = "4821",
        rule = "FREESTYLE",
        timeControl = "BLITZ",
        creatorColor = "ANY",
        creatorNickname = nickname,
        creatorRating = rating,
    )

    @Test
    fun `the title carries the nick and the rating together`() {
        assertEquals("Kiro · 1312", LobbyRow.from(dto("Kiro", 1312)).title())
    }

    @Test
    fun `a missing rating leaves just the nick`() {
        assertEquals("Kiro", LobbyRow.from(dto("Kiro", null)).title())
    }

    @Test
    fun `a missing nick still shows the rating`() {
        assertEquals("1312", LobbyRow.from(dto("", 1312)).title())
    }

    @Test
    fun `the avatar is the first letter, whatever the alphabet`() {
        assertEquals("K", LobbyRow.from(dto("Kiro", 1312)).avatar())
        assertEquals("Ж", LobbyRow.from(dto("Жора", 1200)).avatar())
        assertEquals("?", LobbyRow.from(dto("  ", null)).avatar())
    }
}