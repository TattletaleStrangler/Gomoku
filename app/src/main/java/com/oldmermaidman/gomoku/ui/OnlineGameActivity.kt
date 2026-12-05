package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityOnlineGameBinding
import com.oldmermaidman.gomoku.model.Stone
import com.oldmermaidman.gomoku.net.RemoteClock
import com.oldmermaidman.gomoku.net.SocketState
import com.oldmermaidman.gomoku.online.GameBar
import com.oldmermaidman.gomoku.online.OnlineClockUi
import com.oldmermaidman.gomoku.online.OnlineFinish
import com.oldmermaidman.gomoku.online.OnlineGameUi
import com.oldmermaidman.gomoku.online.OnlineGameViewModel
import com.oldmermaidman.gomoku.online.OnlineOutcome
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * The online game screen (TZ §11.4).
 *
 * The board is the same [BoardView] the offline game uses; only the source of the moves
 * differs. The server owns the rules and the result, so the screen never judges a
 * position — it replays the snapshot's moves and draws what the server says.
 *
 * Every question this screen asks — an undo request, a draw or rematch offer, a
 * resignation or block confirmation — is a panel over the board rather than a dialog:
 * the project keeps the game free of modal windows (FEATURES.md).
 */
class OnlineGameActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_GAME_ID = "game_id"

        /** How long the result of a finished game stays over the board. */
        private const val RESULT_MS = 3_000L

        /** How long a message stays on the panel before the screen goes back. */
        private const val EXIT_MS = 1_500L

        fun intent(context: Context, gameId: String): Intent =
            Intent(context, OnlineGameActivity::class.java).putExtra(EXTRA_GAME_ID, gameId)
    }

    private lateinit var binding: ActivityOnlineGameBinding
    private lateinit var theme: GomokuTheme

    private val gameId: String by lazy { intent.getStringExtra(EXTRA_GAME_ID).orEmpty() }

    private val viewModel: OnlineGameViewModel by viewModels {
        OnlineGameViewModel.Factory(application, gameId)
    }

    private var current: OnlineGameUi? = null
    private var clock = OnlineClockUi()
    private var flash: String? = null

    /** The question the panel is asking right now, if any; see [renderOverlay]. */
    private var ask: Ask? = null

    /** True when a confirmed resignation must also leave the screen (the back arrow). */
    private var exitAfterResign = false

    /** The outcome already announced in large type, so it is shown once per game. */
    private var announced: OnlineOutcome? = null

    /** Whether the «Ещё» panel is open over the board. */
    private var moreOpen = false

    /** True inside the panel when it shows the reasons, not the actions. */
    private var reportMode = false

    private val handler = Handler(Looper.getMainLooper())

    /** The questions with no server deadline: they simply wait for an answer. */
    private enum class Ask { RESIGN, BLOCK, CANCEL_REMATCH }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (gameId.isEmpty()) {
            finish()
            return
        }

        binding = ActivityOnlineGameBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyTheme()

        // Until the first snapshot arrives the clocks are unknown: the button must not
        // look live just because the layout enables it by default.
        binding.btnUndo.isEnabled = false

        binding.btnGameBack.setOnClickListener { leaveGame() }
        binding.boardView.onCellTapped = { x, y -> viewModel.move(x, y) }
        binding.btnUndo.setOnClickListener { viewModel.requestUndo() }
        binding.btnDraw.setOnClickListener { viewModel.offerDraw() }
        // Resigning is one tap from the bar but always confirmed on the panel.
        binding.btnResign.setOnClickListener { askFor(Ask.RESIGN, exitAfter = false) }
        binding.btnRematch.setOnClickListener { viewModel.rematch() }

        // The «Ещё» panel: the code, the report and the block live behind it, so the
        // bar itself never grows to five equal buttons (the sample).
        binding.btnMore.setOnClickListener { openMore() }
        binding.btnMoreCopy.setOnClickListener { CodeShare.copy(this, current?.snapshot?.code.orEmpty()) }
        binding.btnMoreReport.setOnClickListener { showReportReasons(true) }
        binding.btnMoreClose.setOnClickListener { closeMore() }
        binding.btnMoreBlock.setOnClickListener {
            closeMore()
            askFor(Ask.BLOCK, exitAfter = false)
        }
        binding.btnReportCancel.setOnClickListener { closeMore() }
        binding.btnReasonNickname.setOnClickListener { sendReport("NICKNAME") }
        binding.btnReasonStalling.setOnClickListener { sendReport("STALLING") }
        binding.btnReasonCheating.setOnClickListener { sendReport("CHEATING") }
        binding.btnReasonOther.setOnClickListener { sendReport("OTHER") }

        // The same panel answers whichever request is waiting.
        binding.btnAskAccept.setOnClickListener { decide(true) }
        binding.btnAskDecline.setOnClickListener { decide(false) }
        // The system back gesture behaves like the arrow in the top bar.
        onBackPressedDispatcher.addCallback(this) { leaveGame() }

        viewModel.state.observe(this) { state ->
            current = state
            renderState(state)
            renderOverlay()
        }
        viewModel.clock.observe(this) { value ->
            clock = value
            renderClock()
            renderOverlay()
        }
        viewModel.flash.observe(this) { message ->
            flash = message
            renderOverlay()
        }
        // How an offer of ours ended when it was not accepted: say so, then go back.
        viewModel.rematchAnswer.observe(this) { res ->
            if (res == null) return@observe
            viewModel.consumeRematchAnswer()
            say(getString(res), leaveAfterMs = EXIT_MS)
        }
        viewModel.gone.observe(this) { gone ->
            if (gone) finish()
        }
        // The rematch answer belongs to another game: open it instead of applying it here.
        viewModel.rematchGame.observe(this) { game ->
            if (game == null) return@observe
            viewModel.consumeRematch()
            startActivity(
                if (game.status == "ACTIVE") {
                    OnlineGameActivity.intent(this, game.gameId)
                } else {
                    // The room is waiting: its screen shows the code and polls for the opponent.
                    OnlineActivity.intent(this)
                },
            )
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onScreenStarted()
    }

    override fun onStop() {
        // Leaving the screen does not stop the game: the server keeps the clocks running.
        viewModel.onScreenStopped()
        super.onStop()
    }

    override fun onDestroy() {
        // The result panel hides itself on a delayed message; it must not outlive the screen.
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---- rendering --------------------------------------------------------

    private fun renderState(state: OnlineGameUi?) {
        if (state == null) {
            binding.tvGameStatus.text = getString(R.string.account_working)
            return
        }

        binding.boardView.game = state.board
        binding.boardView.theme = theme
        binding.boardView.showMoveNumbers = AppSettings(this).showMoveNumbers
        binding.boardView.ghost = state.ghost
        binding.boardView.winningLine = state.winningLine
        binding.boardView.invalidate()

        binding.tvOpponent.text = getString(
            R.string.online_opponent,
            if (state.opponentDeleted) getString(R.string.blocks_deleted) else state.opponent,
        )
        binding.tvRole.text = getString(
            if (state.you == Stone.BLACK) R.string.online_you_black else R.string.online_you_white
        )
        binding.tvGameStatus.text = statusText(state)
        // The board is one view; the state line is what a screen reader gets from
        // it, the stones come from its virtual cells (UI_REVIEW §7.2).
        binding.boardView.contentDescription = statusText(state)

        binding.btnUndo.text = getString(R.string.online_undo, state.undoRemaining)
        renderUndoButton()
        binding.btnResign.isEnabled = !state.busy && !state.finished && state.snapshot.status == "ACTIVE"

        // The bar is contextual (GameBar): three actions while the game runs, the one
        // next step once it is over. The «Ещё» button is always there (copy, report and
        // block live behind it), so it is not part of the model.
        val bar = GameBar.of(state.finished, state.pendingRematch != null, state.rematchRemaining)
        binding.btnUndo.visibility = if (bar.undo) View.VISIBLE else View.GONE
        binding.btnDraw.visibility = if (bar.draw) View.VISIBLE else View.GONE
        binding.btnResign.visibility = if (bar.resign) View.VISIBLE else View.GONE
        binding.btnRematch.visibility = if (bar.rematch) View.VISIBLE else View.GONE

        // The panel shows what is possible right now: the code while the game is alive and
        // was opened by a code, the block only where the game is decided.
        binding.btnMoreCopy.visibility = if (state.canShareCode) View.VISIBLE else View.GONE
        binding.btnMoreBlock.visibility = if (state.finished) View.VISIBLE else View.GONE

        binding.btnRematch.isEnabled = !state.busy
        binding.btnDraw.isEnabled = !state.busy &&
            state.snapshot.status == "ACTIVE" &&
            state.pendingUndo == null &&
            state.pendingDraw == null &&
            state.drawRemaining > 0
        binding.btnRematch.text = getString(R.string.online_rematch)

        val connected = state.socket == SocketState.OPEN
        binding.tvConnection.visibility = if (connected) View.GONE else View.VISIBLE
        binding.tvConnection.text = if (connected) "" else getString(R.string.online_connection_lost)
    }

    private fun renderClock() {
        // The undo window is measured in time, so the button follows the clock even when
        // the game itself has no clock.
        renderUndoButton()
        binding.clockRow.visibility = if (clock.timed) View.VISIBLE else View.GONE
        if (!clock.timed) return

        val me = current?.you ?: Stone.BLACK
        binding.tvClockYou.text = clock.youRemainingMs?.let { formatClock(it) }.orEmpty()
        binding.tvClockOpponent.text = clock.opponentRemainingMs?.let { formatClock(it) }.orEmpty()

        binding.tvClockYou.setTextColor(clockColor(clock.youRemainingMs, clock.running == me))
        binding.tvClockOpponent.setTextColor(
            clockColor(clock.opponentRemainingMs, clock.running == me.opponent())
        )
    }

    /**
     * The undo button follows the clock: it is live only in the two seconds after our own
     * move (FEATURES.md), never for the player who still has to make one.
     */
    private fun renderUndoButton() {
        binding.btnUndo.isEnabled = clock.canUndo
    }

    /** Accent while running, warning colour in the last seconds, plain otherwise. */
    private fun clockColor(remainingMs: Long?, running: Boolean): Int = when {
        remainingMs == null -> theme.statusText
        remainingMs <= RemoteClock.LOW_TIME_MS -> theme.timeLow
        running -> theme.accentText
        else -> theme.statusText
    }

    private fun renderOverlay() {
        val state = current
        val question = ask
        val message = flash
        when {
            question != null -> {
                binding.askOverlay.visibility = View.VISIBLE
                binding.tvAskText.text = askText(question)
                binding.tvAskCountdown.text = ""
                binding.askButtons.visibility = View.VISIBLE
            }
            message != null -> {
                binding.askOverlay.visibility = View.VISIBLE
                binding.tvAskText.text = message
                binding.tvAskCountdown.text = ""
                binding.askButtons.visibility = View.GONE
            }
            state?.pendingUndo != null -> {
                binding.askOverlay.visibility = View.VISIBLE
                // FEATURES.md: both sides see the same text; only the asked side decides.
                binding.tvAskText.text = getString(R.string.online_undo_request_text)
                binding.tvAskCountdown.text = clock.undoSeconds
                    ?.let { getString(R.string.online_undo_seconds, it) }
                    .orEmpty()
                binding.askButtons.visibility =
                    if (state.pendingUndo.requestedByMe) View.GONE else View.VISIBLE
            }
            state?.pendingDraw != null -> {
                binding.askOverlay.visibility = View.VISIBLE
                binding.tvAskText.text = getString(R.string.online_draw_offered)
                binding.tvAskCountdown.text = clock.drawSeconds
                    ?.let { getString(R.string.online_undo_seconds, it) }
                    .orEmpty()
                binding.askButtons.visibility =
                    if (state.pendingDraw.requestedByMe) View.GONE else View.VISIBLE
            }
            state?.pendingRematch != null -> {
                binding.askOverlay.visibility = View.VISIBLE
                // The one who asked watches the clock; the other one answers.
                binding.tvAskText.text = getString(
                    if (state.pendingRematch.requestedByMe) {
                        R.string.rematch_waiting
                    } else {
                        R.string.rematch_offered
                    }
                )
                binding.tvAskCountdown.text = clock.rematchSeconds
                    ?.let { getString(R.string.online_undo_seconds, it) }
                    .orEmpty()
                binding.askButtons.visibility =
                    if (state.pendingRematch.requestedByMe) View.GONE else View.VISIBLE
            }
            else -> binding.askOverlay.visibility = View.GONE
        }

        // A question on the board panel wins: the «Ещё» panel steps aside while one
        // is shown, so the screen never stacks two panels over the board.
        if (question != null || message != null || state?.pendingUndo != null ||
            state?.pendingDraw != null || state?.pendingRematch != null
        ) {
            if (moreOpen) {
                moreOpen = false
                reportMode = false
            }
        }
        binding.moreOverlay.visibility = if (moreOpen) View.VISIBLE else View.GONE
        binding.moreMainGroup.visibility = if (reportMode) View.GONE else View.VISIBLE
        binding.moreReportGroup.visibility = if (reportMode) View.VISIBLE else View.GONE

        renderResult(state)
    }

    // ---- the «Ещё» panel --------------------------------------------------

    private fun openMore() {
        reportMode = false
        moreOpen = true
        renderOverlay()
    }

    private fun closeMore() {
        moreOpen = false
        reportMode = false
        renderOverlay()
    }

    private fun showReportReasons(show: Boolean) {
        reportMode = show
        renderOverlay()
    }

    /**
     * Sends the chosen reason. The short list stays inside the same panel — the project
     * keeps every question of the game off system dialogs (FEATURES.md).
     */
    private fun sendReport(reason: String) {
        closeMore()
        viewModel.reportOpponent(reason)
    }

    /** The wording of the question the panel is asking. */
    private fun askText(question: Ask): String = when (question) {
        Ask.RESIGN -> getString(R.string.resign_confirm_title)
        Ask.CANCEL_REMATCH -> getString(R.string.rematch_cancel_title)
        Ask.BLOCK -> {
            val nickname = current?.opponent.orEmpty()
            if (nickname.isBlank()) {
                getString(R.string.block_confirm_text_generic)
            } else {
                getString(R.string.block_confirm_text, nickname)
            }
        }
    }

    /**
     * Announces the result of a finished game in large type and takes it away after a few
     * seconds, so the board stays there to be looked at. One announcement per game.
     */
    private fun renderResult(state: OnlineGameUi?) {
        if (state == null || !state.finished || state.outcome == OnlineOutcome.NONE) {
            announced = null
            binding.resultOverlay.visibility = View.GONE
            return
        }
        if (announced == state.outcome) return

        announced = state.outcome
        binding.tvResultTitle.text = getString(
            when (state.outcome) {
                OnlineOutcome.YOU_WIN -> R.string.result_win
                OnlineOutcome.YOU_LOSE -> R.string.result_loss
                else -> R.string.result_draw
            }
        )
        binding.tvResultTitle.setTextColor(
            when (state.outcome) {
                OnlineOutcome.YOU_WIN -> theme.win
                OnlineOutcome.YOU_LOSE -> theme.loss
                else -> theme.draw
            }
        )
        binding.tvResultReason.text = resultReason(state)
        binding.tvResultReason.setTextColor(theme.statusText)
        binding.resultOverlay.visibility = View.VISIBLE

        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ binding.resultOverlay.visibility = View.GONE }, RESULT_MS)
    }

    /** The second line of the result: what exactly happened, from this side of the board. */
    private fun resultReason(state: OnlineGameUi): String {
        val won = state.outcome == OnlineOutcome.YOU_WIN
        val reason = when (state.finish) {
            OnlineFinish.FIVE -> if (won) R.string.result_win_five else R.string.result_loss_five
            OnlineFinish.FORBIDDEN ->
                if (won) R.string.result_win_forbidden else R.string.result_loss_forbidden
            OnlineFinish.TIMEOUT ->
                if (won) R.string.result_win_timeout else R.string.result_loss_timeout
            OnlineFinish.RESIGN ->
                if (won) R.string.result_win_resign else R.string.result_loss_resign
            // Leaving is only ever seen from the side that stayed in the game.
            OnlineFinish.ABANDON ->
                if (won) R.string.result_win_abandon else R.string.online_finish_abandon
            OnlineFinish.AGREE -> R.string.result_draw_agree
            OnlineFinish.NONE -> return ""
        }
        return getString(reason)
    }

    /**
     * The way out of the screen. An unfinished game is not left by a tap on the arrow —
     * the player is asked whether they resign; a finished game simply returns to the
     * online screen (the player cannot wander off in the middle of a game).
     */
    private fun leaveGame() {
        val state = current
        // Waiting for an answer to an offer of our own: the way out is to withdraw it.
        if (state?.pendingRematch?.requestedByMe == true) {
            askFor(Ask.CANCEL_REMATCH, exitAfter = false)
            return
        }
        if (state != null && !state.finished) {
            askFor(Ask.RESIGN, exitAfter = true)
            return
        }
        finish()
    }

    /** Puts a message on the panel and, when asked, leaves the screen after a moment. */
    private fun say(text: String, leaveAfterMs: Long? = null) {
        flash = text
        renderOverlay()
        if (leaveAfterMs != null) {
            handler.postDelayed({ finish() }, leaveAfterMs)
        }
    }

    /** Puts a question on the panel; [exitAfter] also leaves the screen on a "yes". */
    private fun askFor(question: Ask, exitAfter: Boolean) {
        ask = question
        exitAfterResign = exitAfter
        renderOverlay()
    }

    /** The panel's "yes" and "no" answer whichever question is on it. */
    private fun decide(accept: Boolean) {
        val question = ask
        if (question != null) {
            ask = null
            val leave = exitAfterResign
            exitAfterResign = false
            if (accept) {
                when (question) {
                    Ask.RESIGN -> {
                        viewModel.resign()
                        if (leave) finish()
                    }
                    Ask.BLOCK -> viewModel.blockOpponent()
                    Ask.CANCEL_REMATCH -> viewModel.cancelRematch()
                }
            }
            renderOverlay()
            return
        }

        val state = current ?: return
        if (state.pendingRematch != null) {
            viewModel.decideRematch(accept)
        } else if (state.pendingDraw != null) {
            viewModel.decideDraw(accept)
        } else {
            viewModel.decideUndo(accept)
        }
    }

    private fun statusText(state: OnlineGameUi): String = when {
        state.finished -> resultText(state)
        state.snapshot.status == "WAITING" -> getString(R.string.online_waiting_opponent)
        state.yourTurn -> getString(R.string.online_turn_you)
        else -> getString(R.string.online_turn_opponent)
    }

    private fun resultText(state: OnlineGameUi): String {
        val outcome = when (state.outcome) {
            OnlineOutcome.YOU_WIN -> R.string.online_result_you_win
            OnlineOutcome.YOU_LOSE -> R.string.online_result_you_lose
            OnlineOutcome.DRAW -> R.string.online_result_draw
            OnlineOutcome.NONE -> R.string.online_game_over
        }
        val reason = when (state.finish) {
            OnlineFinish.FIVE -> R.string.online_finish_five
            OnlineFinish.FORBIDDEN -> R.string.online_finish_forbidden
            OnlineFinish.TIMEOUT -> R.string.online_finish_timeout
            OnlineFinish.RESIGN -> R.string.online_finish_resign
            OnlineFinish.ABANDON -> R.string.online_finish_abandon
            OnlineFinish.AGREE -> R.string.online_finish_agree
            OnlineFinish.NONE -> null
        }
        val result = if (reason == null) {
            getString(outcome)
        } else {
            getString(outcome) + " · " + getString(reason)
        }
        // A ranked game also moved the rating; showing the change here is the whole
        // point of playing quick games.
        val delta = state.ratingDelta ?: return result
        val sign = if (delta >= 0) "+" else "−"
        return result + " · " + getString(R.string.online_rating_delta, sign, kotlin.math.abs(delta))
    }

    /** mm:ss, rounded up, so a second is still on the display while any part of it is left. */
    private fun formatClock(remainingMs: Long): String {
        val seconds = (remainingMs + 999) / 1_000
        return getString(R.string.clock_format, seconds / 60, seconds % 60)
    }

    // ---- theme ------------------------------------------------------------

    private fun applyTheme() {
        theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.gameTopBar.setBackgroundColor(theme.background)
        binding.tvGameTitle.setTextColor(theme.statusText)
        binding.tvOpponent.setTextColor(theme.accentText)
        binding.tvConnection.setTextColor(theme.timeLow)
        binding.tvGameStatus.setTextColor(theme.statusText)
        binding.btnGameBack.imageTintList = ColorStateList.valueOf(theme.statusText)

        // The ask panel, the result and the «Ещё» panel are rounded panels in the theme's
        // colours, not dialogs.
        val density = resources.displayMetrics.density
        binding.askOverlay.background = panel(density)
        binding.resultOverlay.background = panel(density)
        binding.moreOverlay.background = panel(density)
        binding.tvMoreTitle.setTextColor(theme.statusText)
        binding.tvReportTitle.setTextColor(theme.statusText)
        binding.btnMore.imageTintList = ColorStateList.valueOf(theme.statusText)

        // Hierarchy in the bar: the rematch is the main action after the game, resign
        // is the risky one that stays visible, the block inside the panel is red too.
        ThemeSupport.stylePrimary(binding.btnRematch, theme)
        ThemeSupport.styleDanger(binding.btnResign, theme)
        ThemeSupport.styleDanger(binding.btnMoreBlock, theme)

        binding.boardView.theme = theme
    }

    /** A rounded panel in the colours of the current theme. */
    private fun panel(density: Float): GradientDrawable =
        ThemeSupport.rounded(theme, density, 20f, strokeDp = 1.5f)
}