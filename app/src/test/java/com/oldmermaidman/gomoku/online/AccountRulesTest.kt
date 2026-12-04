package com.oldmermaidman.gomoku.online

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The local half of the account rules; the server checks the same shapes. */
class AccountRulesTest {

    @Test
    fun nicknamesFollowTheServersPattern() {
        assertTrue(AccountRules.nickname("ann"))
        assertTrue(AccountRules.nickname("a-b_c12345678901234"))
        assertFalse(AccountRules.nickname("ab"))
        assertFalse(AccountRules.nickname("24-but-with-way-too-many-characters"))
        assertFalse(AccountRules.nickname("пробел в нике"))
    }

    @Test
    fun passwordsAreEightCharactersToSeventyTwoBytes() {
        assertTrue(AccountRules.password("12345678"))
        assertTrue(AccountRules.password("x".repeat(72)))
        assertFalse(AccountRules.password("1234567"))
        assertFalse(AccountRules.password("x".repeat(73)))
        assertFalse(AccountRules.password(""))

        // BCrypt reads bytes, not characters: 37 Cyrillic letters are 74 bytes and are
        // refused, while 24 of them (48 bytes) are fine. Before 1.40 the client counted
        // characters and let a password through that the server then cut at 72 bytes.
        assertFalse(AccountRules.password("я".repeat(37)))
        assertTrue(AccountRules.password("я".repeat(24)))
        assertFalse(AccountRules.password("я".repeat(36) + "ab"))
    }

    @Test
    fun anAddressNeedsAHostAndADomain() {
        assertTrue(AccountRules.email("owner@example.com"))
        assertTrue(AccountRules.email("a.b+c@sub.example.co.uk"))
        assertFalse(AccountRules.email("owner@example"))
        assertFalse(AccountRules.email("owner-at-example.com"))
        assertFalse(AccountRules.email("@example.com"))
        assertFalse(AccountRules.email("owner @example.com"))
        assertFalse(AccountRules.email(""))
        // 243 + 12 = 255 characters: past the 254 the column (and the server) allow.
        assertFalse(AccountRules.email("o".repeat(243) + "@example.com"))
    }

    @Test
    fun aCodeIsSixDigits() {
        assertTrue(AccountRules.code("000000"))
        assertTrue(AccountRules.code("482912"))
        assertFalse(AccountRules.code("48291"))
        assertFalse(AccountRules.code("4829123"))
        assertFalse(AccountRules.code("48a912"))
        assertFalse(AccountRules.code(""))
    }
}