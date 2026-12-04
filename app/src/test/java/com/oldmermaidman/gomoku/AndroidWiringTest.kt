package com.oldmermaidman.gomoku

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the wiring the compiler cannot see: the manifest declarations and the shell
 * that connects the root screens (the bottom tab bar).
 *
 * Both defects this file exists for shipped green in 1.34–1.37: `OnlineCreateActivity`
 * and `OnlineJoinActivity` were never declared in the manifest (the two rows of the
 * online hub crashed with `ActivityNotFoundException`), the hub lost the tab listeners,
 * and the landscape layout kept two dead icons instead of the bar.
 *
 * The checks read the sources the way [LocalizationTest] reads the resources: no
 * emulator, no Robolectric, and a failure names the file that has to be fixed.
 */
class AndroidWiringTest {

    /** The module directory is `app/` under Gradle and the root under some IDEs. */
    private val main: File = listOf(File("src/main"), File("app/src/main"))
        .firstOrNull { it.isDirectory }
        ?: error("no main source set from ${File("").absolutePath}")

    private val res = File(main, "res")

    private val java = File(main, "java/com/oldmermaidman/gomoku")

    private val activityTag = Regex("""<activity\s+[^>]*android:name="([^"]+)"""")

    /** The `class XxxActivity : AppCompatActivity` declared in [file]. */
    private val activityClass = Regex("""class\s+(\w+Activity)\s*:""")

    private fun source(relative: String): File =
        File(java, relative).also { check(it.isFile) { "missing ${it.path}" } }

    @Test
    fun `every activity class is declared in the manifest`() {
        val declared = activityTag
            .findAll(File(main, "AndroidManifest.xml").readText())
            .map { it.groupValues[1].substringAfterLast('.') }
            .toSet()

        val activities = java.walkTopDown()
            .filter { it.isFile && it.name.endsWith("Activity.kt") }
            .map { file ->
                activityClass.find(file.readText())?.groupValues?.get(1)
                    ?: error("no activity class in ${file.path}")
            }
            .toSet()

        val missing = activities - declared
        assertTrue(
            "not declared in AndroidManifest.xml: $missing",
            missing.isEmpty(),
        )
    }

    /** Every root screen — Game, Online, Profile — carries the bar in both layouts. */
    @Test
    fun `the root screens include the tab bar`() {
        val roots = listOf(
            "layout/activity_main.xml",
            "layout-land/activity_main.xml",
            "layout/activity_online.xml",
            "layout/activity_account.xml",
        )
        val missing = roots.filter { relative ->
            val file = File(res, relative)
            !file.isFile || !file.readText().contains("@layout/view_tabbar")
        }
        assertTrue("root screens without the tab bar: $missing", missing.isEmpty())
    }

    /**
     * Including the bar is not enough: each root has to wire it, or the bar is painted
     * but dead. The single call site is [com.oldmermaidman.gomoku.ui.RootTabs.bind].
     */
    @Test
    fun `every root screen binds the tab bar`() {
        val roots = listOf(
            "MainActivity.kt",
            "ui/OnlineActivity.kt",
            "ui/AccountActivity.kt",
        )
        val missing = roots.filter { !source(it).readText().contains("RootTabs.bind(") }
        assertTrue("root screens that never call RootTabs.bind: $missing", missing.isEmpty())
    }

    /** The landscape bar must not keep icons whose listeners were removed with the tabs. */
    @Test
    fun `the landscape header has no dead profile or online icons`() {
        val text = File(res, "layout-land/activity_main.xml").readText()
        val dead = listOf("btnProfile", "btnOnline").filter { text.contains("@+id/$it") }
        assertTrue("dead icon buttons in layout-land: $dead", dead.isEmpty())
    }
}
