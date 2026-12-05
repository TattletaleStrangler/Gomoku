package com.oldmermaidman.gomoku

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.oldmermaidman.gomoku.engine.AiStrength
import com.oldmermaidman.gomoku.engine.BuiltInAI
import com.oldmermaidman.gomoku.engine.NativeExe
import com.oldmermaidman.gomoku.engine.RapfiGomokuEngine
import com.oldmermaidman.gomoku.model.GameClock
import com.oldmermaidman.gomoku.model.GameResult
import com.oldmermaidman.gomoku.model.GomokuGame
import com.oldmermaidman.gomoku.model.Move
import com.oldmermaidman.gomoku.model.PlaceOutcome
import com.oldmermaidman.gomoku.model.Stone
import com.oldmermaidman.gomoku.model.TimeControl
import com.oldmermaidman.gomoku.model.clockSideToRun
import com.oldmermaidman.gomoku.model.countedInStatistics
import com.oldmermaidman.gomoku.model.resultOf
import com.oldmermaidman.gomoku.prefs.AppSettings
import com.oldmermaidman.gomoku.rules.ForbiddenMoves
import com.oldmermaidman.gomoku.ui.SettingsValues
import com.oldmermaidman.gomoku.ui.changes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GameUiState(
    val game: GomokuGame,
    val revision: Int,
    val thinking: Boolean,
    val status: String,
    /**
     * Selected difficulty, e.g. "Сложность: Сложный". It implies which engine
     * plays, so the engine is not named separately in the header.
     */
    val difficultyLabel: String
)

/**
 * The player's clock as shown next to the status line. [timed] is false for the
 * "no clock" mode, when nothing is shown at all; [low] marks the last stretch,
 * which the header highlights as a warning.
 */
data class ClockUi(
    val timed: Boolean,
    val remainingMs: Long,
    val low: Boolean
)

/** Immutable snapshot of the position passed to the AI on a background thread. */
private data class GameSnapshot(
    val board: Array<Array<Stone>>,
    val size: Int,
    val aiColor: Stone,
    val forbidden: Boolean,
    /**
     * Stones in the order they were played. Rapfi infers its own color from the
     * first entry of a BOARD command, so this order must be preserved
     * (see RapfiGomokuEngine).
     */
    val history: List<Move>
) {
    constructor(g: GomokuGame) : this(
        Array(g.size) { y -> g.board[y].copyOf() },
        g.size,
        g.aiColor,
        g.forbiddenMoves,
        g.history.toList()
    )
}

/**
 * Game state holder.
 *
 * The board is always 15×15. The difficulty level doubles as the engine choice:
 * **Сложный** runs Rapfi, **Нормальный** and **Легкий** run the built-in AI — the
 * easy one with a capped search depth (`AiStrength`). If Rapfi cannot
 * start, the hard level falls back to the built-in AI and says so in the header.
 *
 * With two people on one device ([com.oldmermaidman.gomoku.model.GomokuGame.hotseat])
 * the engine is never asked for a move: both sides place their own stones, each side
 * has its own clock, the undo button takes back one stone, and the result is not
 * counted in the statistics.
 *
 * The outcome of a finished game is reported through the status line — there is
 * no result dialog, so nothing interrupts the game.
 *
 * Statistics are cumulative, kept separately for each difficulty level and stored
 * between launches.
 */
class GomokuViewModel(app: Application) : AndroidViewModel(app) {

    private val context = app
    private val settings = AppSettings(app)
    private val engine = RapfiGomokuEngine(NativeExe(app))
    private val builtIn = BuiltInAI()

    var game: GomokuGame = settings.restoreGame()
        private set

    val currentSettings: AppSettings get() = settings

    private val _uiState = MutableLiveData<GameUiState>()
    val uiState: LiveData<GameUiState> = _uiState

    /** The clock of the side to move, redrawn several times a second while it runs. */
    private val _clockUi = MutableLiveData<ClockUi>()
    val clockUi: LiveData<ClockUi> = _clockUi

