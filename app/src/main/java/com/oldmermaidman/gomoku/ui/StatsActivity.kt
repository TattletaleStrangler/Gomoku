package com.oldmermaidman.gomoku.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isNotEmpty
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityStatsBinding
import com.oldmermaidman.gomoku.model.ScoreBoard
import com.oldmermaidman.gomoku.prefs.AppSettings
import kotlin.math.roundToInt

/**
 * The statistics screen (the owner's item 3): a page of its own, opened by a button
 * from the settings.
 *
 * The approved redesign (stats.html, option B «Доска»): every difficulty level is a
 * quiet panel, and its score is a row drawn like the board itself — wins, losses and
 * draws as segments of one track, divided into cells the size of board squares, so
 * the proportion reads before the numbers are even looked at. The numbers sit under
 * the bar in the words the rest of the app already uses (Победы / Поражения / Ничьи),
 * never inflected — no plural rules to break in eleven locales. A level with no games
 * shows a dashed, empty track instead of inventing zero-width segments.
 *
 * The easy level is listed although the game does not offer it yet: its block is the
 * dashed one until the level arrives ([AppSettings.LEVEL_EASY] reserves its slot).
 */
class StatsActivity : AppCompatActivity() {

    companion object {
        /** Carried back to the settings screen as true when the statistics were cleared. */
        const val EXTRA_RESET = "stats_reset"

        fun intent(context: Context): Intent = Intent(context, StatsActivity::class.java)

        // Sizes of the approved mockup (stats.html, option B).
        private const val PANEL_RADIUS_DP = 14f
        private const val BAR_RADIUS_DP = 5f
        private const val BAR_HEIGHT_DP = 22
        private const val BAR_MINI_HEIGHT_DP = 14
        private const val CELL_DP = 22
        private const val CELL_MINI_DP = 13
        private const val SEG_GAP_DP = 2
        private const val NAME_SP = 15f
        private const val TOTAL_SP = 17f
        private const val HEAD_LABEL_SP = 12f
        private const val LEGEND_LABEL_SP = 11f
        private const val LEGEND_VALUE_SP = 12f
        private const val SUMMARY_LABEL_SP = 14f
        private const val SUMMARY_VALUE_SP = 20f

        /** Grid line over the bar: dark theme carves with black, light themes with ink. */
        private const val GRID_ALPHA_DARK = 48
        private const val GRID_ALPHA_LIGHT = 40
        private const val TRACK_ALPHA = 15
        private const val DASH_ALPHA = 70
        private const val FADED_ALPHA = 115
    }

    private lateinit var binding: ActivityStatsBinding
    private lateinit var settings: AppSettings
    private var theme: GomokuTheme = Themes.LIGHT

    private val density get() = resources.displayMetrics.density
    private val serifBold get() = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    private val soft get() = ThemeSupport.dimmed(theme.statusText)
    private val faded get() = ThemeSupport.dimmed(theme.statusText, FADED_ALPHA)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStatsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        settings = AppSettings(this)

        applyTheme()
        binding.btnStatsBack.setOnClickListener { finish() }
        binding.btnResetStats.setOnClickListener { confirmReset() }

