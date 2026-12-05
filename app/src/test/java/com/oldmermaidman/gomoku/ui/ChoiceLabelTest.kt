package com.oldmermaidman.gomoku.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The two-line radio label (UI_REVIEW R3): the title and the hint stay ONE text so
 * the choice keeps a single tap target and one TalkBack announcement.
 */
class ChoiceLabelTest {

    @Test
    fun `a hint joins the title on a second line`() {
        assertEquals("Классика\n30 мин + 30 с", ChoiceLabel.text("Классика", "30 мин + 30 с"))
    }

    @Test
    fun `without a hint the label stays one line`() {
        assertEquals("Классика", ChoiceLabel.text("Классика", null))
        assertEquals("Классика", ChoiceLabel.text("Классика", ""))
    }

    /** The span helper paints from this offset; it must be the start of the hint. */
    @Test
    fun `the hint starts right after the line break`() {
        assertEquals(9, ChoiceLabel.hintStart("Классика", "30+30"))
        assertNull(ChoiceLabel.hintStart("Классика", null))
        assertNull(ChoiceLabel.hintStart("Классика", ""))
    }
}
