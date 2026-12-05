package com.oldmermaidman.gomoku

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The palette guard for UI_REVIEW P1: the accent may be a fill, but text on the
 * light and warm themes needs the darkened `accentText`, and a filled button or a
 * segment must keep its label at 4,5:1. These are the exact numbers the review
 * measured on the device (the dot was 1,70:1, the accent-as-text 3,20:1); the test
 * is the cheap half of the check — the emulator probe covers what is actually
 * painted.
 *
 * The colours are read from the source of `GomokuTheme.kt` rather than from the
 * `Themes` object: on the JVM `android.graphics.Color` is a stub that answers 0 to
 * everything, so only the hex literals in the file are trustworthy here.
 */
class ThemeContrastTest {

    private val source: String = listOf(
        File("src/main/java/com/oldmermaidman/gomoku/ui/GomokuTheme.kt"),
        File("app/src/main/java/com/oldmermaidman/gomoku/ui/GomokuTheme.kt"),
    ).firstOrNull { it.isFile }!!.readText()

    private class Palette(
        val name: String,
        val background: Int,
        val accent: Int,
        val accentText: Int,
        val statusText: Int,
        val panelBackground: Int,
        val loss: Int,
        val isDark: Boolean,
    ) {
        /** ThemeSupport.onAccent, restated so the test does not load Android classes. */
        val onAccent: Int = if (isDark) 0xFF0E2233.toInt() else 0xFFFFFFFF.toInt()
    }

    private val themes: List<Palette> =
        Regex("""val (LIGHT|DARK|WARM) = GomokuTheme\(([\s\S]*?)\n    \)""")
            .findAll(source)
            .map { match ->
                val block = match.groupValues[2]
                fun color(key: String): Int {
                    val hex = Regex("""$key = "#([0-9A-Fa-f]{6})"""").find(block)
                        ?: error("no $key in ${match.groupValues[1]}")
                    return 0xFF000000.toInt() or hex.groupValues[1].toInt(16)
                }
                Palette(
                    name = match.groupValues[1],
                    background = color("background"),
                    accent = color("accent"),
                    accentText = color("accentText"),
                    statusText = color("statusText"),
                    panelBackground = color("panelBackground"),
                    loss = color("loss"),
                    isDark = Regex("isDark = (\\w+)").find(block)!!.groupValues[1].toBoolean(),
                )
            }
            .toList()

    private fun themeSupport(): String = listOf(
        File("src/main/java/com/oldmermaidman/gomoku/ui/ThemeSupport.kt"),
        File("app/src/main/java/com/oldmermaidman/gomoku/ui/ThemeSupport.kt"),
    ).firstOrNull { it.isFile }!!.readText()

    /** WCAG 2.x relative luminance from sRGB channels. */
    private fun luminance(color: Int): Double {
        fun channel(raw: Int): Double {
            val c = (raw and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(color ushr 16) +
            0.7152 * channel(color ushr 8) +
            0.0722 * channel(color)
    }

    private fun contrast(first: Int, second: Int): Double {
        val bright = luminance(first)
        val dark = luminance(second)
        val (hi, low) = if (bright >= dark) bright to dark else dark to bright
        return (hi + 0.05) / (low + 0.05)
    }

    /** The selected radio row fills with the accent at ThemeSupport's row alpha. */
    private fun over(foreground: Int, background: Int, alpha: Int): Int {
        val a = alpha / 255.0
        fun blend(shift: Int): Int =
            ((foreground ushr shift) and 0xFF).let { (a * it + (1 - a) * ((background ushr shift) and 0xFF)).toInt() }
        return -0x1000000 or (blend(16) shl 16) or (blend(8) shl 8) or blend(0)
    }

    private fun assertAll(minimum: Double, message: (Palette, Double) -> String, ratio: (Palette) -> Double) {
        for (palette in themes) {
            val value = ratio(palette)
            assertTrue("${palette.name}: ${message(palette, value)}", value >= minimum)
        }
    }

    @Test
    fun `accentText carries readable text on the background and the panel`() {
        assertAll(4.5, { p, c -> "accentText on background is $c" }) {
            contrast(it.accentText, it.background)
        }
        assertAll(4.5, { p, c -> "accentText on the panel is $c" }) {
            contrast(it.accentText, it.panelBackground)
        }
    }

    @Test
    fun `a filled button keeps its label at text contrast`() {
        assertAll(4.5, { _, c -> "label on the primary fill is $c" }) {
            contrast(it.onAccent, it.accentText)
        }
    }

    @Test
    fun `the accent works as UI — the radio dot, the switch, the slider`() {
        assertAll(3.0, { _, c -> "accent on background is $c" }) {
            contrast(it.accent, it.background)
        }
        assertAll(3.0, { _, c -> "accent on the panel is $c" }) {
            contrast(it.accent, it.panelBackground)
        }
    }

    /**
     * The dot also sits on the tinted fill of the selected row — the worst surface
     * it is ever shown on. The darkened accent is the checked dot colour precisely
     * so that this pair passes 3:1. The row alpha is read from `ThemeSupport`, the
     * same way the danger tint below is.
     */
    @Test
    fun `the checked dot stays visible on the selected row fill`() {
        val rowAlpha = Regex("ROW_TINT_ALPHA = (\\d+)").find(themeSupport())!!.groupValues[1].toInt()
        assertAll(3.0, { _, c -> "accentText on the selected-row fill is $c" }) {
            contrast(it.accentText, over(it.accent, it.background, rowAlpha))
        }
    }

    @Test
    fun `danger labels and status text clear the normal-text bar`() {
        // The danger face is a solid blend of the loss colour into the panel at this
        // ratio; read from the source so the test follows the palette, not the reverse.
        val ratio = Regex("theme\\.panelBackground, theme\\.loss, (0\\.\\d+)f\\)")
            .find(themeSupport())!!.groupValues[1].toFloat()
        val alpha = (ratio * 255).toInt()
        assertAll(4.5, { _, c -> "loss on the danger fill is $c" }) {
            contrast(it.loss, over(it.loss, it.panelBackground, alpha))
        }
        assertAll(4.5, { _, c -> "status text on background is $c" }) {
            contrast(it.statusText, it.background)
        }
    }
}