    /**
     * Both clocks: against the computer only the human's ever runs — the engine has
     * its own per-move budget and cannot flag — while two people on one device each
     * have their own, as on a chess clock (see [clockSideToRun]).
     */
    private var blackClock = GameClock(TimeControl.NONE)
    private var whiteClock = GameClock(TimeControl.NONE)

    /** The side whose clock is running now; null while none runs. */
    private var runningSide: Stone? = null

    /** Ticker that keeps the clock display and the timeout check alive. */
    private var clockJob: Job? = null

    /**
     * True while the screen is away. Time spent outside the game is not thinking
     * time, so the clock is frozen then and the remaining time is stored.
     */
    private var clockPaused = true

    private var revision = 0
    private var thinking = false
    private var generation = 0
    private var aiJob: Job? = null
    private var engineChecked = false

    /** Cumulative wins / losses / draws, per difficulty level. */
    private var scores = settings.loadScores()

    /** Result already added to [scores]; null while the running game has none. */
    private var countedResult: GameResult? = null

    /** Level the result was counted for, so undo can roll back the right one. */
    private var countedLevel: Int = AppSettings.LEVEL_NORMAL

    /** False when the restored game was already finished before this session. */
    private var countedByThisSession = false

    init {
        // The chosen opponent is the truth. The settings screen stores it the moment
        // it is picked, so a process killed before the new game was saved leaves a
        // match of the previous mode on disk — it must not be continued as if it
        // belonged to the new one.
        if (game.hotseat != settings.hotseat) {
            game = settings.newGame()
            resetClock()
            settings.saveGame(game)
        } else {
            // The clocks continue where the previous session left them; a new game
            // starts from the full main time of its control.
            restoreClocks()
        }

        // A game restored from disk may already be finished. It must not be added
        // to the statistics again, but undo still has to clear its result. A game of
        // two people is never counted at all, so it has no result to remember.
        countedResult = if (countedInStatistics(game)) resultOf(game) else null
        countedLevel = settings.aiLevel
        countedByThisSession = false

        checkEngineInBackground()
        if (aiToMove()) requestAiMove() else publish()
    }

    // ---- settings ---------------------------------------------------------

    fun applySettings(r: SettingsValues) {
        // The settings screen writes every value the moment it is chosen, so by the
        // time it returns, the stored settings already hold the new ones. Only the
        // running game can say what actually has to be restarted (see [changes]).
        val changes = r.changes(game, blackClock.control)

        settings.playerColor = r.playerColor
        settings.hotseat = r.hotseat
        settings.forbiddenMoves = r.forbidden
        settings.showMoveNumbers = r.showNumbers
        settings.soundEnabled = r.soundEnabled
        settings.soundVolumeStep = r.soundVolumeStep
        settings.aiLevel = r.aiLevel
        settings.theme = r.theme
        settings.gameMode = r.gameMode

        // The forbidden-move rule applies to future moves immediately.
        game.forbiddenMoves = r.forbidden

        // Changing colour or the opponent restarts the game: a game against the
        // computer and a game of two people cannot be the same match. The engine
        // follows the difficulty and is chosen per move, so switching difficulty
        // needs no restart. A game abandoned this way is not counted anywhere.
        if (changes.newGame) startNewGame()

        // A new mode gives the running game a fresh clock on the new control.
        if (changes.timeControl) resetClock()

        settings.saveGame(game)
        publish()
    }

    fun cycleTheme() {
        settings.theme = (settings.theme + 1) % 3
        publish()
    }

    /**
     * Re-reads the statistics from storage, for example after the settings screen
     * cleared them.
     *
     * The bookkeeping of an already counted result is dropped as well: that result
     * no longer exists in the statistics, so it must not be rolled back later.
     */
    fun reloadStats() {
        scores = settings.loadScores()
        countedResult = null
        countedByThisSession = false
        publish()
    }

