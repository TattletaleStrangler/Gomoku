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

    /** 8..72 characters: BCrypt only reads the first 72 bytes (TZ_BACKEND.md §9). */
    fun password(value: String): Boolean = value.length in 8..72

    /** An address with a domain: what a letter can actually be delivered to. */
    fun email(value: String): Boolean =
        value.length <= 254 && value.matches(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))

    /** The six digits of a confirmation or reset code. */
    fun code(value: String): Boolean = value.matches(Regex("^[0-9]{6}$"))
}