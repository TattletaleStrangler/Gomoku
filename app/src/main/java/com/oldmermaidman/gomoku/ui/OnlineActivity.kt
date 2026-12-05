package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.oldmermaidman.gomoku.GomokuApp
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityOnlineBinding
import com.oldmermaidman.gomoku.databinding.ViewListRowBinding
import com.oldmermaidman.gomoku.model.TimeControl
import com.oldmermaidman.gomoku.online.OnlineUi
import com.oldmermaidman.gomoku.online.OnlineViewModel
import com.oldmermaidman.gomoku.online.RoomForm
import com.oldmermaidman.gomoku.online.RoomSetup
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * The online hub (the sample in samples/gomoku-ui-sample.html): one main action, its
 * settings behind a collapsed «Filters» row, and three ways to play — each on its own
 * screen. The sections that used to live here (history, leaderboard, blocked players)
 * moved to the profile tab in 1.33.
 *
 * Creating and joining happen in their own forms (`OnlineCreateActivity`,
 * `OnlineJoinActivity`) and come back as results, so this screen keeps the only copy of
 * the waiting state, the errors and the polling loop. The waiting room is polled rather
 * than socket-driven: one request every two seconds is cheap, and the socket is handed
 * over to the game screen the moment the opponent appears.
 */
class OnlineActivity : AppCompatActivity() {

    companion object {
        fun intent(context: Context): Intent = Intent(context, OnlineActivity::class.java)
    }

    private lateinit var binding: ActivityOnlineBinding
    private val viewModel: OnlineViewModel by viewModels()
    private var theme: GomokuTheme = Themes.LIGHT

    /** The code of the waiting room, so copy/share have it without another render. */
    private var waitingCode: String? = null