    // ---- game actions -----------------------------------------------------

    fun onBoardTapped(x: Int, y: Int) {
        if (thinking || game.gameOver) return
        // Against the computer the human owns one colour; with two people on one
        // device the side to move is whoever is holding the device right now.
        if (!game.hotseat && game.currentTurn != game.playerColor) return
        // Insurance against a tap in the very moment the flag falls.
        if (flagFell()) return

        val color = game.currentTurn
        val outcome = game.place(x, y, color)
        if (outcome == PlaceOutcome.INVALID || outcome == PlaceOutcome.OCCUPIED) return

        onMovePlayed(color)
        settings.saveGame(game)
        publish()
        if (aiToMove()) requestAiMove()
    }

    /**
     * Takes back the last round. It also reopens a finished game, so a player who
     * lost to a surprise five can replay that move instead of starting over.
     *
     * A result that was already counted is taken back with the move: losing,
     * undoing and then winning leaves only the win in the statistics.
     */
    fun undo() {
        if (thinking) return
        // A game lost on time stays lost: the clock cannot be wound back, so there
        // is nothing to take back. Everything else, a finished game included, can.
        if (game.timeLoss) return
        if (flagFell()) return

        val historyBefore = game.history.toList()
        if (game.undo()) {
            takeBackIncrements(historyBefore)
            countedResult?.let {
                if (countedByThisSession) {
                    scores.rollback(countedLevel, it)
                    settings.saveScores(scores)
                }
            }
            countedResult = null
            countedByThisSession = false

            settings.saveGame(game)
            publish()
            // Undoing the AI's first move (human plays white) puts black back to move.
            if (aiToMove()) requestAiMove()
        }
    }

    /**
     * Rolls the game back to the position after the first [moveCount] moves — the
     * "continue from this move" action of the history screen.
     *
     * A move the AI is still computing was computed for the position being
     * discarded, so it is dropped. A result that was already counted is taken back
     * with the moves, exactly as in [undo].
     */
    fun rollbackTo(moveCount: Int) {
        // Mirrors the model's own rule, so an in-flight AI move is not cancelled
        // when there is nothing to roll back to.
        if (moveCount < 0 || moveCount >= game.history.size) return
        // Like undo: a game lost on time cannot be continued from an earlier move.
        if (game.timeLoss) return
        if (flagFell()) return

        generation++
        aiJob?.cancel()
        thinking = false

        val historyBefore = game.history.toList()
        game.rollbackTo(moveCount)
        takeBackIncrements(historyBefore)

        countedResult?.let {
            if (countedByThisSession) {
                scores.rollback(countedLevel, it)
                settings.saveScores(scores)
            }
        }
        countedResult = null
        countedByThisSession = false

        settings.saveGame(game)
        publish()
        // Continuing from a move that leaves the AI to play starts its turn at once.
        if (aiToMove()) requestAiMove()
    }

    /**
     * The player gives up. Two people on one device have nobody to resign to, so the
     * screen keeps the button dead (see [com.oldmermaidman.gomoku.MainActivity]) and
     * this method refuses as well.
     */
    fun resign() {
        if (thinking || game.gameOver || game.hotseat) return
        game.resign(game.playerColor)
        settings.saveGame(game)
        publish()
    }

    fun startNewGame() {
        generation++
        aiJob?.cancel()
        thinking = false
        // The finished result stays in the statistics; the new game starts clean.
        countedResult = null
        countedByThisSession = false

        game = settings.newGame()
        resetClock()
        settings.saveGame(game)
        publish()
        if (aiToMove()) requestAiMove()
    }

    override fun onCleared() {
        aiJob?.cancel()
        clockJob?.cancel()
        engine.stop()   // sends END and force-kills if needed (TZ §4.3)
        // No super.onCleared() call: ViewModel.onCleared() is empty.
    }

    // ---- clock ------------------------------------------------------------

