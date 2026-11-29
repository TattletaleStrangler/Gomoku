package com.oldmermaidman.gomoku.online

import com.oldmermaidman.gomoku.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The filters of the open-games screen: what they send to the server and what the
 * collapsed bar shows (the owner's item 12 — only the chosen filters are visible).
 */
class LobbyFiltersTest {

    @Test
    fun nothingChosenMeansNoParametersAndNoLabels() {
        val filters = LobbyFilters()

        assertTrue(filters.isEmpty)
        assertTrue(filters.params().isEmpty())
        assertTrue(filters.labels().isEmpty())
    }

    @Test
    fun everyChosenFilterBecomesAParameterAndALabel() {
        val filters = LobbyFilters(rule = "RENJU", timeControl = "BLITZ", color = "BLACK")

        assertFalse(filters.isEmpty)
        assertEquals(
            mapOf("rule" to "RENJU", "timeControl" to "BLITZ", "color" to "BLACK"),
            filters.params(),
        )
        assertEquals(
            listOf(R.string.online_rule_renju, R.string.online_time_blitz, R.string.filter_black),
            filters.labels(),
        )
    }

    @Test
    fun aFilterLeftAtAllIsNeitherSentNorShown() {
        val filters = LobbyFilters(color = "WHITE")

        assertEquals(mapOf("color" to "WHITE"), filters.params())
        assertEquals(listOf(R.string.filter_white), filters.labels())
    }

    @Test
    fun theColourOfARoomIsTheColourOfItsCreator() {
        // ANY is a real value — the room where the joiner still picks — and the bar
        // shows it short, unlike the long label of the join form.
        assertEquals(R.string.filter_open, LobbyFilters.colorLabel("ANY"))
        assertEquals(R.string.filter_black, LobbyFilters.colorLabel("BLACK"))
        assertEquals(R.string.filter_white, LobbyFilters.colorLabel("WHITE"))
        assertEquals(R.string.filter_all, LobbyFilters.colorLabel("SOMETHING_ELSE"))
    }
}