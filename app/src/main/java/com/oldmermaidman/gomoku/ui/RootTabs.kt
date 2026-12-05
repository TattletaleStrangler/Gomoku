package com.oldmermaidman.gomoku.ui

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.oldmermaidman.gomoku.MainActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ViewTabbarBinding

/**
 * The bottom tabs shared by the root screens (the sample in samples/…html).
 *
 * Tabs replace the icon row that used to carry the whole navigation: every main
 * section is labelled with a word and sits under the thumb. A tab press reuses the
 * target root ([FLAG_ACTIVITY_CLEAR_TOP] + [FLAG_ACTIVITY_SINGLE_TOP]): everything
 * stacked above it is closed, so hopping between tabs never duplicates a screen and
 * the back button still walks the history the player actually made.
 *
 * A fourth tab (Friends) is deliberately not here: it needs the friends backend and
 * would ship as a dead end. When it arrives, it is one branch in [target], one button
 * in `view_tabbar.xml` and one entry in [tabs].
 */
object RootTabs {

    /** The tab layouts in the order they appear in the bar. */
    val tabs: List<Int> = listOf(R.id.tabGame, R.id.tabOnline, R.id.tabProfile)

    /**
     * The tabs a screen has to wire: every tab except the one it is. The current tab is
     * left alone — tapping it would restart the very screen that is on display.
     */
    fun others(current: Int): List<Int> = tabs.filter { it != current }

    /**
     * Wires every tab but [current] to open its root. Called from every root screen, so
     * the bar never goes dead: the call is the one rule a new root has to follow, and
     * `AndroidWiringTest` fails when a root screen forgets it.
     */
    fun bind(activity: Activity, binding: ViewTabbarBinding, current: Int) {
        val rows = rows(binding)
        for (id in others(current)) {
            rows[id]?.setOnClickListener { open(activity, id) }
        }
    }

    /** Which root screen a tab opens. The only navigation rule of the app's shell. */
    fun target(tabId: Int): Class<out Activity> = when (tabId) {
        R.id.tabGame -> MainActivity::class.java
        R.id.tabOnline -> OnlineActivity::class.java
        R.id.tabProfile -> AccountActivity::class.java
        else -> error("unknown tab $tabId")
    }

    /** Opens the root a tab stands for, closing whatever the player had stacked above it. */
    fun open(activity: Activity, tabId: Int) {
        activity.startActivity(
            Intent(activity, target(tabId)).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        )
    }

    /**
     * Paints the bar for [current]: that tab takes the accent, the others take the
     * dimmed text colour, and the hairline follows the theme. Called from every root
     * screen's theming pass, so a theme switch repaints the bar at once.
     */
    fun apply(binding: ViewTabbarBinding, current: Int, theme: GomokuTheme) {
        binding.tabbarRoot.setBackgroundColor(theme.panelBackground)
        binding.tabDivider.setBackgroundColor(
            Color.argb(70, Color.red(theme.boardLine), Color.green(theme.boardLine), Color.blue(theme.boardLine))
        )

        val views = rows(binding)
        for ((id, row) in views) {
            val active = id == current
            // The active tab takes accentText, not the raw accent: the bar sits on the
            // panel, where the mid-tone accent read 3,34:1 — worse than the dimmed
            // inactive label, an inversion UI_REVIEW §6.2 calls out.
            val tint = if (active) theme.accentText else ThemeSupport.dimmed(theme.statusText)
            tintTree(row, tint, active)
        }
    }

    /** The three tab rows of [binding], by tab id; the one map both [bind] and [apply] use. */
    private fun rows(binding: ViewTabbarBinding): Map<Int, LinearLayout> = mapOf(
        R.id.tabGame to binding.tabGame,
        R.id.tabOnline to binding.tabOnline,
        R.id.tabProfile to binding.tabProfile,
    )

    /** Icon and label of one tab: colour, and a bolder label, mark the active one. */
    private fun tintTree(row: LinearLayout, color: Int, active: Boolean) {
        for (i in 0 until row.childCount) {
            when (val child = row.getChildAt(i)) {
                is ImageView -> child.imageTintList = ColorStateList.valueOf(color)
                is TextView -> {
                    child.setTextColor(color)
                    child.paint.isFakeBoldText = active
                    child.invalidate()
                }
            }
        }
    }
}