package com.oldmermaidman.gomoku.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

/**
 * Shared theme plumbing for the two screens.
 *
 * The three themes are applied programmatically rather than through a theme
 * overlay, so the window, the buttons and the text colours of every view have to
 * be coloured by hand (TZ §6.2).
 */
object ThemeSupport {

    /**
     * targetSdk 35+ enforces edge-to-edge: the window spans the whole screen and
     * each screen must keep its content clear of the system bars itself.
     */
    fun applySystemBarInsets(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    /**
     * Colours the window itself: background behind the system bars and the
     * light/dark appearance of the bar icons.
     *
     * `statusBarColor` / `navigationBarColor` are deprecated on API 35+ (where
     * edge-to-edge ignores them) but still take effect on older devices, so they
     * are kept deliberately.
     */
    @Suppress("DEPRECATION")
    fun applyWindow(activity: AppCompatActivity, root: View, theme: GomokuTheme) {
        root.setBackgroundColor(theme.background)

        // The root is padded by the system-bar insets, so the window background
        // colours the bar areas behind it with the same theme colour.
        activity.window.setBackgroundDrawable(theme.background.toDrawable())
        activity.window.statusBarColor = theme.background
        activity.window.navigationBarColor = theme.background

        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.isAppearanceLightStatusBars = !theme.isDark
        controller.isAppearanceLightNavigationBars = !theme.isDark
    }

    /**
     * Applies [theme] to every view below [root]: text colour for labels, accent
     * for sliders and switches, panel colour for buttons.
     *
     * The order of the branches matters: `RadioButton` and `SwitchCompat` both
     * extend `Button`, so they must be matched before it — otherwise a radio
     * button would be painted as a panel-coloured button.
     */
    fun tintHierarchy(root: View, theme: GomokuTheme) {
        when (root) {
            is RadioButton -> root.setTextColor(theme.statusText)
            is SwitchCompat -> {
                root.setTextColor(theme.statusText)
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                val colors = intArrayOf(theme.accent, theme.whiteStoneBorder)
                root.thumbTintList = ColorStateList(states, colors)
                root.trackTintList = ColorStateList(states, colors)
            }
            is SeekBar -> {
                root.progressTintList = ColorStateList.valueOf(theme.accent)
                root.thumbTintList = ColorStateList.valueOf(theme.accent)
            }
            is Button -> styleButton(root, theme)
            is TextView -> root.setTextColor(theme.statusText)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) tintHierarchy(root.getChildAt(i), theme)
        }
    }

    /**
     * The same colour at a lower opacity: secondary text (captions, section labels)
     * reads as quieter without introducing a second palette per theme.
     */
    fun dimmed(@ColorInt color: Int, alpha: Int = 160): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    /**
     * A rounded panel in the theme's colours: one place for the shape the cards, cells,
     * badges and the panels over the board all use. [strokeDp] of zero means no outline;
     * filled with the panel colour unless [fill] says otherwise (an avatar circle sits
     * on a tint of the accent).
     */
    fun rounded(
        theme: GomokuTheme,
        density: Float,
        radiusDp: Float,
        fill: Int = theme.panelBackground,
        strokeDp: Float = 0f,
        strokeColor: Int = theme.boardLine,
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = radiusDp * density
        setColor(fill)
        if (strokeDp > 0f) setStroke((strokeDp * density).toInt().coerceAtLeast(1), strokeColor)
    }

    /**
     * The label colour on the accent fill: white on the mid accents (light, warm) and a
     * near-black on the bright blue of the dark theme, where white would barely read.
     */
    @ColorInt
    fun onAccent(theme: GomokuTheme): Int = if (theme.isDark) 0xFF0E2233.toInt() else Color.WHITE

    /**
     * The screen's main action (the sample: «Играть рейтинг», «Новая игра»,
     * «Сыграть ещё»): accent fill, label in [onAccent], dimmed when disabled.
     */
    fun stylePrimary(button: Button, theme: GomokuTheme) {
        val on = onAccent(theme)
        val disabled = Color.argb(90, Color.red(on), Color.green(on), Color.blue(on))
        button.setTextColor(
            ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(disabled, on),
            )
        )
        if (button is MaterialButton) {
            button.backgroundTintList = ColorStateList.valueOf(theme.accent)
        } else {
            button.setBackgroundColor(theme.accent)
        }
    }

    /**
     * A risky action that stays in the bar (the sample: resign): the label carries the
     * loss colour, the button itself stays a plain themed one.
     */
    fun styleDanger(button: Button, theme: GomokuTheme) {
        val on = theme.loss
        val disabled = Color.argb(90, Color.red(on), Color.green(on), Color.blue(on))
        button.setTextColor(
            ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(disabled, on),
            )
        )
    }

    /** Buttons keep the panel colour of the theme and dim their label when disabled. */
    fun styleButton(button: Button, theme: GomokuTheme) {
        val enabled = theme.buttonText
        val disabled = Color.argb(90, Color.red(enabled), Color.green(enabled), Color.blue(enabled))
        button.setTextColor(
            ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(disabled, enabled)
            )
        )
        if (button is MaterialButton) {
            button.backgroundTintList = ColorStateList.valueOf(theme.panelBackground)
        } else {
            button.setBackgroundColor(theme.panelBackground)
        }
    }
}
