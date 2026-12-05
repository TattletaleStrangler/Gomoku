package com.oldmermaidman.gomoku.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityStatsBinding
import com.oldmermaidman.gomoku.model.ScoreBoard
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * The statistics screen (the owner's item 3): a page of its own, opened by a button
 * from the settings.
 *
 * Every difficulty level gets its own table with a visible grid: the cell naming the
 * result is coloured the way the result already reads elsewhere in the app — green for
 * wins, red for losses, grey for draws (the same theme colours as the history badges).
 * Each block ends with the games of that level, and the screen ends with the games of
 * all levels together.
 *
 * The easy level is listed although the game does not offer it yet: its block simply
 * stays at zero until the level arrives ([AppSettings.LEVEL_EASY] reserves its slot).
 */
class StatsActivity : AppCompatActivity() {

    companion object {
        /** Carried back to the settings screen as true when the statistics were cleared. */
        const val EXTRA_RESET = "stats_reset"

        fun intent(context: Context): Intent = Intent(context, StatsActivity::class.java)

        /**
         * How far the grid lines sit below the body text: a solid #9E9E9E was
         * 2,57:1 on light and 2,36:1 on warm — under the 3:1 a UI line needs
         * (UI_REVIEW §4). A dimmed statusText is the theme's own grey instead.
         */
        private const val GRID_ALPHA = 120

        private const val CELL_TEXT_SP = 15f
        private const val TITLE_TEXT_SP = 16f
        private const val CELL_PAD_H_DP = 14
        private const val CELL_PAD_V_DP = 10
        private const val TITLE_TOP_MARGIN_DP = 16
        private const val TOTAL_TOP_MARGIN_DP = 20
    }

    private lateinit var binding: ActivityStatsBinding
    private lateinit var settings: AppSettings
    private var theme: GomokuTheme = Themes.LIGHT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStatsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        settings = AppSettings(this)

        applyTheme()
        binding.btnStatsBack.setOnClickListener { finish() }
        binding.btnResetStats.setOnClickListener { confirmReset() }

        // After the theme: tintHierarchy paints every text it walks past, and the
        // coloured cells must keep their own colours.
        render()
    }

    // ---- table ------------------------------------------------------------

    private fun render() {
        val data = StatsTable.of(settings.loadScores())
        binding.statsList.removeAllViews()

        for (level in data.levels) {
            val title = getString(R.string.stats_level_title, getString(level.nameRes))
            binding.statsList.addView(sectionTitle(title))
            binding.statsList.addView(
                table(
                    resultRow(R.string.stats_wins, level.wins, theme.win),
                    resultRow(R.string.stats_losses, level.losses, theme.loss),
                    resultRow(R.string.stats_draws, level.draws, theme.draw),
                    totalRow(R.string.stats_level_total, level.total),
                )
            )
        }

        val allGames = table(totalRow(R.string.stats_total_games, data.totalGames))
        binding.statsList.addView(allGames)
        (allGames.layoutParams as LinearLayout.LayoutParams).topMargin = dp(TOTAL_TOP_MARGIN_DP)
    }

    private fun resultRow(@StringRes labelRes: Int, value: Int, @ColorInt fill: Int): LinearLayout =
        row(getString(labelRes), getString(R.string.stats_value, value), fill, bold = false)

    private fun totalRow(@StringRes labelRes: Int, value: Int): LinearLayout =
        row(getString(labelRes), getString(R.string.stats_value, value), fill = null, bold = true)

    private fun row(label: String, value: String, @ColorInt fill: Int?, bold: Boolean): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(cell(label, fill, bold))
            addView(cell(value, null, bold))
        }

    /** One cell of the grid: centred text, its own border, colour behind the label. */
    private fun cell(text: String, @ColorInt fill: Int?, bold: Boolean): TextView =
        TextView(this).apply {
            this.text = text
            isSingleLine = true
            gravity = Gravity.CENTER
            textSize = CELL_TEXT_SP
            // Tabular digits: the columns must not shuffle between 9 and 10.
            fontFeatureSettings = "tnum"
            setPadding(dp(CELL_PAD_H_DP), dp(CELL_PAD_V_DP), dp(CELL_PAD_H_DP), dp(CELL_PAD_V_DP))
            setTextColor(if (fill == null) theme.statusText else badgeTextColor(fill))
            if (bold) setTypeface(null, Typeface.BOLD)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                setColor(fill ?: Color.TRANSPARENT)
                setStroke(dp(1), ThemeSupport.dimmed(theme.statusText, GRID_ALPHA))
            }
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
        }

    /** «Нормальный уровень:» above the level's table. */
    private fun sectionTitle(text: String): TextView =
        TextView(this).apply {
            this.text = text
            isSingleLine = true
            textSize = TITLE_TEXT_SP
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.statusText)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(TITLE_TOP_MARGIN_DP) }
        }

    private fun table(vararg rows: LinearLayout): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            rows.forEach { addView(it) }
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    // ---- reset ------------------------------------------------------------

    private fun confirmReset() {
        // A dialog in the theme the screen already wears (UI_REVIEW §8.5).
        val dialog = AlertDialog.Builder(ThemeSupport.dialogContext(this, theme))
            .setTitle(R.string.reset_stats_title)
            .setMessage(R.string.reset_stats_message)
            .setPositiveButton(R.string.reset) { _, _ ->
                settings.saveScores(ScoreBoard(AppSettings.LEVEL_COUNT))
                // The settings screen passes this on to the main screen, which reloads
                // its own copy of the statistics (GomokuViewModel.reloadStats).
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_RESET, true))
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        ThemeSupport.styleDialog(dialog, theme)
    }

    private fun applyTheme() {
        theme = Themes.byId(settings.theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.statsTopBar.setBackgroundColor(theme.background)
        binding.tvStatsTitle.setTextColor(theme.statusText)
        val dimmed = ThemeSupport.dimmed(theme.statusText)
        binding.tvStatsSubtitle.setTextColor(dimmed)
        binding.tvStatsNote.setTextColor(dimmed)
        binding.btnStatsBack.imageTintList = ColorStateList.valueOf(theme.statusText)
    }
}