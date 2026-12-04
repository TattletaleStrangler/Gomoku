package com.oldmermaidman.gomoku.ui

import com.oldmermaidman.gomoku.MainActivity
import com.oldmermaidman.gomoku.R
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The shell of the app: which root screen each bottom tab opens.
 *
 * The mapping is the one navigation rule the app has (the sample in
 * samples/…html): Game / Online / Profile, no stacking of roots, and the fourth
 * tab (Friends) deliberately absent until its backend exists.
 */
class RootTabsTest {

    @Test
    fun `every tab opens its root screen`() {
        assertEquals(MainActivity::class.java, RootTabs.target(R.id.tabGame))
        assertEquals(OnlineActivity::class.java, RootTabs.target(R.id.tabOnline))
        assertEquals(AccountActivity::class.java, RootTabs.target(R.id.tabProfile))
    }

    @Test
    fun `the bar shows the tabs in order`() {
        assertEquals(listOf(R.id.tabGame, R.id.tabOnline, R.id.tabProfile), RootTabs.tabs)
    }

    /**
     * A root screen wires every tab but itself: the current tab would restart the very
     * screen on display, so it is the only row without a listener.
     */
    @Test
    fun `the current tab is the only one left unwired`() {
        assertEquals(listOf(R.id.tabGame, R.id.tabProfile), RootTabs.others(R.id.tabOnline))
        assertEquals(listOf(R.id.tabOnline, R.id.tabProfile), RootTabs.others(R.id.tabGame))
        assertEquals(listOf(R.id.tabGame, R.id.tabOnline), RootTabs.others(R.id.tabProfile))
    }

    @Test(expected = IllegalStateException::class)
    fun `an unknown tab id is a programming error, not a silent no-op`() {
        RootTabs.target(-1)
    }
}