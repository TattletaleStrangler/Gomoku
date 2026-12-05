package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityOnlineLobbyBinding
import com.oldmermaidman.gomoku.databinding.ItemLobbyGameBinding
import com.oldmermaidman.gomoku.model.TimeControl
import com.oldmermaidman.gomoku.online.LobbyFilters
import com.oldmermaidman.gomoku.online.LobbyRow
import com.oldmermaidman.gomoku.online.LobbyUi
import com.oldmermaidman.gomoku.online.OnlineLobbyViewModel
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * The open-games screen with its filter slider (the owner's item 12).
 *
 * The bar under the title is the slider: collapsed it carries the title and **only the
 * filters that were chosen** ("Рендзю · Блиц 3 + 2 · Чёрные"); a tap slides the panel
 * down over the top of the list, where the filters are set, and «Apply» slides it back
 * and searches. The panel holds the radios of the last applied filters, so closing it
 * without applying changes nothing — the search only ever sees what was applied.
 *
 * Rows are plain views rather than a RecyclerView, as on the room screen: the server
 * caps the list at fifty and one player can only ever hold one room. Each row is
 * structured (the sample in samples/…html): avatar + «nick · rating», the settings as
 * badges, and the join action spelled out — the old one-line text hid both the meaning
 * and the place to tap.
 */
class OnlineLobbyActivity : AppCompatActivity() {

    companion object {
        fun intent(context: Context): Intent = Intent(context, OnlineLobbyActivity::class.java)

        /** How far the panel drops in and out of sight, in dp. */
        private const val SLIDE_DP = 12

        private const val ANIMATION_MS = 180L
    }

    private lateinit var binding: ActivityOnlineLobbyBinding
    private val viewModel: OnlineLobbyViewModel by viewModels()
    private var theme: GomokuTheme = Themes.LIGHT

    /** Whether the panel is open; the filters in force live in the view model. */
    private var panelOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnlineLobbyBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()

        binding.btnLobbyBack.setOnClickListener { finish() }
        binding.btnLobbyRefresh.setOnClickListener { viewModel.refresh() }
        binding.filterBar.setOnClickListener { if (panelOpen) collapse() else expand() }
        binding.btnApplyFilters.setOnClickListener {
            viewModel.applyFilters(chosenFilters())
            collapse()
        }

        viewModel.state.observe(this) { render(it) }
    }

    // ---- the slider -------------------------------------------------------

    /** Opens the panel showing the filters that are in force right now. */
    private fun expand() {
        showFilters(viewModel.state.value?.filters ?: LobbyFilters())
        panelOpen = true
        binding.filterPanel.animate().cancel()
        binding.filterPanel.visibility = View.VISIBLE
        binding.filterPanel.alpha = 0f
        binding.filterPanel.translationY = -slideDistance()
        binding.filterPanel.animate()
            .alpha(1f).translationY(0f)
            .setDuration(ANIMATION_MS)
            .start()
        binding.ivFilterArrow.animate().rotation(180f).setDuration(ANIMATION_MS).start()
        // The panel sits at the top of the scroll content: bring it into view instead of
        // the rows the player was reading.
        binding.lobbyScroll.scrollTo(0, 0)
    }

    /** Slides the panel away; the radios keep their state for the next opening. */
    private fun collapse() {
        panelOpen = false
        binding.filterPanel.animate().cancel()
        binding.ivFilterArrow.animate().rotation(0f).setDuration(ANIMATION_MS).start()
        binding.filterPanel.animate()
            .alpha(0f).translationY(-slideDistance())
            .setDuration(ANIMATION_MS)
            .withEndAction { if (!panelOpen) binding.filterPanel.visibility = View.GONE }
            .start()
    }

    private fun slideDistance(): Float = SLIDE_DP * resources.displayMetrics.density

    /** What the radios hold right now — applied only when «Apply» is pressed. */
    private fun chosenFilters() = LobbyFilters(
        rule = when (binding.rgFilterRule.checkedRadioButtonId) {
            R.id.rbFilterFreestyle -> "FREESTYLE"
            R.id.rbFilterRenju -> "RENJU"
            else -> null
        },
        timeControl = when (binding.rgFilterTime.checkedRadioButtonId) {
            R.id.rbFilterUntimed -> "UNTIMED"
            R.id.rbFilterClassic -> "CLASSIC"
            R.id.rbFilterRapid -> "RAPID"
            R.id.rbFilterBlitz -> "BLITZ"
            else -> null
        },
        color = when (binding.rgFilterColor.checkedRadioButtonId) {
            R.id.rbFilterColorBlack -> "BLACK"
            R.id.rbFilterColorWhite -> "WHITE"
            R.id.rbFilterColorOpen -> "ANY"
            else -> null
        },
    )

    /** Puts the radios back to the applied filters, so reopening shows what is in force. */
    private fun showFilters(filters: LobbyFilters) {
        binding.rgFilterRule.check(
            when (filters.rule) {
                "FREESTYLE" -> R.id.rbFilterFreestyle
                "RENJU" -> R.id.rbFilterRenju
                else -> R.id.rbFilterRuleAll
            }
        )
        binding.rgFilterTime.check(
            when (filters.timeControl) {
                "UNTIMED" -> R.id.rbFilterUntimed
                "CLASSIC" -> R.id.rbFilterClassic
                "RAPID" -> R.id.rbFilterRapid
                "BLITZ" -> R.id.rbFilterBlitz
                else -> R.id.rbFilterTimeAll
            }
        )
        binding.rgFilterColor.check(
            when (filters.color) {
                "BLACK" -> R.id.rbFilterColorBlack
                "WHITE" -> R.id.rbFilterColorWhite
                "ANY" -> R.id.rbFilterColorOpen
                else -> R.id.rbFilterColorAll
            }
        )
    }

    // ---- rendering --------------------------------------------------------

    private fun render(ui: LobbyUi) {
        // The collapsed bar: only the chosen filters, never the ones left at "all".
        binding.tvFilterSummary.text =
            ui.filters.labels().joinToString(" · ") { getString(it) }

        renderRows(ui)
        binding.btnLobbyRefresh.isEnabled = !ui.loading

        ui.joinedGameId?.let { gameId ->
            startActivity(OnlineGameActivity.intent(this, gameId))
            viewModel.consumeJoined()
        }
    }

    private fun renderRows(ui: LobbyUi) {
        binding.lobbyList.removeAllViews()

        val error = ui.error
        val message = when {
            ui.loading && ui.rows.isEmpty() -> getString(R.string.online_lobby_loading)
            error != null -> error
            ui.rows.isEmpty() -> getString(R.string.online_lobby_empty)
            else -> null
        }
        binding.tvLobbyEmpty.text = message
        binding.tvLobbyEmpty.visibility = if (message == null) View.GONE else View.VISIBLE
        binding.tvLobbyEmpty.setTextColor(if (error != null) theme.timeLow else theme.statusText)

        for (dto in ui.rows) {
            // The shape comes from the pure model, the labels from this screen.
            val row = LobbyRow.from(dto)
            val item = ItemLobbyGameBinding.inflate(layoutInflater, binding.lobbyList, false)
            item.rowTitle.text = row.title()
            item.rowAvatar.text = row.avatar()
            item.badgeRule.text = getString(ruleName(row.rule))
            item.badgeTime.text = getString(timeName(row.timeControl))
            item.badgeColor.text = getString(colorName(row.creatorColor))
            styleRow(item)
            item.root.setOnClickListener { viewModel.join(dto) }
            binding.lobbyList.addView(item.root)
        }
    }

    /**
     * Colours one row for the current theme: the avatar and the badges sit on a tint
     * of the accent, the action is a small accent pill. The labels take
     * [GomokuTheme.accentText], not the raw accent: accent on its own 14 % tint read
     * 2,87:1, and the «Войти» outline at alpha 140 was barely a line (UI_REVIEW §4).
     * Painted per row because the rows are inflated fresh on every render, like
     * everywhere else in the app.
     */
    private fun styleRow(item: ItemLobbyGameBinding) {
        val d = resources.displayMetrics.density
        val tint = ThemeSupport.dimmed(theme.accent, 36)

        item.rowAvatar.background = ThemeSupport.rounded(theme, d, 20f, fill = tint)
        item.rowAvatar.setTextColor(theme.accentText)
        item.rowTitle.setTextColor(theme.statusText)

        listOf(item.badgeRule, item.badgeTime, item.badgeColor).forEach { badge ->
            badge.background = ThemeSupport.rounded(theme, d, 11f, fill = tint)
            badge.setTextColor(theme.accentText)
        }

        item.rowAction.background = ThemeSupport.rounded(
            theme,
            d,
            16f,
            strokeDp = 1f,
            strokeColor = theme.accent,
        )
        item.rowAction.setTextColor(theme.accentText)
    }

    private fun applyTheme() {
        theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.lobbyTopBar.setBackgroundColor(theme.background)
        binding.tvLobbyScreenTitle.setTextColor(theme.statusText)
        binding.tvFilterTitle.setTextColor(theme.accentText)
        binding.tvFilterSummary.setTextColor(theme.statusText)
        binding.ivFilterArrow.imageTintList = ColorStateList.valueOf(theme.accent)
        binding.filterPanel.background = ThemeSupport.rounded(theme, resources.displayMetrics.density, 8f)

        // The filter time options become the same two-line cards as everywhere else
        // (UI_REVIEW §3.5); «Все» keeps its single line — there is nothing to hint.
        binding.rbFilterUntimed.text = ThemeSupport.timeChoice(this, TimeControl.NONE, theme)
        binding.rbFilterClassic.text = ThemeSupport.timeChoice(this, TimeControl.CLASSIC, theme)
        binding.rbFilterRapid.text = ThemeSupport.timeChoice(this, TimeControl.RAPID, theme)
        binding.rbFilterBlitz.text = ThemeSupport.timeChoice(this, TimeControl.BLITZ, theme)
    }
}