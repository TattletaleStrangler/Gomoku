package com.oldmermaidman.gomoku.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The result contract of the separate «Create a room» and «Join by code» screens:
 * the hub must ignore anything that is not one of the server's fixed sets, otherwise
 * a stale or tampered intent would turn into a rejected request.
 */
class RoomFormTest {

    @Test
    fun `a valid create result carries the three choices through`() {
        val setup = RoomForm.setupFrom("RENJU", "BLITZ", "WHITE")
        assertEquals(RoomSetup("RENJU", "BLITZ", "WHITE"), setup)
    }

    @Test
    fun `an unknown value in any field nullifies the create result`() {
        assertNull(RoomForm.setupFrom("STANDARD", "BLITZ", "ANY"))
        assertNull(RoomForm.setupFrom("FREESTYLE", "SPEED", "ANY"))
        assertNull(RoomForm.setupFrom("FREESTYLE", "UNTIMED", "GREEN"))
        assertNull(RoomForm.setupFrom(null, null, null))
    }

    @Test
    fun `a join result accepts four digits with and without a colour`() {
        assertEquals(RoomJoin("4821", null), RoomForm.joinFrom("4821", null))
        assertEquals(RoomJoin("4821", "BLACK"), RoomForm.joinFrom("4821", "BLACK"))
        assertEquals(RoomJoin("0007", "WHITE"), RoomForm.joinFrom(" 0007 ", "WHITE"))
    }

    @Test
    fun `a join result rejects anything that is not four digits or a known colour`() {
        assertNull(RoomForm.joinFrom("4821", "ANY"))   // the joiner may pick a colour, not ANY
        assertNull(RoomForm.joinFrom("482", null))     // too short
        assertNull(RoomForm.joinFrom("482a", null))    // not a digit
        assertNull(RoomForm.joinFrom("  ", null))
        assertNull(RoomForm.joinFrom(null, null))
    }
}