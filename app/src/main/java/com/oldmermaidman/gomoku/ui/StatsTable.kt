package com.oldmermaidman.gomoku.ui

import androidx.annotation.StringRes
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.model.ScoreBoard
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * What the statistics screen shows: one block per difficulty level and the total
 * across them (the owner's item 3).
 *
 * Pure data over [ScoreBoard], so the screen only paints it and the totals are
 * covered by a JVM test without Android.
 */
data class LevelStats(
    /** The level's name, e.g. «Нормальный»; the screen puts it into a title. */
    @param:StringRes val nameRes: Int,
    val wins: Int,
    val losses: Int,
    val draws: Int,
) {
    /** Games of this level: wins, losses and draws together. */
    val total: Int get() = wins + losses + draws
}

/** The whole screen: the levels in display order and the games of all of them. */
data class StatsData(val levels: List<LevelStats>) {
    val totalGames: Int get() = levels.sumOf { it.total }
}

object StatsTable {

    /**
     * The blocks of [board] in display order: easy first, then normal, then hard.
     *
     * The easy level has no games yet (there is no such level in the game), so its
     * slot simply reads zero — the block is there to be filled once it arrives.
     */
    fun of(board: ScoreBoard): StatsData = StatsData(
        listOf(
            level(R.string.level_easy, board, AppSettings.LEVEL_EASY),
            level(R.string.level_normal, board, AppSettings.LEVEL_NORMAL),
            level(R.string.level_strong, board, AppSettings.LEVEL_STRONG),
        )
    )

    private fun level(@StringRes nameRes: Int, board: ScoreBoard, level: Int): LevelStats {
        val score = board.scoreOf(level)
        return LevelStats(nameRes, score.wins, score.losses, score.draws)
    }
}