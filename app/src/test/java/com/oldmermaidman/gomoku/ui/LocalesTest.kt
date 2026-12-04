package com.oldmermaidman.gomoku.ui

import com.oldmermaidman.gomoku.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The language of the device decides which language the app starts in, so the mapping
 * is worth testing: it is the one part of the picker that has no screen to look at.
 */
class LocalesTest {

    @Test
    fun `a device language the app ships is used as is`() {
        assertEquals("ru", Locales.match("ru-RU"))
        assertEquals("ru", Locales.match("ru"))
        assertEquals("uk", Locales.match("uk-UA"))
        assertEquals("be", Locales.match("be-BY"))
        assertEquals("kk", Locales.match("kk-KZ"))
        assertEquals("en", Locales.match("en-GB"))
        assertEquals("es", Locales.match("es-419"))
        assertEquals("de", Locales.match("de-AT"))
        assertEquals("fi", Locales.match("fi-FI"))
        assertEquals("hi", Locales.match("hi-IN"))
        assertEquals("ja", Locales.match("ja-JP"))
    }

    @Test
    fun `a script or a region does not change the language`() {
        assertEquals("zh", Locales.match("zh-Hans-CN"))
        assertEquals("zh", Locales.match("zh-Hant-TW"))
        assertEquals("ru", Locales.match("RU-ru"))
        assertEquals("uk", Locales.match("uk_UA"))
    }

    @Test
    fun `anything else falls back to the default resources`() {
        assertEquals(Locales.FALLBACK, Locales.match("fr-FR"))
        assertEquals(Locales.FALLBACK, Locales.match("pt"))
        assertEquals(Locales.FALLBACK, Locales.match(""))
        assertEquals(Locales.FALLBACK, Locales.match(null))
        assertTrue(Locales.SUPPORTED.contains(Locales.FALLBACK))
    }

    /**
     * Every shipped tag has its own name resource, and the mapping is exact. The previous
     * version only asked for a non-zero id, which any tag passes: the `else` branch hands
     * back `language_en`, so a tag without a name looked fine.
     */
    @Test
    fun `every shipped language has its own name`() {
        val expected = mapOf(
            "ru" to R.string.language_ru,
            "uk" to R.string.language_uk,
            "be" to R.string.language_be,
            "kk" to R.string.language_kk,
            "en" to R.string.language_en,
            "es" to R.string.language_es,
            "de" to R.string.language_de,
            "fi" to R.string.language_fi,
            "hi" to R.string.language_hi,
            "zh" to R.string.language_zh,
            "ja" to R.string.language_ja,
        )

        assertEquals("shipped tags and their names differ", expected.keys, Locales.SUPPORTED.toSet())
        for ((tag, name) in expected) {
            assertEquals("name of $tag", name, Locales.labelRes(tag))
        }
        assertEquals("two languages share a name", expected.size, expected.values.toSet().size)
        assertEquals("an unknown tag falls back to English", R.string.language_en, Locales.labelRes("fr"))
    }
}