    private fun clockOf(color: Stone): GameClock =
        if (color == Stone.BLACK) blackClock else whiteClock

    /** The clock runs exactly while a side is to move in a live game on a visible screen. */
    private fun syncClock() {
        val side = clockSideToRun(game, clockPaused, thinking)
        if (!timed || side == null) {
            stopClock()
            return
        }
        if (runningSide == side) return

        stopClock()
        clockOf(side).start(SystemClock.elapsedRealtime())
        runningSide = side

        clockJob?.cancel()
        clockJob = viewModelScope.launch {
            while (isActive) {
                if (clockOf(side).isFlagged(SystemClock.elapsedRealtime())) {
                    timeOut(side)
                    return@launch
                }
                publishClock()
                delay(CLOCK_TICK_MS)
            }
        }
    }

    /** Freezes the running clock and keeps what is left of it. */
    private fun stopClock() {
        clockJob?.cancel()
        clockJob = null
        val side = runningSide
        if (side != null) {
            clockOf(side).stop(SystemClock.elapsedRealtime())
            runningSide = null
            saveClock()
        }
        publishClock()
    }

    /**
     * A move ends its side's turn: that clock stops and the increment is paid. Against
     * the computer only the human's clock is paid, because only their moves end a
     * timed turn; with two people each side pays for its own move.
     */
    private fun onMovePlayed(color: Stone) {
        if (!isTimedClock(color)) return
        clockOf(color).stop(SystemClock.elapsedRealtime())
        if (!game.gameOver) clockOf(color).addIncrement()
        saveClock()
        publishClock()
    }

    /** True when [color]'s clock is the one that counts in this mode. */
    private fun isTimedClock(color: Stone): Boolean =
        clockOf(color).control.timed && (game.hotseat || color == game.playerColor)

    /**
     * Takes back the increments of the moves that were just undone. The time spent
     * thinking stays spent, but playing a move and taking it back again cannot buy
     * extra time in a timed game. Each side loses the increment of its own moves, so
     * one undo in a game of two people only touches the clock of the side that moved.
     */
    private fun takeBackIncrements(historyBefore: List<Move>) {
        if (!timed) return
        val removed = historyBefore.drop(game.history.size)
        var changed = false
        for ((color, moves) in removed.groupBy { it.color }) {
            if (!isTimedClock(color)) continue
            clockOf(color).removeIncrements(moves.size)
            changed = true
        }
        if (!changed) return

        saveClock()
        publishClock()
    }

    /**
     * Ends the game when the flag has already fallen but the ticker has not caught
     * up yet. True when it did — the caller then has nothing left to do.
     */
    private fun flagFell(): Boolean {
        val side = if (game.hotseat) game.currentTurn else game.playerColor
        if (game.gameOver || !isTimedClock(side)) return false
        if (!clockOf(side).isFlagged(SystemClock.elapsedRealtime())) return false
        timeOut(side)
        return true
    }

    /** [side] ran out of time: the game is lost, as in chess. */
    private fun timeOut(side: Stone) {
        if (game.gameOver) return

        clockJob?.cancel()
        clockJob = null
        clockOf(side).stop(SystemClock.elapsedRealtime())
        runningSide = null
        saveClock()

        game.timeExpired(side)
        settings.saveGame(game)
        publish()       // counts the loss in the statistics, except in a game of two people
        publishClock()
    }

    /** Drops both clocks and starts them over from the control's main time. */
    private fun resetClock() {
        clockJob?.cancel()
        clockJob = null
        runningSide = null
        val control = TimeControl.byId(settings.gameMode)
        blackClock = GameClock(control)
        whiteClock = GameClock(control)
        saveClock()
        publishClock()
    }

    /**
     * Both clocks continue where the previous session left them. A game that never
     * had a clock, or one that has none now, starts from the full main time.
     */
    private fun restoreClocks() {
        val control = TimeControl.byId(settings.gameMode)
        blackClock = GameClock(control, restoredClockMs(Stone.BLACK, control))
        whiteClock = GameClock(control, restoredClockMs(Stone.WHITE, control))
    }