    /** The form fills itself with the hub's current choice and answers with it. */
    private val createLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val setup = OnlineCreateActivity.resultFrom(result.data) ?: return@registerForActivityResult
        viewModel.createRoom(setup.rule, setup.timeControl, setup.color)
    }

    private val joinLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val join = OnlineJoinActivity.resultFrom(result.data) ?: return@registerForActivityResult
        viewModel.joinRoom(join.code, join.color)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The hub needs an account, and the profile is where the sign-in form lives:
        // without a session the tab lands there and this screen does not even inflate
        // (the same gate the main screen used for online play before 1.33).
        if (!(application as GomokuApp).net.tokens.hasSession()) {
            startActivity(AccountActivity.intent(this))
            finish()
            return
        }

        binding = ActivityOnlineBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()
        wireRows()

        // The settings come back the way they were left (FEATURES.md, favourite settings).
        viewModel.savedQuickSettings()?.let { saved ->
            if (saved.rule == "RENJU") binding.rbRenju.isChecked = true else binding.rbFreestyle.isChecked = true
            when (saved.timeControl) {
                "CLASSIC" -> binding.rbClassic.isChecked = true
                "RAPID" -> binding.rbRapid.isChecked = true
                "BLITZ" -> binding.rbBlitz.isChecked = true
                else -> binding.rbUntimed.isChecked = true
            }
            when (saved.color) {
                "WHITE" -> binding.rbColorWhite.isChecked = true
                "ANY" -> binding.rbColorAny.isChecked = true
                "BLACK" -> binding.rbColorBlack.isChecked = true
            }
        }
        updateFilterSummary()

        binding.btnOnlineBack.setOnClickListener { finish() }
        binding.btnOnlineAccount.setOnClickListener {
            startActivity(AccountActivity.intent(this))
        }

        // The main action uses whatever the collapsed row shows.
        binding.btnQuick.setOnClickListener {
            viewModel.quickMatch(selectedRule(), selectedTimeControl(), quickColor())
        }

        // The settings panel: collapsed by default, so the hub reads as a short list.
        binding.filterBar.setOnClickListener { toggleFilters() }
        binding.rgRule.setOnCheckedChangeListener { _, _ -> updateFilterSummary() }
        binding.rgColor.setOnCheckedChangeListener { _, _ -> updateFilterSummary() }
        binding.rgTime.setOnCheckedChangeListener { _, _ -> updateFilterSummary() }

        binding.btnCloseRoom.setOnClickListener { viewModel.leaveWaitingRoom() }

        // Passing the code on is a tap, not a retyping exercise.
        binding.btnCopyCode.setOnClickListener { CodeShare.copy(this, waitingCode.orEmpty()) }
        binding.btnShareCode.setOnClickListener { CodeShare.share(this, waitingCode.orEmpty()) }

        viewModel.state.observe(this) { render(it) }

        // Bottom tabs: this screen is the Online tab; the other two open their roots.
        // The hub is a root too, so it wires the bar like the game and profile screens.
        binding.tabs?.let { RootTabs.bind(this, it, R.id.tabOnline) }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onScreenStarted()
    }

    // ---- the three ways to play -------------------------------------------

    private fun wireRows() {
        binding.rowLobby?.let { row ->
            bindRow(row, R.drawable.ic_globe, R.string.online_lobby, R.string.online_lobby_sub) {
                startActivity(OnlineLobbyActivity.intent(this))
            }
        }
        binding.rowCreate?.let { row ->
            bindRow(row, R.drawable.ic_users, R.string.online_create_action, R.string.online_create_sub) {
                createLauncher.launch(OnlineCreateActivity.intent(this, currentSetup()))
            }
        }
        binding.rowJoin?.let { row ->
            bindRow(row, R.drawable.ic_code, R.string.online_join, R.string.online_join_sub) {
                joinLauncher.launch(OnlineJoinActivity.intent(this))
            }
        }
    }

    /** One of the three rows: icon, title, the second line of the sample, and the screen. */
    private fun bindRow(
        row: ViewListRowBinding,
        icon: Int,
        title: Int,
        sub: Int,
        open: () -> Unit,
    ) {
        row.rowIcon.setImageResource(icon)
        row.rowIcon.imageTintList = ColorStateList.valueOf(theme.statusText)
        row.rowTitle.setText(title)
        row.rowTitle.setTextColor(theme.statusText)
        row.rowSub.setText(sub)
        row.rowSub.setTextColor(ThemeSupport.dimmed(theme.statusText))
        row.rowSub.visibility = View.VISIBLE
        row.rowChevron.imageTintList = ColorStateList.valueOf(ThemeSupport.dimmed(theme.statusText))
        row.root.setOnClickListener { open() }
    }

    /** The hub's own settings, so the create form opens the way quick match is set. */
    private fun currentSetup(): RoomSetup? =
        RoomForm.setupFrom(selectedRule(), selectedTimeControl(), selectedColor())

    // ---- quick-match settings ---------------------------------------------

    private fun selectedRule(): String = if (binding.rbRenju.isChecked) "RENJU" else "FREESTYLE"

    private fun selectedTimeControl(): String = when (binding.rgTime.checkedRadioButtonId) {
        R.id.rbClassic -> "CLASSIC"
        R.id.rbRapid -> "RAPID"
        R.id.rbBlitz -> "BLITZ"
        else -> "UNTIMED"
    }

    /** The creator's colour: black by default, or ANY to let the joiner choose. */
    private fun selectedColor(): String = when (binding.rgColor.checkedRadioButtonId) {
        R.id.rbColorWhite -> "WHITE"
        R.id.rbColorAny -> "ANY"
        else -> "BLACK"
    }

    /** Quick play: ANY means "no preference", which the server keeps open for the opponent. */
    private fun quickColor(): String? = selectedColor().takeUnless { it == "ANY" }

    private fun toggleFilters() {
        val open = binding.filterPanel.isVisible
        binding.filterPanel.isVisible = !open
        binding.ivFilterArrow.rotation = if (open) 0f else 180f
        if (!open) binding.filterPanel.setBackgroundColor(theme.panelBackground)
        updateFilterSummary()
    }

    /** «Фристайл · Блиц 3 + 2 · Чёрные» — only what is actually chosen. */
    private fun updateFilterSummary() {
        val rule = getString(
            if (binding.rbRenju.isChecked) R.string.online_rule_renju else R.string.online_rule_freestyle
        )
        val time = getString(
            when (binding.rgTime.checkedRadioButtonId) {
                R.id.rbClassic -> R.string.online_time_classic
                R.id.rbRapid -> R.string.online_time_rapid
                R.id.rbBlitz -> R.string.online_time_blitz
                else -> R.string.online_time_untimed
            }
        )
        val color = getString(
            when (binding.rgColor.checkedRadioButtonId) {
                R.id.rbColorBlack -> R.string.filter_black
                R.id.rbColorWhite -> R.string.filter_white
                else -> R.string.filter_any
            }
        )
        binding.tvFilterSummary.text = listOf(rule, time, color).joinToString(" · ")
    }

    // ---- state -------------------------------------------------------------

    /** «Рендзю, Блиц 3 + 2»: the rule and the clock a waiting room is set up for. */
    private fun waitingSettings(rule: String, timeControl: String): String {
        val ruleRes = if (rule == "RENJU") R.string.online_rule_renju else R.string.online_rule_freestyle
        val timeRes = when (timeControl) {
            "CLASSIC" -> R.string.mode_classic
            "RAPID" -> R.string.mode_rapid
            "BLITZ" -> R.string.mode_blitz
            else -> R.string.mode_none
        }
        return getString(ruleRes) + ", " + getString(timeRes)
    }

    private fun render(ui: OnlineUi) {
        binding.tvOnlineNickname.text = ui.nickname

        val waiting = ui.waiting
        waitingCode = waiting?.code
        binding.groupWaiting.visibility = if (waiting != null) View.VISIBLE else View.GONE
        binding.groupHub.visibility = if (waiting == null) View.VISIBLE else View.GONE

        if (waiting != null) {
            binding.tvWaitingCode.text = waiting.code
            // A room by code waits for a friend and shows the code to pass on; a ranked
            // room waits for whoever comes first, and a code there would only confuse.
            val settings = waitingSettings(waiting.rule, waiting.timeControl)
            binding.tvWaitingTitle.text = if (waiting.ranked) {
                getString(R.string.online_waiting_ranked, settings)
            } else {
                getString(R.string.online_waiting_friend, waiting.code, settings)
            }
            binding.tvWaitingCode.visibility = if (waiting.ranked) View.GONE else View.VISIBLE
            binding.copyShareRow.visibility = if (waiting.ranked) View.GONE else View.VISIBLE
            // A friend's room says what to do with the code; a ranked room has no code to
            // pass on, so the line stays out of it.
            binding.tvWaitingHint.visibility = if (waiting.ranked) View.GONE else View.VISIBLE
        }

        val busy = ui.busy
        binding.btnQuick.isEnabled = !busy && ui.signedIn
        binding.rowsPlay.visibility = if (ui.signedIn) View.VISIBLE else View.GONE
        binding.btnCloseRoom.isEnabled = !busy

        // The error line doubles as the "sign in first" hint; the account icon above is
        // the way there.
        val error = ui.error ?: if (ui.signedIn) null else getString(R.string.online_signed_out)
        binding.tvOnlineError.text = error
        binding.tvOnlineError.visibility = if (error == null) View.GONE else View.VISIBLE

        ui.openGame?.let { game ->
            startActivity(OnlineGameActivity.intent(this, game.gameId))
            viewModel.consumeOpenGame()
        }
    }

    private fun applyTheme() {
        theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.onlineTopBar.setBackgroundColor(theme.background)
        binding.tvOnlineTitle.setTextColor(theme.statusText)
        binding.tvOnlineNickname.setTextColor(theme.accentText)
        binding.tvOnlineError.setTextColor(theme.timeLow)
        binding.tvWaitingCode.setTextColor(theme.accentText)
        binding.tvFilterTitle.setTextColor(theme.accentText)
        binding.tvFilterSummary.setTextColor(theme.statusText)

        binding.filterPanel.setBackgroundColor(theme.panelBackground)

        // The time control as cards (UI_REVIEW §3.5): the name above, its numbers as
        // the hint — built from TimeControl so the label and the played clock cannot
        // drift apart, exactly like in the settings.
        binding.rbUntimed.text = ThemeSupport.timeChoice(this, TimeControl.NONE, theme)
        binding.rbClassic.text = ThemeSupport.timeChoice(this, TimeControl.CLASSIC, theme)
        binding.rbRapid.text = ThemeSupport.timeChoice(this, TimeControl.RAPID, theme)
        binding.rbBlitz.text = ThemeSupport.timeChoice(this, TimeControl.BLITZ, theme)

        // The one main action of the screen: accent fill, like in the sample.
        ThemeSupport.stylePrimary(binding.btnQuick, theme)

        val tint = ColorStateList.valueOf(theme.statusText)
        binding.btnOnlineBack.imageTintList = tint
        binding.btnOnlineAccount.imageTintList = tint
        binding.ivFilterArrow.imageTintList = ColorStateList.valueOf(theme.accent)
        binding.tabs?.let { RootTabs.apply(it, R.id.tabOnline, theme) }
    }
}