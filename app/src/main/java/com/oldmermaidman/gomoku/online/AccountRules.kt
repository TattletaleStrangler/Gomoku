package com.oldmermaidman.gomoku.online

/**
 * The shapes the account endpoints accept — checked here for an answer without a round
 * trip, and again by the server, which stays authoritative.
 *
 * Plain functions on strings, so the rules are covered by a JVM test without Android.
 */
object AccountRules {

    /** 3–24 letters, digits, underscore or hyphen — the server's pattern as well. */
    fun nickname(value: String): Boolean = value.matches(Regex("^[A-Za-z0-9_-]{3,24}$"))

    /**
     * At least 8 characters, at most 72 UTF-8 **bytes**: BCrypt hashes only the first 72
     * bytes, so a longer password would be silently truncated and two passwords with the
     * same 72-byte prefix would open the same account (TZ_BACKEND.md §9). Thirty-seven
     * Cyrillic letters, for example, are 74 bytes and are refused here and by the server.
     */
    fun password(value: String): Boolean =
        value.length >= MIN_PASSWORD_CHARS &&
            value.toByteArray(Charsets.UTF_8).size <= MAX_PASSWORD_BYTES

    /** An address with a domain: what a letter can actually be delivered to. */
    fun email(value: String): Boolean =
        value.length <= 254 && value.matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))

    /** The six digits of a confirmation or reset code. */
    fun code(value: String): Boolean = value.matches(Regex("^[0-9]{6}$"))

    /** The lower border: a policy about typing, counted in characters. */
    const val MIN_PASSWORD_CHARS = 8

    /** The upper border: what BCrypt reads, counted in UTF-8 bytes. */
    const val MAX_PASSWORD_BYTES = 72
}