    private fun restoredClockMs(color: Stone, control: TimeControl): Long {
        if (!control.timed) return control.mainTimeMs
        val saved = settings.clockRemainingMs(color)
        return if (saved >= 0L) saved else control.mainTimeMs
    }

    /**
     * The clock the screen shows: the one of the side to move. Against the computer
     * that is always the human's, because the engine's clock never runs.
     */
    private fun publishClock() {
        val now = SystemClock.elapsedRealtime()
        val clock = clockOf(if (game.hotseat) game.currentTurn else game.playerColor)
        _clockUi.value = ClockUi(
            timed = clock.control.timed,
            remainingMs = clock.remainingAt(now),
            low = clock.isLow(now)
        )
    }

    private fun saveClock() {
        settings.saveClockRemaining(blackClock.remainingMs, whiteClock.remainingMs)
    }

    /** Both clocks share the control of the settings, so one of them answers for both. */
    private val timed: Boolean get() = blackClock.control.timed

    /** The screen is visible again: the clock may run. */
    fun onScreenStarted() {
        clockPaused = false
        syncClock()
    }

    /** The screen went away: freeze the clock and store what is left. */
    fun onScreenStopped() {
        clockPaused = true
        syncClock()
    }

    // ---- AI ---------------------------------------------------------------

    /** True when the engine is to move. Never in a game of two people. */
    private fun aiToMove(): Boolean =
        !game.hotseat && !game.gameOver && game.currentTurn == game.aiColor

    private fun requestAiMove() {
        val gen = generation
        val snapshot = GameSnapshot(game)
        thinking = true
        publish()

        aiJob = viewModelScope.launch(Dispatchers.IO) {
            val move = computeAiMove(snapshot)
            if (gen != generation) return@launch
            withContext(Dispatchers.Main) {
                if (gen != generation) return@withContext
                applyAiMove(move)
            }
        }
    }

    private fun applyAiMove(move: Move?) {
        if (move != null && !game.gameOver && game.currentTurn == game.aiColor) {
            game.place(move.x, move.y, game.aiColor)
        }
        thinking = false
        settings.saveGame(game)
        publish()
    }

    private fun computeAiMove(snapshot: GameSnapshot): Move? {
        var move: Move? = null

        // How far the built-in AI is allowed to think: the easy level is capped by
        // depth, the other levels search until their time budget runs out.
        val strength = AiStrength.forLevel(settings.aiLevel)

        // Difficulty selects the engine: "hard" plays Rapfi, "normal" and "easy" the
        // built-in AI (easy with a depth cap, see AiStrength). If Rapfi is unavailable
        // the built-in AI takes over at the hard level too.
        if (settings.aiLevel == AppSettings.LEVEL_STRONG && engine.available) {
            // Stones are passed in move order — Rapfi derives its own color from
            // the first BOARD entry (see RapfiGomokuEngine).
            move = engine.nextMove(
                moves = snapshot.history,
                aiColor = snapshot.aiColor,
                boardSize = snapshot.size,
                renju = snapshot.forbidden,
                timeLimitMs = rapfiTimeBudget()
            )
            if (move != null && !isValidAiMove(snapshot, move)) move = null
        }

        if (move == null) {
            move = builtIn.nextMove(
                current = snapshot.board,
                aiColor = snapshot.aiColor,
                maxDepth = strength.maxDepth,             // ID controls depth
                timeLimitMs = strength.timeLimitMs,
                forbiddenMoves = snapshot.forbidden
            )
        }
        return move
    }

