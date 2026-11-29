package com.oldmermaidman.gomoku.ui

import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.model.GameResult
import com.oldmermaidman.gomoku.model.ScoreBoard
import com.oldmermaidman.gomoku.prefs.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The numbers behind the statistics screen: one block per level in the order they are
 * listed, each with its own wins / losses / draws and a total, and the games of all
 * levels together at the bottom (the owner's item 3).
 */
class StatsTableTest {

    @Test
    fun levelsAreListedEasyFirstThenNormalThenHard() {
        val data = StatsTable.of(ScoreBoard(AppSettings.LEVEL_COUNT))

        assertEquals(
            listOf(R.string.level_easy, R.string.level_normal, R.string.level_strong),
            data.levels.map { it.nameRes }
        )
    }

    @Test
    fun everyLevelKeepsItsOwnNumbersAndTheScreenAddsThemUp() {
        val board = ScoreBoard(AppSettings.LEVEL_COUNT)
        repeat(100) { board.record(AppSettings.LEVEL_EASY, GameResult.WIN) }
        repeat(7) { board.record(AppSettings.LEVEL_EASY, GameResult.LOSS) }
        repeat(3) { board.record(AppSettings.LEVEL_EASY, GameResult.DRAW) }
        repeat(11) { board.record(AppSettings.LEVEL_NORMAL, GameResult.WIN) }
        repeat(5) { board.record(AppSettings.LEVEL_NORMAL, GameResult.LOSS) }
        repeat(1) { board.record(AppSettings.LEVEL_NORMAL, GameResult.DRAW) }
        repeat(4) { board.record(AppSettings.LEVEL_STRONG, GameResult.WIN) }
        repeat(15) { board.record(AppSettings.LEVEL_STRONG, GameResult.LOSS) }

        val data = StatsTable.of(board)

        val easy = data.levels[0]
        assertEquals(100, easy.wins)
        assertEquals(7, easy.losses)
        assertEquals(3, easy.draws)
        assertEquals(110, easy.total)

        assertEquals(11, data.levels[1].wins)
        assertEquals(5, data.levels[1].losses)
        assertEquals(1, data.levels[1].draws)
        assertEquals(17, data.levels[1].total)

        assertEquals(4, data.levels[2].wins)
        assertEquals(15, data.levels[2].losses)
        assertEquals(0, data.levels[2].draws)
        assertEquals(19, data.levels[2].total)

        // Every block counts, the empty easy one included.
        assertEquals(146, data.totalGames)
    }

    @Test
    fun theTotalIsTheGamesOfTheLevelsThatExistToday() {
        // The owner's sketch: the easy block is still empty, and the games of the two
        // existing levels are the total of the screen — 17 + 19 = 36.
        val board = ScoreBoard(AppSettings.LEVEL_COUNT)
        repeat(11) { board.record(AppSettings.LEVEL_NORMAL, GameResult.WIN) }
        repeat(5) { board.record(AppSettings.LEVEL_NORMAL, GameResult.LOSS) }
        board.record(AppSettings.LEVEL_NORMAL, GameResult.DRAW)
        repeat(4) { board.record(AppSettings.LEVEL_STRONG, GameResult.WIN) }
        repeat(15) { board.record(AppSettings.LEVEL_STRONG, GameResult.LOSS) }

        val data = StatsTable.of(board)

        assertEquals(0, data.levels[0].total)
        assertEquals(17, data.levels[1].total)
        assertEquals(19, data.levels[2].total)
        assertEquals(36, data.totalGames)
    }

    @Test
    fun theEasyBlockStaysZeroUntilTheLevelArrives() {
        val board = ScoreBoard(AppSettings.LEVEL_COUNT)
        board.record(AppSettings.LEVEL_NORMAL, GameResult.WIN)
        board.record(AppSettings.LEVEL_STRONG, GameResult.LOSS)

        val data = StatsTable.of(board)

        assertEquals(0, data.levels[0].total)
        assertEquals(1, data.levels[1].wins)
        assertEquals(1, data.levels[2].losses)
        assertEquals(2, data.totalGames)
    }

    @Test
    fun statisticsSavedBeforeTheEasySeatExistedKeepTheirMeaning() {
        // The easy seat was appended, so data written by an older build
        // (`normal;strong`) still lands on the levels it always meant.
        val board = ScoreBoard.decode("1,2,3;4,5,6", AppSettings.LEVEL_COUNT)

        val data = StatsTable.of(board)

        assertEquals(0, data.levels[0].total)
        assertEquals(6, data.levels[1].total)
        assertEquals(15, data.levels[2].total)
        assertEquals(21, data.totalGames)
    }
}