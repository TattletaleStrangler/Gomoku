package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.widget.EditText
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.model.TimeControl
import com.google.android.material.button.MaterialButton
import kotlin.math.roundToInt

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
     * Applies [theme] to every view below [root]: radio rows and segment tracks,
     * text colours for labels, accent for sliders and switches, a tonal face for
     * buttons, readable hints and underlines for input fields.
     *
     * The order of the branches matters: `RadioButton` and `SwitchCompat` both
     * extend `Button`, so they must be matched before it — otherwise a radio
     * button would be painted as a panel-coloured button. A group is matched
     * before its children because the track behind the segments belongs to the
     * group, not to a button.
     */
    fun tintHierarchy(root: View, theme: GomokuTheme) {
        when (root) {
            is RadioButton -> styleRadio(root, theme)
            is RadioGroup -> styleRadioTrack(root, theme)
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
            is EditText -> styleField(root, theme)
            is Button -> styleButton(root, theme)
            is TextView ->
                // A view tagged "section" is a settings header: it takes the
                // accent, not the body colour, so the hierarchy reads at a glance.
                if (root.tag == TAG_SECTION) {
                    root.setTextColor(theme.accentText)
                } else {
                    root.setTextColor(theme.statusText)
                }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) tintHierarchy(root.getChildAt(i), theme)
        }
    }

    /**
     * One radio button in the theme's colours (UI_REVIEW R1/R2/B3):
     *
     *  - the dot is the **accent of the theme** when checked and a readable grey
     *    otherwise — before this it kept the Material turquoise at 1,7:1, less
     *    visible than the unchecked dot;
     *  - a checked *row* also fills with a light accent tint and sets its label in
     *    [GomokuTheme.accentText], so the choice is visible without the dot at all;
     *  - a *segment* (`android:button="@null"`, centred) fills with [GomokuTheme.accentText]
     *    and switches its label to [onAccent] — the same single-choice semantics,
     *    no new widget;
     *  - 48 dp minimum and no ALL CAPS, so a row of choices keeps one height.
     */
    fun styleRadio(radio: RadioButton, theme: GomokuTheme) {
        val d = radio.resources.displayMetrics.density
        val status = theme.statusText
        val disabled = dimmed(status, 120)

        radio.isAllCaps = false
        radio.minHeight = (48 * d).toInt()
        radio.setLineSpacing(2 * d, 1f)

        radio.buttonTintList = ColorStateList(
            arrayOf(DISABLED_STATE, CHECKED_STATE, ANY_STATE),
            // The checked dot is accentText rather than the plain accent (the review
            // suggested accent): it sits on the tinted fill of the selected row, and
            // there the mid-tone accent fell to 2,9:1. ThemeContrastTest guards it.
            intArrayOf(disabled, theme.accentText, dimmed(status, 180)),
        )

        val segment = isSegment(radio)
        val checkedLabel = if (segment) onAccent(theme) else theme.accentText
        radio.setTextColor(
            ColorStateList(
                arrayOf(DISABLED_STATE, CHECKED_STATE, ANY_STATE),
                intArrayOf(disabled, checkedLabel, status),
            )
        )

        val fill = if (segment) theme.accentText else dimmed(theme.accent, ROW_TINT_ALPHA)
        radio.background = StateListDrawable().apply {
            addState(CHECKED_STATE, rounded(theme, d, if (segment) 9f else 10f, fill = fill))
            addState(ANY_STATE, Color.TRANSPARENT.toDrawable())
        }

        if (segment) {
            radio.gravity = Gravity.CENTER
            radio.setPadding((8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt())
            return
        }

        radio.setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
        // Stacked rows need air between their fills; a horizontal row does not.
        val group = radio.parent as? RadioGroup
        val params = radio.layoutParams as? LinearLayout.LayoutParams ?: return
        params.topMargin =
            if (group != null && group.orientation == RadioGroup.VERTICAL && group.indexOfChild(radio) > 0) {
                (2 * d).toInt()
            } else {
                0
            }
        radio.layoutParams = params
    }

    /** A segment is a choice with its native dot traded for a filled background. */
    private fun isSegment(radio: RadioButton): Boolean = radio.buttonDrawable == null

    /**
     * The track behind a group of segments: a rounded plate in a faint accent
     * tint (UI_REVIEW §3.1). Groups of rows keep no background — each row paints
     * its own, so the fills do not merge.
     */
    fun styleRadioTrack(group: RadioGroup, theme: GomokuTheme) {
        val d = group.resources.displayMetrics.density
        val segments = (0 until group.childCount).any {
            (group.getChildAt(it) as? RadioButton)?.let(::isSegment) == true
        }
        if (!segments) {
            group.background = null
            return
        }
        group.background = rounded(theme, d, 12f, fill = dimmed(theme.accent, 22))
        val pad = (3 * d).toInt()
        group.setPadding(pad, pad, pad, pad)
    }

    /**
     * A two-line choice label (UI_REVIEW §3.2): the title in the radio's own colour
     * and the hint dimmed and smaller below it — in ONE text, so the row stays one
     * target and one TalkBack announcement. Rebuild it whenever the theme changes:
     * a span colour, unlike the text colour list, does not follow the theme itself.
     */
    fun choiceText(title: String, hint: String?, theme: GomokuTheme): CharSequence {
        val full = ChoiceLabel.text(title, hint)
        val start = ChoiceLabel.hintStart(title, hint) ?: return full
        return SpannableString(full).apply {
            setSpan(
                ForegroundColorSpan(dimmed(theme.statusText)),
                start, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            setSpan(
                RelativeSizeSpan(ChoiceLabel.HINT_SIZE_RATIO),
                start, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }

    /**
     * The time-control label as a card (UI_REVIEW §3.5): the name of the control and
     * its numbers — taken from the control itself, so the screen can never promise a
     * clock it does not play — as the hint line. Used by the settings, the hub and
     * the create-room form; `online_time_*` stays for the compact badges.
     */
    fun timeChoice(context: Context, control: TimeControl, theme: GomokuTheme): CharSequence {
        val title = context.getString(controlTitleRes(control))
        if (!control.timed) return choiceText(title, context.getString(R.string.mode_none_hint), theme)
        val hint = context.getString(
            R.string.mode_hint_timing,
            (control.mainTimeMs / TimeControl.MINUTE_MS).toInt(),
            (control.incrementMs / TimeControl.SECOND_MS).toInt(),
        )
        return choiceText(title, hint, theme)
    }

    /** The short name of a control: «Классика», not «Classical 30 + 30». */
    @StringRes
    fun controlTitleRes(control: TimeControl): Int = when (control) {
        TimeControl.CLASSIC -> R.string.mode_classic
        TimeControl.RAPID -> R.string.mode_rapid
        TimeControl.BLITZ -> R.string.mode_blitz
        TimeControl.NONE -> R.string.mode_none
    }

    /**
     * The same colour at a lower opacity: secondary text (captions, section labels)
     * reads as quieter without introducing a second palette per theme. 176, not the
     * old 160: the warm theme's dimmed-on-background caption sat at 4,42:1 — under
     * the text bar — at 160 (UI_REVIEW §4); at 176 every theme clears 4,5.
     */
    fun dimmed(@ColorInt color: Int, alpha: Int = 176): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    /**
     * An input field in the chosen theme (owner report, 1.46): the DayNight base
     * paints the hint, the underline and the cursor for the *system's* light/dark
     * mode, while every screen is repainted to the theme the player picked — with
     * the system dark and «Светлая» in the app, the fields were near-white marks
     * on a white page: nothing said where to type. Every colour a field shows
     * comes from [theme]: text [GomokuTheme.statusText], hint [dimmed] at the
     * caption weight, underline a solid-read grey, cursor the accent.
     */
    fun styleField(field: EditText, theme: GomokuTheme) {
        field.setTextColor(theme.statusText)
        field.setHintTextColor(dimmed(theme.statusText))
        field.backgroundTintList = ColorStateList.valueOf(dimmed(theme.statusText, 150))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            field.textCursorDrawable?.setTint(theme.accentText)
        }
    }

    /**
     * [color] at [ratio] over an opaque [base] — the *solid* cousin of [dimmed].
     * Button faces must be solid: a translucent fill lets the widget's own
     * elevation shadow bleed through and paints a dark ring around the label
     * (the «text inside a differently-filled rectangle» artifact of 1.43).
     */
    @ColorInt
    fun blend(@ColorInt base: Int, @ColorInt color: Int, ratio: Float): Int {
        fun mix(from: Int, to: Int): Int =
            (from + (to - from) * ratio).roundToInt()
        return Color.rgb(
            mix(Color.red(base), Color.red(color)),
            mix(Color.green(base), Color.green(color)),
            mix(Color.blue(base), Color.blue(color)),
        )
    }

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
     * «Сыграть ещё»). The fill is [GomokuTheme.accentText] rather than the plain
     * accent: white on the old mid-tone read 3,34:1 (UI_REVIEW §4), on the darkened
     * one it is ≥4,5:1 on every light theme.
     */
    fun stylePrimary(button: Button, theme: GomokuTheme) {
        styleFace(
            button, theme,
            fill = theme.accentText,
            disabledFill = blend(theme.panelBackground, theme.accentText, 0.30f),
            strokeDp = 0f,
            stroke = Color.TRANSPARENT,
            disabledStroke = Color.TRANSPARENT,
            label = onAccent(theme),
            bold = true,
        )
    }

    /**
     * A risky action that stays in the bar (the sample: resign, delete): a faint
     * loss-tinted face with a loss outline and the label in the loss colour. The
     * old style only recoloured the text, so the button kept the grey default
     * surface — a third look in the same row (UI_REVIEW B1/B4).
     */
    fun styleDanger(button: Button, theme: GomokuTheme) {
        styleFace(
            button, theme,
            // ~5 % of the loss colour blended solidly into the panel — the review's
            // 10 % was not reached on purpose: the loss label must clear 4,5:1 on
            // its own face (ThemeContrastTest reads this number from the source).
            fill = blend(theme.panelBackground, theme.loss, 0.05f),
            disabledFill = blend(theme.panelBackground, theme.loss, 0.02f),
            strokeDp = 1f,
            stroke = theme.loss,
            disabledStroke = dimmed(theme.loss, 90),
            label = theme.loss,
        )
    }

    /**
     * A normal action: a tonal accent face with an accent outline. The old plain
     * panel fill was #FFFFFF on #FAFAFA — invisible as a surface (UI_REVIEW B1).
     */
    fun styleButton(button: Button, theme: GomokuTheme) {
        styleFace(
            button, theme,
            // Solid ~10 % accent over the panel (the review's blend): a translucent
            // fill let the widget's own elevation shadow bleed through and framed
            // the label with a darker ring — the "button with a second rectangle
            // inside" artifact the owner reported.
            fill = blend(theme.panelBackground, theme.accent, 0.10f),
            disabledFill = blend(theme.panelBackground, theme.accent, 0.04f),
            strokeDp = 1f,
            stroke = dimmed(theme.accent, 130),
            disabledStroke = dimmed(theme.accent, 60),
            label = theme.buttonText,
        )
    }

    /**
     * The one implementation of the three button faces. Labels are not ALL CAPS,
     * every button is at least 48 dp tall and centres its text, so one row of
     * buttons keeps one height at any font scale (UI_REVIEW B3).
     *
     * `Theme.MaterialComponents` swaps every `<Button>` for a [MaterialButton]
     * (the accessibility class stays `android.widget.Button`), and that widget owns
     * its background: the face must go through its API — `backgroundTintList`,
     * stroke, radius — the way the old `stylePrimary` already knew (its branch was
     * not decoration). The Material ripple survives there; for a plain button the
     * face is a rounded drawable and the press feedback is put back as a ripple in
     * the foreground over it (UI_REVIEW B2).
     */
    private fun styleFace(
        button: Button,
        theme: GomokuTheme,
        @ColorInt fill: Int,
        @ColorInt disabledFill: Int,
        strokeDp: Float,
        @ColorInt stroke: Int,
        @ColorInt disabledStroke: Int,
        @ColorInt label: Int,
        bold: Boolean = false,
    ) {
        val d = button.resources.displayMetrics.density
        button.isAllCaps = false
        button.minimumHeight = (48 * d).toInt()
        button.gravity = Gravity.CENTER
        if (bold) button.setTypeface(button.typeface, Typeface.BOLD)
        // No tile floats above the page: the face itself carries fill, outline and
        // ripple, so the filled MaterialButton's default 2 dp elevation gets removed
        // along with the animator that would push it back up on press.
        button.elevation = 0f
        button.stateListAnimator = null

        button.setTextColor(
            ColorStateList(
                arrayOf(DISABLED_STATE, ANY_STATE),
                intArrayOf(dimmed(label, 130), label),
            )
        )

        if (button is MaterialButton) {
            button.backgroundTintList =
                ColorStateList(arrayOf(DISABLED_STATE, ANY_STATE), intArrayOf(disabledFill, fill))
            button.insetTop = 0
            button.insetBottom = 0
            button.cornerRadius = (BUTTON_RADIUS_DP * d).toInt()
            button.strokeWidth = if (strokeDp > 0f) (strokeDp * d).toInt().coerceAtLeast(1) else 0
            button.setStrokeColor(
                ColorStateList(
                    arrayOf(DISABLED_STATE, ANY_STATE),
                    intArrayOf(disabledStroke, stroke),
                )
            )
            button.rippleColor = ColorStateList.valueOf(dimmed(label, 64))
            return
        }

        button.background = StateListDrawable().apply {
            addState(
                DISABLED_STATE,
                rounded(theme, d, BUTTON_RADIUS_DP, fill = disabledFill, strokeDp = strokeDp, strokeColor = disabledStroke),
            )
            addState(
                ANY_STATE,
                rounded(theme, d, BUTTON_RADIUS_DP, fill = fill, strokeDp = strokeDp, strokeColor = stroke),
            )
        }
        button.foreground = RippleDrawable(
            ColorStateList.valueOf(dimmed(label, 64)),
            null,
            rounded(theme, d, BUTTON_RADIUS_DP),
        )
    }

    private const val BUTTON_RADIUS_DP = 8f

    /** The tag a settings section header carries, to be painted in the accent. */
    private const val TAG_SECTION = "section"

    /** ~11 % of the accent over the surface: the dot still reads ≥3:1 on it. */
    private const val ROW_TINT_ALPHA = 28

    private val DISABLED_STATE = intArrayOf(-android.R.attr.state_enabled)
    private val CHECKED_STATE = intArrayOf(android.R.attr.state_checked)
    private val ANY_STATE = intArrayOf()

    /**
     * A context that builds dialogs in the [theme] the player actually chose, not
     * the system's DayNight (UI_REVIEW §8.5): the panel, the text and the accent of
     * the overlay match the theme, so a language list opened from the warm screen is
     * warm, not grey-blue — and the password fields created inside such a dialog
     * match it too. Only non-game screens use this; the game itself has no dialogs.
     */
    fun dialogContext(context: Context, theme: GomokuTheme): Context =
        ContextThemeWrapper(context, dialogOverlay(theme))

    /**
     * The last mile of a themed dialog: the window background of the AppCompat
     * alert is a fixed white rounded drawable, and no overlay repaints it — so
     * after [android.app.Dialog.show] the panel is put back by hand. Call this
     * with the dialog returned by `show()`.
     */
    fun styleDialog(dialog: AlertDialog, theme: GomokuTheme) {
        val window = dialog.window ?: return
        val d = window.context.resources.displayMetrics.density
        window.setBackgroundDrawable(rounded(theme, d, 16f, fill = theme.panelBackground))
    }

    /** The three dialog overlays mirror the three palettes; see themes.xml. */
    @StyleRes
    fun dialogOverlay(theme: GomokuTheme): Int = when (theme.id) {
        Themes.DARK.id -> R.style.DialogOverlay_Dark
        Themes.WARM.id -> R.style.DialogOverlay_Warm
        else -> R.style.DialogOverlay_Light
    }
}
