package com.oldmermaidman.gomoku.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.oldmermaidman.gomoku.model.GomokuGame
import com.oldmermaidman.gomoku.model.ScoreBoard
import com.oldmermaidman.gomoku.model.SoundVolume
import com.oldmermaidman.gomoku.model.Stone
import com.oldmermaidman.gomoku.model.TimeControl

/**
 * SharedPreferences-backed settings, cumulative statistics and the current game
 * state. Everything survives process death and app restarts (TZ §8, criterion 6).
 *
 * The board is always 15×15 — that is the size Rapfi plays, and the built-in AI
 * is offered as an alternative opponent on the same board. The difficulty level
 * therefore also selects the engine (see [aiLevel]).
 */
class AppSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var playerColor: Stone
        get() = if (prefs.getString(KEY_COLOR, "BLACK") == "WHITE") Stone.WHITE else Stone.BLACK
        set(value) = prefs.edit { putString(KEY_COLOR, value.name) }

    var forbiddenMoves: Boolean
        get() = prefs.getBoolean(KEY_FORBIDDEN, false)
        set(value) = prefs.edit { putBoolean(KEY_FORBIDDEN, value) }

    var showMoveNumbers: Boolean
        get() = prefs.getBoolean(KEY_NUMBERS, true)
        set(value) = prefs.edit { putBoolean(KEY_NUMBERS, value) }

    /** Move sound on/off. */
    var soundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUND, true)
        set(value) = prefs.edit { putBoolean(KEY_SOUND, value) }

    /**
     * Whether the crash journal is sent to the server on the next launch. Off by
     * default: the journal exists to be shared by hand, and sending it is the player's
     * choice (see README.md, "Crash journal").
     */
    var sendCrashReports: Boolean
        get() = prefs.getBoolean(KEY_SEND_CRASHES, false)
        set(value) = prefs.edit { putBoolean(KEY_SEND_CRASHES, value) }

    /** Volume slider position, `0..SoundVolume.STEPS-1`; see [SoundVolume.percentOf]. */
    var soundVolumeStep: Int
        get() = prefs.getInt(KEY_VOLUME, SoundVolume.DEFAULT_STEP)
        set(value) = prefs.edit { putInt(KEY_VOLUME, value.coerceIn(0, SoundVolume.STEPS - 1)) }

    /**
     * Difficulty, which doubles as the engine choice:
     * [LEVEL_NORMAL] plays the built-in AI, [LEVEL_STRONG] plays Rapfi.
     */
    var aiLevel: Int
        get() = prefs.getInt(KEY_LEVEL, LEVEL_NORMAL)
        set(value) = prefs.edit { putInt(KEY_LEVEL, value) }

    /**
     * Two people on one device instead of a game against the computer. The choice
     * belongs to the game, not to a single match, so it survives a restart; the
     * colour and the difficulty are only used by the computer game.
     */
    var hotseat: Boolean
        get() = prefs.getBoolean(KEY_HOTSEAT, false)
        set(value) = prefs.edit { putBoolean(KEY_HOTSEAT, value) }

    var theme: Int
        get() = prefs.getInt(KEY_THEME, THEME_LIGHT)
        set(value) = prefs.edit { putInt(KEY_THEME, value) }

    /**
     * Game mode: the [TimeControl] ordinal — no clock, classical, rapid or blitz.
     * It belongs to the settings, so the chosen mode survives a restart.
     */
    var gameMode: Int
        get() = prefs.getInt(KEY_MODE, TimeControl.NONE.ordinal)
        set(value) = prefs.edit { putInt(KEY_MODE, value) }

    /**
     * Interface language: a shipped tag such as `ru`, or [LANGUAGE_SYSTEM] to follow
     * the device. The first launch writes the language the device asks for, so the
     * choice is explicit from the start (see [com.oldmermaidman.gomoku.ui.Locales]).
     */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, LANGUAGE_SYSTEM) ?: LANGUAGE_SYSTEM
        set(value) = prefs.edit { putString(KEY_LANGUAGE, value) }

    /** False until a language was settled, i.e. on the very first launch. */
    fun hasLanguage(): Boolean = prefs.contains(KEY_LANGUAGE)

    /**
     * Time left on [color]'s clock, in milliseconds, or [NO_CLOCK_SAVED] when nothing
     * is stored yet. Both clocks of the running game are kept: a game with two people
     * has two of them, while against the computer only the human's ever runs.
     *
     * A game saved by an earlier build carries only the human's time ([KEY_CLOCK_LEFT]),
     * so the human's side falls back to it and the other one starts from the full control.
     */
    fun clockRemainingMs(color: Stone): Long {
        val stored = prefs.getLong(clockKey(color), NO_CLOCK_SAVED)
        if (stored != NO_CLOCK_SAVED) return stored
        val legacy = prefs.getLong(KEY_CLOCK_LEFT, NO_CLOCK_SAVED)
        return if (color == playerColor) legacy else NO_CLOCK_SAVED
    }

    /** Stores both clocks of the running game. */
    fun saveClockRemaining(blackMs: Long, whiteMs: Long) {
        prefs.edit {
            putLong(KEY_CLOCK_BLACK, blackMs)
            putLong(KEY_CLOCK_WHITE, whiteMs)
        }
    }

    fun saveGame(game: GomokuGame) {
        prefs.edit { putString(KEY_GAME, game.encode()) }
    }

    /** Restores the saved game, or starts a fresh one on the standard board. */
    fun restoreGame(): GomokuGame {
        val saved = prefs.getString(KEY_GAME, null)?.let { GomokuGame.decode(it) }
        // A game saved by an older build may use another board size; the app only
        // supports 15×15 now, so such a state is discarded.
        if (saved != null && saved.size == GomokuGame.BOARD_SIZE) return saved
        return newGame()
    }

    fun newGame(): GomokuGame =
        GomokuGame(GomokuGame.BOARD_SIZE, playerColor, forbiddenMoves, hotseat)

    /** Cumulative wins / losses / draws, one set per difficulty level. */
    fun loadScores(): ScoreBoard =
        ScoreBoard.decode(prefs.getString(KEY_STATS, null), LEVEL_COUNT)

    fun saveScores(board: ScoreBoard) {
        prefs.edit { putString(KEY_STATS, board.encode()) }
    }

    companion object {
        /** Difficulty levels; they also select the engine (see [aiLevel]). */
        const val LEVEL_NORMAL = 0
        const val LEVEL_STRONG = 1

        /**
         * A seat reserved for the easy level, which the game does not offer yet: the
         * statistics screen already shows it as an empty block. Appended rather than
         * put first, so the stored statistics of the two existing levels keep their
         * meaning (the format is `…;…;…`, one group per level).
         */
        const val LEVEL_EASY = 2

        /** Number of difficulty levels, i.e. the size of the stored statistics. */
        const val LEVEL_COUNT = 3

        const val THEME_LIGHT = 0
        const val THEME_DARK = 1
        const val THEME_WARM = 2

        /** [clockRemainingMs] before anything was stored. */
        const val NO_CLOCK_SAVED = -1L

        /** [language] before anything was chosen: follow the language of the device. */
        const val LANGUAGE_SYSTEM = ""

        private fun clockKey(color: Stone): String =
            if (color == Stone.BLACK) KEY_CLOCK_BLACK else KEY_CLOCK_WHITE

        private const val PREFS_NAME = "gomoku_prefs"
        private const val KEY_COLOR = "player_color"
        private const val KEY_FORBIDDEN = "forbidden_moves"
        private const val KEY_NUMBERS = "show_move_numbers"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_SEND_CRASHES = "send_crash_reports"
        private const val KEY_VOLUME = "sound_volume_step"
        private const val KEY_LEVEL = "ai_level"
        private const val KEY_HOTSEAT = "two_players"
        private const val KEY_THEME = "theme"
        private const val KEY_MODE = "game_mode"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_CLOCK_BLACK = "clock_black_ms"
        private const val KEY_CLOCK_WHITE = "clock_white_ms"

        /** The human's clock in the format used before both clocks were stored. */
        private const val KEY_CLOCK_LEFT = "clock_remaining_ms"
        private const val KEY_GAME = "game_state"
        private const val KEY_STATS = "stats_by_level"
    }
}
