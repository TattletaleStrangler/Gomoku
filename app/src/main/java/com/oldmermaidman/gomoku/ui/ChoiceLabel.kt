package com.oldmermaidman.gomoku.ui

/**
 * A two-line radio label — title above, hint below — as plain text (UI_REVIEW §3.2).
 *
 * The label stays ONE text on ONE `RadioButton`, so the choice keeps a single tap
 * target and a single TalkBack announcement; a second `TextView` under the radio
 * would split both. `ThemeSupport.choiceText` paints the hint span from the result.
 *
 * Pure Kotlin (no Android types), so the pairing rule is covered by a JVM test.
 */
object ChoiceLabel {

    /** The hint is read at this fraction of the title size (14 sp → about 11,5 sp). */
    const val HINT_SIZE_RATIO: Float = 0.82f

    /** The offset of the hint inside the joined text; null when there is no hint. */
    fun hintStart(title: String, hint: String?): Int? =
        if (hint.isNullOrEmpty()) null else title.length + 1

    /** «Классика\n30 мин + 30 с»; a title without a hint stays a single line. */
    fun text(title: String, hint: String?): String =
        if (hint.isNullOrEmpty()) title else "$title\n$hint"
}