        // After the theme: tintHierarchy paints every text it walks past, and the
        // coloured bars and cells of the panels keep their own colours.
        render()
    }

    // ---- the panels -------------------------------------------------------

    private fun render() {
        val data = StatsTable.of(settings.loadScores())
        binding.statsList.removeAllViews()

        for (level in data.levels) {
            binding.statsList.addView(levelPanel(level), marginTop(dp(12)))
        }
        binding.statsList.addView(summary(data), marginTop(dp(18)))
        styleResetButton()
    }

    /** One level: name and total, the board-row of its games, then the numbers. */
    private fun levelPanel(level: LevelStats): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeSupport.rounded(
                theme, density, PANEL_RADIUS_DP, fill = theme.panelBackground,
            )
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        panel.addView(header(level))
        panel.addView(barRow(level, BAR_HEIGHT_DP, CELL_DP), barParams(BAR_HEIGHT_DP, 9))
        if (level.total > 0) panel.addView(legend(level))
        return panel
    }

    private fun header(level: LevelStats): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val empty = level.total == 0
        row.addView(TextView(this).apply {
            text = getString(level.nameRes)
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (empty) faded else theme.statusText)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (empty) {
            // The dashed bar below says it too, but the sentence is the accessible one.
            row.addView(TextView(this).apply {
                text = getString(R.string.stats_no_games)
                isSingleLine = true
                setTextSize(TypedValue.COMPLEX_UNIT_SP, HEAD_LABEL_SP)
                setTextColor(faded)
            })
        } else {
            row.addView(TextView(this).apply {
                text = getString(R.string.stats_level_total)
                isSingleLine = true
                setTextSize(TypedValue.COMPLEX_UNIT_SP, HEAD_LABEL_SP)
                setTextColor(soft)
                setMarginEnd(dp(6))
            })
            row.addView(number(level.total, TOTAL_SP, serifBold, theme.statusText, bold = false))
        }
        return row
    }

    /**
     * The board-row itself: one track, segments weighted by the games they count,
     * and a grid of [cellDp]-wide lines over it so the row reads as board cells.
     * A level with no games is a dashed outline — emptiness stated, not drawn.
     */
    private fun barRow(level: LevelStats, heightDp: Int, cellDp: Int): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipToOutline = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = if (level.total == 0) {
                GradientDrawable().apply {
                    cornerRadius = dp(BAR_RADIUS_DP)
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), ThemeSupport.dimmed(theme.statusText, DASH_ALPHA), dp(4f), dp(4f))
                }
            } else {
                ThemeSupport.rounded(
                    theme, density, BAR_RADIUS_DP,
                    fill = ThemeSupport.dimmed(theme.statusText, TRACK_ALPHA),
                )
            }
            if (level.total > 0) foreground = gridTile(cellDp)
        }
        segment(bar, level.wins, theme.win)
        segment(bar, level.losses, theme.loss)
        segment(bar, level.draws, theme.draw)
        return bar
    }

    private fun barParams(heightDp: Int, topDp: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp),
    ).apply { topMargin = dp(topDp) }

    /** A coloured part of the bar; zero-weight games add nothing, not even a gap. */
    private fun segment(bar: LinearLayout, games: Int, @ColorInt color: Int) {
        if (games <= 0) return
        if (bar.isNotEmpty()) {
            bar.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(SEG_GAP_DP), ViewGroup.LayoutParams.MATCH_PARENT)
            })
        }
        bar.addView(View(this).apply {
            setBackgroundColor(color)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, games.toFloat())
        })
    }

    /** Vertical hairlines every [cellDp] dp, like the lines between board cells. */
    private fun gridTile(cellDp: Int): Drawable {
        val cellPx = dp(cellDp.toFloat()).roundToInt().coerceAtLeast(2)
        val line = if (theme.isDark) {
            Color.argb(GRID_ALPHA_DARK, 0, 0, 0)
        } else {
            ThemeSupport.dimmed(theme.statusText, GRID_ALPHA_LIGHT)
        }
        val bitmap = createBitmap(cellPx, 1, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.drawRect((cellPx - 1).toFloat(), 0f, cellPx.toFloat(), 1f, Paint().apply { color = line })
        // The public tiling API: a BitmapDrawable repeating along X. TileDrawable,
        // the neat alternative, is @hide in the SDK.
        return bitmap.toDrawable(resources).apply {
            isFilterBitmap = false
            setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.CLAMP)
        }
    }

    /** «Победы 14   Поражения 8   Ничьи 2» — words uninflected, numbers tabular. */
    private fun legend(level: LevelStats): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        legendItem(row, R.string.stats_wins, level.wins, theme.win)
        legendItem(row, R.string.stats_losses, level.losses, theme.loss)
        legendItem(row, R.string.stats_draws, level.draws, theme.draw)
        row.setPadding(0, dp(8), 0, 0)
        return row
    }

    private fun legendItem(row: LinearLayout, @StringRes labelRes: Int, value: Int, @ColorInt color: Int) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = if (row.isNotEmpty()) dp(14) else 0 }
        }
        item.addView(TextView(this).apply {
            text = getString(labelRes)
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, LEGEND_LABEL_SP)
            setTextColor(soft)
        })
        item.addView(number(value, LEGEND_VALUE_SP, Typeface.DEFAULT_BOLD, color, marginStart = dp(5)))
        row.addView(item)
    }

    /** All levels as one row: what the sum of the panels looks like. */
    private fun summary(data: StatsData): View {
        val all = data.levels.fold(LevelStats(R.string.stats_wins, 0, 0, 0)) { acc, l ->
            LevelStats(acc.nameRes, acc.wins + l.wins, acc.losses + l.losses, acc.draws + l.draws)
        }
        val block = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.BOTTOM
        }
        cap.addView(TextView(this).apply {
            text = getString(R.string.stats_total_games)
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, SUMMARY_LABEL_SP)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(theme.statusText)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        cap.addView(number(all.total, SUMMARY_VALUE_SP, serifBold, theme.statusText, bold = false))
        block.addView(cap)
        block.addView(barRow(all, BAR_MINI_HEIGHT_DP, CELL_MINI_DP), barParams(BAR_MINI_HEIGHT_DP, 7))
        return block
    }

    /** A tnum number; the columns must not shuffle between 9 and 10. */
    private fun number(
        value: Int,
        sizeSp: Float,
        face: Typeface,
        @ColorInt color: Int,
        bold: Boolean = false,
        marginStart: Int = 0,
    ): TextView = TextView(this).apply {
        text = getString(R.string.stats_value, value)
        isSingleLine = true
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        if (bold) setTypeface(face, Typeface.BOLD) else typeface = face
        fontFeatureSettings = "tnum"
        setTextColor(color)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { this.marginStart = marginStart }
    }

    private fun View.setMarginEnd(px: Int) {
        (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.marginEnd = px
            layoutParams = it
        }
    }

    // ---- reset ------------------------------------------------------------

    /** The ghost of the mockup: accent words on the page, no third face in the screen. */
    private fun styleResetButton() {
        binding.btnResetStats.apply {
            isAllCaps = false
            minimumHeight = dp(48)
            elevation = 0f
            stateListAnimator = null
            setTextColor(theme.accentText)
            val outValue = TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)) {
                setBackgroundResource(outValue.resourceId)
            } else {
                background = null
            }
        }
    }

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

    // ---- plumbing ----------------------------------------------------------

    private fun applyTheme() {
        theme = Themes.byId(settings.theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.statsTopBar.setBackgroundColor(theme.background)
        binding.tvStatsTitle.setTextColor(theme.statusText)
        binding.tvStatsSubtitle.setTextColor(soft)
        binding.tvStatsNote.setTextColor(soft)
        binding.btnStatsBack.imageTintList = android.content.res.ColorStateList.valueOf(theme.statusText)
    }

    private fun marginTop(px: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = px }

    private fun dp(value: Int): Int = (value * density + 0.5f).toInt()
    private fun dp(value: Float): Float = value * density
}
