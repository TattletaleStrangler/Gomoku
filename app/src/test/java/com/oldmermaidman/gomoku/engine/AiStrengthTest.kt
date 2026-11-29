package com.oldmermaidman.gomoku.engine

import com.oldmermaidman.gomoku.prefs.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The strength of each difficulty (the owner's easy level, variant 1: cap the depth).
 *
 * The numbers are the contract with the settings screen and with `BuiltInAITest`:
 * changing them changes how the game feels, so they are pinned here.
 */
class AiStrengthTest {

    @Test
    fun theEasyLevelIsCappedByDepth() {
        assertEquals("easy must stop after three plies", 3, AiStrength.EASY.maxDepth)
        // A budget of its own, but only as a safety net: the depth cap stops the
        // search first, on any device.
        assertSame(AiStrength.EASY, AiStrength.forLevel(AppSettings.LEVEL_EASY))
    }

    @Test
    fun theOtherLevelsKeepTheOldBehaviour() {
        assertEquals(99, AiStrength.NORMAL.maxDepth)
        assertEquals(1_500L, AiStrength.NORMAL.timeLimitMs)
        assertEquals(99, AiStrength.STRONG.maxDepth)
        assertEquals(3_000L, AiStrength.STRONG.timeLimitMs)
    }

    @Test
    fun everyStoredLevelMapsToItsOwnStrength() {
        assertSame(AiStrength.NORMAL, AiStrength.forLevel(AppSettings.LEVEL_NORMAL))
        assertSame(AiStrength.STRONG, AiStrength.forLevel(AppSettings.LEVEL_STRONG))
        assertSame(AiStrength.EASY, AiStrength.forLevel(AppSettings.LEVEL_EASY))
        // An unknown value (a level added later without touching this file) must not
        // fall back to the easy one.
        assertSame(AiStrength.NORMAL, AiStrength.forLevel(-1))
    }
}