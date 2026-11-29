package com.oldmermaidman.gomoku.online

import androidx.annotation.StringRes
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.ui.ruleName
import com.oldmermaidman.gomoku.ui.timeName

/**
 * What the lobby screen filters by (the owner's item 12): the rule, the time control
 * and the colour the **creator** took — that is the order of play the joiner faces.
 * `null` means "no filter": the parameter is left out of the request entirely.
 *
 * Plain data, so the query it produces is covered by a JVM test; the labels it reports
 * are what the collapsed bar shows, and only the chosen ones.
 */
data class LobbyFilters(
    val rule: String? = null,
    val timeControl: String? = null,
    val color: String? = null,
) {

    /** Nothing chosen: the collapsed bar shows its title and nothing else. */
    val isEmpty: Boolean
        get() = rule == null && timeControl == null && color == null

    /** The query the server understands; an absent filter sends no parameter. */
    fun params(): Map<String, String> = buildMap {
        rule?.let { put("rule", it) }
        timeControl?.let { put("timeControl", it) }
        color?.let { put("color", it) }
    }

    /** The labels of the chosen filters in reading order — the collapsed bar's text. */
    @StringRes
    fun labels(): List<Int> = listOfNotNull(
        rule?.let { ruleName(it) },
        timeControl?.let { timeName(it) },
        color?.let { colorLabel(it) },
    )

    companion object {

        /**
         * Short labels for the colour of the bar: the long ones of the join form
         * ("Чёрными (первый ход)") would not fit there. `ANY` means the creator left
         * the colour open — the joiner still picks it.
         */
        fun colorLabel(color: String): Int = when (color) {
            "BLACK" -> R.string.filter_black
            "WHITE" -> R.string.filter_white
            "ANY" -> R.string.filter_open
            else -> R.string.filter_all
        }
    }
}