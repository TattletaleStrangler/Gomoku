package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ItemOnlineHistoryBinding
import com.oldmermaidman.gomoku.online.OnlineHistoryRowUi
import com.oldmermaidman.gomoku.online.OnlineOutcome
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import kotlin.math.abs
import kotlin.math.pow

/**
 * Paints one [OnlineHistoryRowUi] into the shared row layout (FEATURES.md, B2): the
 * result as a rounded badge, then two lines — who and how strong above, the facts of
 * the game and its date below (UI_REVIEW §9.3/§9.4: the date was missing entirely,
 * and six facts in one line wrapped as they pleased). The history list and the replay
 * header both call it, so the two read the same way (the owner's item 7).
 */
fun bindHistoryRow(binding: ItemOnlineHistoryBinding, row: OnlineHistoryRowUi, theme: GomokuTheme) {
    val badge = when (row.outcome) {
        OnlineOutcome.YOU_WIN -> theme.win
        OnlineOutcome.YOU_LOSE -> theme.loss
        else -> theme.draw
    }
    val context = binding.root.context
    binding.tvHistoryResult.text = context.getString(row.resultRes)
    binding.tvHistoryResult.setTextColor(badgeTextColor(badge))
    binding.tvHistoryResult.background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = BADGE_CORNER_DP * context.resources.displayMetrics.density
        setColor(badge)
    }

    val opponent = if (row.opponentDeleted) {
        context.getString(R.string.blocks_deleted)
    } else {
        row.opponentName
    }
    binding.tvHistoryTitle.text =
        listOfNotNull(opponent.takeIf { it.isNotBlank() }, row.opponentRating?.toString())
            .joinToString(" · ")
    binding.tvHistoryTitle.setTextColor(theme.statusText)

    binding.tvHistoryDetails.text = historyDetails(context, row)
    binding.tvHistoryDetails.setTextColor(ThemeSupport.dimmed(theme.statusText))
}

/** The badge corner radius, in dp; the panel shape the game already uses. */
private const val BADGE_CORNER_DP = 8f

/** «Рендзю · Блиц 3 + 2 · рейтинг +12 · ходов: 10 · 05.12.2026» — the second line. */
private fun historyDetails(context: Context, row: OnlineHistoryRowUi): String {
    val delta = row.ratingDelta?.let {
        context.getString(R.string.online_rating_delta, if (it >= 0) "+" else "−", abs(it))
    } ?: context.getString(R.string.history_no_rating)
    return listOfNotNull(
        context.getString(row.ruleRes),
        context.getString(row.timeRes),
        delta,
        context.getString(R.string.history_moves, row.moveCount),
        formatDay(row.finishedAt),
    ).joinToString(" · ")
}

/**
 * The day the game finished, in the locale's short date format — not a hard-coded
 * one (UI_REVIEW §9.2). An unreadable or absent instant simply shows no date.
 */
private fun formatDay(instant: String?): String? = runCatching {
    DateFormat.getDateInstance(DateFormat.SHORT)
        .format(Date.from(Instant.parse(instant)))
}.getOrNull()

/**
 * Black or white type for a badge of [background]. The themes use both a dark green and
 * a light one, so fixed white type would vanish on half of them; the choice follows the
 * relative luminance, where the two contrasts are equal at about 0.18.
 *
 * Shared with the statistics screen, whose result cells are coloured the same way.
 */
fun badgeTextColor(background: Int): Int {
    val r = linearChannel((background shr 16) and 0xFF)
    val g = linearChannel((background shr 8) and 0xFF)
    val b = linearChannel(background and 0xFF)
    val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
    return if (luminance > CONTRAST_PIVOT) OPAQUE_BLACK else OPAQUE_WHITE
}

private const val CONTRAST_PIVOT = 0.18
private const val OPAQUE_BLACK = -0x1000000
private const val OPAQUE_WHITE = -0x1

/** One sRGB channel (0..255) as a linear-light value, the way WCAG defines luminance. */
private fun linearChannel(channel: Int): Double {
    val c = channel / 255.0
    return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}
