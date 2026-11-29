package com.oldmermaidman.gomoku.engine

import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * How hard the built-in AI tries at one difficulty level: how many plies it may look
 * ahead and how long it may think about a move.
 *
 * The easy level is capped by **depth** rather than by time: three plies finish in
 * milliseconds on any device, so the weakness does not depend on how powerful the
 * phone is (a time cap would let a fast device search deeper than a slow one). The
 * other two levels keep the old behaviour — search until the time budget runs out —
 * where `maxDepth` is only an upper bound that is never reached first.
 *
 * What the cap does *not* change: the forced-move ladder of [BuiltInAI] still runs
 * before the search, so even the easy level takes its own five and blocks one — it is
 * weak, not broken. Further ways to weaken it are listed in `FEATURES.md`,
 * «Идеи на будущее», item 4.
 */
data class AiStrength(
    /** Upper bound for iterative deepening; the time budget may stop it earlier. */
    val maxDepth: Int,
    /** Hard time budget for one move, in milliseconds. */
    val timeLimitMs: Long,
) {
    companion object {

        /** Three plies: its move, the opponent's answer, its own follow-up. */
        val EASY = AiStrength(maxDepth = 3, timeLimitMs = 500)

        val NORMAL = AiStrength(maxDepth = 99, timeLimitMs = 1_500)

        /** Also the fallback of the hard level when Rapfi cannot be started. */
        val STRONG = AiStrength(maxDepth = 99, timeLimitMs = 3_000)

        /** The strength of a stored difficulty ([AppSettings.LEVEL_*]). */
        fun forLevel(level: Int): AiStrength = when (level) {
            AppSettings.LEVEL_EASY -> EASY
            AppSettings.LEVEL_STRONG -> STRONG
            else -> NORMAL
        }
    }
}