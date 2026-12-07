package com.oldmermaidman.gomoku.ui

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.TextView
import androidx.annotation.ColorInt
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ItemOnlineHistoryBinding
import com.oldmermaidman.gomoku.online.OnlineHistoryRowUi
import com.oldmermaidman.gomoku.online.OnlineOutcome
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Paints one [OnlineHistoryRowUi] into the shared row layout (the approved mockup B
 * «Шпунт» of history.html): a card whose coloured **spine** is the outcome — the
 * result word sits at the corner of the head line, so a «Поражение» is no longer
 * wider than a «Ничья» and cannot shift anything. Rule, clock and rating delta are
 * chips with a hairline outline; the move count hugs the edge, the day of the game
 * the bottom-right corner.
 *
 * The history list and the replay header both call it, so the two read the same way
 * (the owner's item 7).
 */
fun bindHistoryRow(binding: ItemOnlineHistoryBinding, row: OnlineHistoryRowUi, theme: GomokuTheme) {
    val context = binding.root.context
    val d = context.resources.displayMetrics.density
    val outcomeColor = when (row.outcome) {
        OnlineOutcome.YOU_WIN -> theme.win
        OnlineOutcome.YOU_LOSE -> theme.loss
        OnlineOutcome.DRAW -> theme.draw
        OnlineOutcome.NONE -> ThemeSupport.dimmed(theme.statusText)
    }
    val soft = ThemeSupport.dimmed(theme.statusText)
    val faint = ThemeSupport.dimmed(theme.statusText, FAINT_ALPHA)

    // The card the spine and chips sit on; the ripple stays in the XML foreground.
    binding.root.background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = CARD_CORNER_DP * d
        setColor(theme.panelBackground)
    }

    binding.vHistorySpine.background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = SPINE_CORNER_DP * d
        setColor(outcomeColor)
    }

    binding.tvHistoryResult.text = context.getString(row.resultRes)
    binding.tvHistoryResult.setTextColor(outcomeColor)

    val opponent = if (row.opponentDeleted) {
        context.getString(R.string.blocks_deleted)
    } else {
        row.opponentName
    }
    binding.tvHistoryTitle.text =
        listOfNotNull(opponent.takeIf { it.isNotBlank() }, row.opponentRating?.toString())
            .joinToString(" · ")
    binding.tvHistoryTitle.setTextColor(theme.statusText)

    chip(binding.tvHistoryRule, context.getString(row.ruleRes), theme, ink = soft)
    chip(binding.tvHistoryTime, context.getString(row.timeRes), theme, ink = soft)
    val delta = row.ratingDelta
    if (delta == null) {
        // Casual game: the chip is dashed and says so in the old line's words.
        chip(binding.tvHistoryDelta, context.getString(R.string.history_no_rating), theme,
            ink = soft, dashed = true)
    } else {
        val sign = if (delta >= 0) "+" else "−"
        chip(
            binding.tvHistoryDelta,
            sign + context.getString(R.string.stats_value, abs(delta)),
            theme,
            ink = if (delta >= 0) theme.win else theme.loss,
        )
    }

    binding.tvHistoryMoves.text = context.getString(R.string.history_moves, row.moveCount)
    binding.tvHistoryMoves.setTextColor(faint)

    val day = formatDay(row.finishedAt)
    binding.tvHistoryDate.visibility = if (day == null) View.GONE else View.VISIBLE
    binding.tvHistoryDate.text = day
    binding.tvHistoryDate.setTextColor(faint)
}

/**
 * A fact chip: a pill outlined in the theme's quiet line; a rating chip passes an
 * outcome colour and gets its outline from the same ink. A dashed outline marks
 * «no rating» — absence looks the same here as in the empty stats bar.
 */
private fun chip(
    field: TextView,
    label: String,
    theme: GomokuTheme,
    @ColorInt ink: Int,
    dashed: Boolean = false,
) {
    val d = field.resources.displayMetrics.density
    field.text = label
    field.setTextColor(ink)
    val line = if (ink == theme.win || ink == theme.loss) {
        ThemeSupport.dimmed(ink, CHIP_INK_STROKE)
    } else {
        ThemeSupport.dimmed(theme.statusText, CHIP_LINE)
    }
    field.background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = PILL_CORNER_DP * d
        val stroke = (d).roundToInt().coerceAtLeast(1)
        if (dashed) setStroke(stroke, line, CHIP_DASH_DP * d, CHIP_DASH_DP * d) else setStroke(stroke, line)
    }
}

private const val CARD_CORNER_DP = 12f
private const val SPINE_CORNER_DP = 2f
private const val PILL_CORNER_DP = 999f
private const val CHIP_LINE = 90
private const val CHIP_INK_STROKE = 160
private const val CHIP_DASH_DP = 4f
private const val FAINT_ALPHA = 150

/**
 * The day the game finished, in the locale's short date format — not a hard-coded
 * one (UI_REVIEW §9.2). An unreadable or absent instant simply shows no date.
 */
private fun formatDay(instant: String?): String? = runCatching {
    if (instant == null) return null
    DateFormat.getDateInstance(DateFormat.SHORT).format(Date.from(Instant.parse(instant)))
}.getOrNull()
