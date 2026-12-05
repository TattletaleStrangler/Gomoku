package com.oldmermaidman.gomoku

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.oldmermaidman.gomoku.databinding.ActivityMainBinding
import com.oldmermaidman.gomoku.model.SoundVolume
import com.oldmermaidman.gomoku.net.ApiException
import com.oldmermaidman.gomoku.prefs.OnlineStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.oldmermaidman.gomoku.ui.AccountActivity
import com.oldmermaidman.gomoku.ui.GomokuTheme
import com.oldmermaidman.gomoku.ui.HistoryActivity
import com.oldmermaidman.gomoku.ui.OnlineActivity
import com.oldmermaidman.gomoku.ui.OnlineGameActivity
import com.oldmermaidman.gomoku.ui.RootTabs
import com.oldmermaidman.gomoku.ui.SettingsActivity
import com.oldmermaidman.gomoku.ui.SoundPlayer
import com.oldmermaidman.gomoku.ui.ThemeSupport
import com.oldmermaidman.gomoku.ui.Themes

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: GomokuViewModel by viewModels()

    private val soundPlayer = SoundPlayer()

    /** History length seen on the previous state; used to detect a new stone. */
    private var lastHistorySize = -1

    /** True while the player's clock is in its last seconds. */
    private var clockLow = false

    private val settingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode != RESULT_OK || data == null) return@registerForActivityResult

        SettingsActivity.valuesFrom(data)?.let { viewModel.applySettings(it) }
        if (data.getBooleanExtra(SettingsActivity.EXTRA_STATS_RESET, false)) {
            viewModel.reloadStats()
        }
    }

    /**
     * The history screen only browses; the game is rolled back when the player
     * continues from a move, which comes back as the number of moves to keep.
     */
    private val historyLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode != RESULT_OK || data == null) return@registerForActivityResult

        val keep = data.getIntExtra(HistoryActivity.EXTRA_ROLLBACK_TO, -1)
        if (keep >= 0) viewModel.rollbackTo(keep)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ThemeSupport.applySystemBarInsets(binding.root)

        // A game that is still running is opened straight away: the screens offer no way
        // back into it on purpose, so a restart must not strand the player here.
        reopenRunningGame()

        binding.boardView.onCellTapped = { x, y -> viewModel.onBoardTapped(x, y) }
        binding.btnNew.setOnClickListener { viewModel.startNewGame() }
        binding.btnUndo.setOnClickListener { viewModel.undo() }
        binding.btnResign.setOnClickListener { viewModel.resign() }
        binding.btnTheme.setOnClickListener { viewModel.cycleTheme() }
        // The profile is reachable from the main window too: the nickname line and
        // the bottom tab both open the profile screen (sign-in form when signed out).
        binding.tvNickname.setOnClickListener { startActivity(AccountActivity.intent(this)) }
        binding.btnHistory.setOnClickListener {
            historyLauncher.launch(HistoryActivity.intent(this, viewModel.game))
        }
        binding.btnSettings.setOnClickListener {
            settingsLauncher.launch(SettingsActivity.intent(this))
        }
        // Bottom tabs: this screen is the Game tab; the other two open their roots.
        binding.tabs?.let { RootTabs.bind(this, it, R.id.tabGame) }

        viewModel.uiState.observe(this) { state ->
            val theme = Themes.byId(viewModel.currentSettings.theme)
            applyTheme(theme)

            binding.boardView.game = state.game
            binding.boardView.theme = theme
            binding.boardView.showMoveNumbers = viewModel.currentSettings.showMoveNumbers
            binding.boardView.winningLine = state.game.winningLine
            binding.boardView.invalidate()

            binding.tvStatus.text = state.status
            binding.tvDifficulty.text = state.difficultyLabel

            // The board is one view; its state is what a screen reader gets. The
            // virtual cells of BoardView's accessibility helper add the stones on top
            // (UI_REVIEW §7.2), but even without them the row must not be silent.
            binding.boardView.contentDescription = state.status

            // Two players have nobody to resign to: the line says so in words,
            // because a dead button alone reads as a bug (UI_REVIEW B4).
            binding.tvHotseatNote.visibility =
                if (state.game.hotseat) View.VISIBLE else View.GONE

            // A game lost on time cannot be taken back (see GomokuViewModel.undo).
            binding.btnUndo.isEnabled = !state.thinking && state.game.history.isNotEmpty() &&
                !state.game.timeLoss
            // Two people on one device have nobody to resign to: the button stays
            // visible but dead, as the owner asked.
            binding.btnResign.isEnabled =
                !state.thinking && !state.game.gameOver && !state.game.hotseat

            // Click for every stone that appears, the computer's included. The
            // first state after launch is skipped, so a restored game stays silent.
            val historySize = state.game.history.size
            if (lastHistorySize in 0 until historySize) playMoveSound()
            lastHistorySize = historySize
        }

        // The clock ticks on its own, so it has its own observer: a new state is
        // published only when something about the game actually changes.
        viewModel.clockUi.observe(this) { clock ->
            clockLow = clock.low
            binding.tvClock.visibility = if (clock.timed) View.VISIBLE else View.GONE
            binding.tvClock.text = if (clock.timed) formatClock(clock.remainingMs) else null
            styleClock()
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onScreenStarted()
        // Signing in or out on the account screen changes only the session, so the
        // name in the header is refreshed here, on every return to the game.
        updateNickname()
    }

    /** The signed-in name next to the profile icon; hidden while nobody is signed in. */
    private fun updateNickname() {
        val nickname = (application as GomokuApp).net.tokens.session()?.nickname
        binding.tvNickname.text = nickname
        binding.tvNickname.visibility = if (nickname.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    /**
     * Opens the game the player is in the middle of, if there is one. The server decides
     * whether it is still running: a waiting room leads to the online screen, an active
     * game straight to the board, and anything finished is forgotten.
     */
    private fun reopenRunningGame() {
        val app = application as GomokuApp
        if (!app.net.tokens.hasSession()) return
        val store = OnlineStateStore(this)
        val id = store.gameId ?: return
        lifecycleScope.launch {
            val game = try {
                withContext(Dispatchers.IO) { app.net.api.game(id) }
            } catch (e: ApiException) {
                store.clear()
                return@launch
            }
            when (game.status) {
                "ACTIVE" -> startActivity(OnlineGameActivity.intent(this@MainActivity, game.gameId))
                "WAITING" -> startActivity(OnlineActivity.intent(this@MainActivity))
                else -> store.clear()
            }
        }
    }
    override fun onStop() {
        // Time spent off screen is not thinking time: the clock freezes, and what is
        // left of it is stored with the game.
        viewModel.onScreenStopped()
        super.onStop()
    }

    override fun onDestroy() {
        soundPlayer.release()
        super.onDestroy()
    }

    private fun playMoveSound() {
        val settings = viewModel.currentSettings
        if (!settings.soundEnabled) return
        soundPlayer.play(SoundVolume.percentOf(settings.soundVolumeStep))
    }

    /**
     * The player's clock the way a chess clock shows it: mm:ss, rounded up, so a
     * second is still on the display while any part of it is left.
     */
    private fun formatClock(remainingMs: Long): String {
        val seconds = (remainingMs + 999) / 1000
        return getString(R.string.clock_format, seconds / 60, seconds % 60)
    }

    /** Accent colour normally (readable as text now), warning colour in the last seconds. */
    private fun styleClock() {
        val theme = Themes.byId(viewModel.currentSettings.theme)
        binding.tvClock.setTextColor(if (clockLow) theme.timeLow else theme.accentText)
    }

    /**
     * Applies one of the three themes to the main screen (TZ §6.2). Called on each
     * state change, so switching the theme is immediate and needs no recreation.
     */
    private fun applyTheme(theme: GomokuTheme) {
        ThemeSupport.applyWindow(this, binding.root, theme)

        binding.tvTitle.setTextColor(theme.statusText)
        binding.tvStatus.setTextColor(theme.statusText)
        binding.tvDifficulty.setTextColor(theme.accentText)
        binding.tvHotseatNote.setTextColor(ThemeSupport.dimmed(theme.statusText))

        val tint = ColorStateList.valueOf(theme.statusText)
        binding.btnHistory.imageTintList = tint
        binding.btnTheme.imageTintList = tint
        binding.btnSettings.imageTintList = tint
        // The name is a label, not a control: it takes the accent so it reads as
        // "who is playing" rather than as another heading.
        binding.tvNickname.setTextColor(theme.accentText)
        binding.tabs?.let { RootTabs.apply(it, R.id.tabGame, theme) }

        styleButtons(theme)
    }

    private fun styleButtons(theme: GomokuTheme) {
        // The sample's hierarchy: one main action (accent), the two risky ones plain.
        ThemeSupport.stylePrimary(binding.btnNew, theme)
        ThemeSupport.styleButton(binding.btnUndo, theme)
        ThemeSupport.styleDanger(binding.btnResign, theme)
    }
}
