package com.oldmermaidman.gomoku.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The room code is four digits and nothing else (the server's rule, mirrored). */
class RoomCodeTest {

    @Test
    fun fourDigitsAreValid() {
        assertTrue(RoomCode.isValid("0421"))
        assertTrue(RoomCode.isValid("0000"))
        assertTrue(RoomCode.isValid("9999"))
    }

    @Test
    fun anythingElseIsRefused() {
        assertFalse(RoomCode.isValid(""))
        assertFalse(RoomCode.isValid("123"))
        assertFalse(RoomCode.isValid("12345"))
        assertFalse(RoomCode.isValid("12a4"))
        assertFalse(RoomCode.isValid("AB12"))
        assertFalse(RoomCode.isValid("12 4"))
        assertFalse(RoomCode.isValid("12-4"))
    }

    @Test
    fun onlyTheOuterSpacesAreTrimmed() {
        assertEquals("4821", RoomCode.normalize("  4821 "))
        assertEquals("4821", RoomCode.normalize("4821"))
    }
}