    private fun isValidAiMove(snapshot: GameSnapshot, move: Move): Boolean {
        if (move.x !in 0 until snapshot.size || move.y !in 0 until snapshot.size) return false
        if (snapshot.board[move.y][move.x] != Stone.EMPTY) return false
        if (snapshot.aiColor == Stone.BLACK && snapshot.forbidden) {
            val board = snapshot.board
            board[move.y][move.x] = Stone.BLACK
            val ok = !ForbiddenMoves.isForbidden(board, move.x, move.y)
            board[move.y][move.x] = Stone.EMPTY
            if (!ok) return false
        }
        return true
    }

    /**
     * Time budget handed to Rapfi as `INFO timeout_turn`, kept comfortably below
     * RapfiGomokuEngine's 12 s reply timeout.
     */
    private fun rapfiTimeBudget(): Long = 5000L

    private fun checkEngineInBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            engine.initAndSelfCheck()
            withContext(Dispatchers.Main) {
                engineChecked = true
                publish()
            }
        }
    }

    // ---- UI state ---------------------------------------------------------

    /**
     * Adds a freshly finished game to the statistics, once. The result is
     * attributed to the level that was selected when the game ended.
     *
     * A game of two people on one device belongs to neither of them: it is played
     * for fun and is not counted anywhere.
     */
    private fun syncScore() {
        if (!countedInStatistics(game)) return
        val result = resultOf(game) ?: return
        if (countedResult != null) return

        countedLevel = settings.aiLevel
        scores.record(countedLevel, result)
        settings.saveScores(scores)
        countedResult = result
        countedByThisSession = true
    }

    private fun publish() {
        syncScore()
        syncClock()
        revision++
        _uiState.value = GameUiState(
            game = game,
            revision = revision,
            thinking = thinking,
            status = buildStatus(),
            difficultyLabel = buildDifficultyLabel()
        )
    }

    /** Also carries the result of a finished game — that is the only report shown. */
    private fun buildStatus(): String = when {
        game.gameOver -> when {
            game.timeLoss && game.hotseat -> context.getString(
                if (game.winner == Stone.WHITE) R.string.time_loss_black else R.string.time_loss_white
            )
            game.timeLoss -> context.getString(R.string.time_loss)
            game.forbiddenLoss -> context.getString(R.string.forbidden_loss)
            game.winner == Stone.BLACK -> context.getString(R.string.black_wins)
            game.winner == Stone.WHITE -> context.getString(R.string.white_wins)
            else -> context.getString(R.string.draw)
        }
        game.hotseat -> context.getString(
            if (game.currentTurn == Stone.BLACK) R.string.hotseat_turn_black
            else R.string.hotseat_turn_white
        )
        thinking -> context.getString(R.string.computer_thinking)
        game.currentTurn == game.playerColor -> context.getString(R.string.your_turn)
        else -> context.getString(R.string.computer_turn)
    }

    private fun levelName(level: Int): String = context.getString(
        when (level) {
            AppSettings.LEVEL_EASY -> R.string.level_easy
            AppSettings.LEVEL_STRONG -> R.string.level_strong
            else -> R.string.level_normal
        }
    )

    /**
     * The header shows the difficulty rather than the engine name, because the
     * difficulty already implies which engine plays. A game of two people has no
     * difficulty at all, so it simply says who is playing.
     *
     * The only addition is a short hint when the "hard" level cannot use Rapfi:
     * a silent fallback to the weaker engine would otherwise mislead the player.
     */
    private fun buildDifficultyLabel(): String {
        if (game.hotseat) return context.getString(R.string.opponent_hotseat)

        val base = context.getString(R.string.difficulty_label, levelName(settings.aiLevel))

        val hardWithoutEngine = settings.aiLevel == AppSettings.LEVEL_STRONG &&
            engineChecked && !engine.available
        return if (hardWithoutEngine) {
            base + context.getString(R.string.engine_fallback_suffix)
        } else {
            base
        }
    }

    private companion object {
        /**
         * How often the running clock is redrawn. The display shows whole seconds,
         * so this only has to be fine enough for the flag to fall on time.
         */
        const val CLOCK_TICK_MS = 250L
    }
}
