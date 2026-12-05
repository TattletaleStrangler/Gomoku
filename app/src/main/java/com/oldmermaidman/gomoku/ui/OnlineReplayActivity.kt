package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityOnlineReplayBinding
import com.oldmermaidman.gomoku.model.Coordinates
import com.oldmermaidman.gomoku.online.OnlineReplayUi
import com.oldmermaidman.gomoku.online.OnlineReplayViewModel
import com.oldmermaidman.gomoku.online.buildHistoryRow
import com.oldmermaidman.gomoku.online.opponentNickname
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * Steps through a finished online game (FEATURES.md, B2): the same board as the live
 * screen, with a seek bar over the recorded moves. Read-only — there is nothing to
 * roll back online, unlike the offline history.
 */
class OnlineReplayActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_GAME_ID = "game_id"

        fun intent(context: Context, gameId: String): Intent =
            Intent(context, OnlineReplayActivity::class.java).putExtra(EXTRA_GAME_ID, gameId)
    }

    private lateinit var binding: ActivityOnlineReplayBinding
    private val viewModel: OnlineReplayViewModel by viewModels {
        OnlineReplayViewModel.Factory(
            application,
            intent.getStringExtra(EXTRA_GAME_ID).orEmpty(),
        )
    }
    private var theme: GomokuTheme = Themes.LIGHT
    private var current: OnlineReplayUi = OnlineReplayUi()

    /** Asks before blocking: the button is one tap away from a finished game. */
    private fun confirmBlock() {
        val snapshot = current.snapshot ?: return
        val nickname = opponentNickname(snapshot, current.you)
        val text = if (nickname.isBlank()) {
            getString(R.string.block_confirm_text_generic)
        } else {
            getString(R.string.block_confirm_text, nickname)
        }
        val dialog = AlertDialog.Builder(ThemeSupport.dialogContext(this, theme))
            .setTitle(R.string.block_confirm_title)
            .setMessage(text)
            .setPositiveButton(R.string.yes) { _, _ -> viewModel.blockOpponent() }
            .setNegativeButton(R.string.cancel, null)
            .show()
        ThemeSupport.styleDialog(dialog, theme)
    }

    /** Wire values and labels of the report reasons (FEATURES.md). */
    private val reportReasons = listOf(
        "NICKNAME" to R.string.report_reason_nickname,
        "STALLING" to R.string.report_reason_stalling,
        "CHEATING" to R.string.report_reason_cheating,
        "OTHER" to R.string.report_reason_other,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnlineReplayBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()

        binding.btnReplayBack.setOnClickListener { finish() }
        binding.btnBlock.setOnClickListener { confirmBlock() }
        binding.btnReport.setOnClickListener { askReportReason() }
        binding.seekMove.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                renderPosition(progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit

            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        viewModel.state.observe(this) { render(it) }
        viewModel.message.observe(this) { text ->
            if (text == null) return@observe
            viewModel.consumeMessage()
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.load()
    }

    private fun render(ui: OnlineReplayUi) {
        current = ui
        if (ui.snapshot == null) {
            binding.tvReplayMove.text = ui.error ?: getString(R.string.online_lobby_loading)
            binding.replayResultBar.visibility = View.GONE
            binding.seekMove.isEnabled = false
            return
        }
        binding.replayResultBar.visibility = View.VISIBLE
        binding.seekMove.isEnabled = true
        binding.seekMove.max = ui.moves.size
        binding.seekMove.progress = ui.moves.size
        renderPosition(ui.moves.size)
        // The same row the history list draws, so the two read identically.
        val row = buildHistoryRow(ui.snapshot)
        bindHistoryRow(binding.replayResultRow, row, theme)
        // The board is a replay of one game; naming it is what a screen reader needs.
        binding.replayBoard.contentDescription = getString(
            R.string.online_replay_vs,
            if (row.opponentDeleted) getString(R.string.blocks_deleted) else row.opponentName,
        )
    }

    /**
     * A short list of reasons, with no free text: it is enough to act on and cannot say
     * more than the reporter meant (FEATURES.md). The replay screen is not the game, so a
     * dialog is allowed here — the game screen itself still has none.
     */
    private fun askReportReason() {
        val labels = reportReasons.map { getString(it.second) }.toTypedArray()
        val dialog = AlertDialog.Builder(ThemeSupport.dialogContext(this, theme))
            .setTitle(R.string.online_report_title)
            .setItems(labels) { _, which -> viewModel.report(reportReasons[which].first) }
            .show()
        ThemeSupport.styleDialog(dialog, theme)
    }

    /** Shows the position after [count] moves; zero is the empty board. */
    private fun renderPosition(count: Int) {
        val board = current.board ?: return
        binding.replayBoard.game = board.positionAfter(count)
        binding.replayBoard.invalidate()

        val moves = current.moves
        binding.tvReplayMove.text = if (count <= 0 || count > moves.size) {
            getString(R.string.history_empty)
        } else {
            val move = moves[count - 1]
            getString(
                R.string.history_selected,
                count,
                Coordinates.label(move.x, move.y),
                getString(if (move.color == "BLACK") R.string.side_black else R.string.side_white),
            )
        }
    }

    private fun applyTheme() {
        theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.replayTopBar.setBackgroundColor(theme.background)
        binding.tvReplayTitle.setTextColor(theme.statusText)
        binding.tvReplayMove.setTextColor(theme.statusText)
        binding.btnReplayBack.imageTintList = ColorStateList.valueOf(theme.statusText)

        binding.replayBoard.theme = theme
        binding.replayBoard.showMoveNumbers = AppSettings(this).showMoveNumbers
    }
}