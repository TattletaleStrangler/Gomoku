package com.oldmermaidman.gomoku.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import android.os.Bundle
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.oldmermaidman.gomoku.BuildConfig
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.crash.CrashStore
import com.oldmermaidman.gomoku.model.SoundVolume
import com.oldmermaidman.gomoku.model.Stone
import com.oldmermaidman.gomoku.model.TimeControl
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * Settings as a full screen rather than a modal dialog: a dialog interrupts the
 * game and cramps its content, while a screen has room for the whole list.
 *
 * The screen is grouped into sections and has **no «Apply»** (the sample in
 * samples/gomoku-ui-sample.html): every change is written to [AppSettings] the moment
 * it is made, so «back» can no longer lose what was chosen — the old footer asked the
 * player to remember an extra step and punished the natural way out. The values are
 * still handed back to [com.oldmermaidman.gomoku.MainActivity] as an activity result
 * (from [finish]), so the running game picks them up exactly as before.
 *
 * The statistics have a screen of their own ([StatsActivity], the owner's item 3):
 * this one only opens it and passes on the fact that they were cleared there.
 */
class SettingsActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_PLAYER_COLOR = "player_color"
        private const val EXTRA_HOTSEAT = "hotseat"
        private const val EXTRA_FORBIDDEN = "forbidden"
        private const val EXTRA_SHOW_NUMBERS = "show_numbers"
        private const val EXTRA_AI_LEVEL = "ai_level"
        private const val EXTRA_THEME = "theme"
        private const val EXTRA_SOUND_ENABLED = "sound_enabled"
        private const val EXTRA_SOUND_VOLUME = "sound_volume"
        private const val EXTRA_GAME_MODE = "game_mode"

        /** Set when the statistics were cleared on the statistics screen. */
        const val EXTRA_STATS_RESET = "stats_reset"

        fun intent(context: Context): Intent = Intent(context, SettingsActivity::class.java)

        /** Reads the chosen values back; null when the intent carries none. */
        fun valuesFrom(data: Intent): SettingsValues? {
            if (!data.hasExtra(EXTRA_AI_LEVEL)) return null
            return SettingsValues(
                playerColor = if (data.getStringExtra(EXTRA_PLAYER_COLOR) == Stone.WHITE.name) {
                    Stone.WHITE
                } else {
                    Stone.BLACK
                },
                hotseat = data.getBooleanExtra(EXTRA_HOTSEAT, false),
                forbidden = data.getBooleanExtra(EXTRA_FORBIDDEN, false),
                showNumbers = data.getBooleanExtra(EXTRA_SHOW_NUMBERS, true),
                aiLevel = data.getIntExtra(EXTRA_AI_LEVEL, AppSettings.LEVEL_NORMAL),
                theme = data.getIntExtra(EXTRA_THEME, AppSettings.THEME_LIGHT),
                soundEnabled = data.getBooleanExtra(EXTRA_SOUND_ENABLED, true),
                soundVolumeStep = data.getIntExtra(EXTRA_SOUND_VOLUME, SoundVolume.DEFAULT_STEP),
                gameMode = data.getIntExtra(EXTRA_GAME_MODE, TimeControl.NONE.ordinal)
            )
        }
    }

    private lateinit var settings: AppSettings

    /** True when the statistics were cleared on the statistics screen. */
    private var statsReset = false

    /**
     * The statistics screen reports a reset through its result rather than through a
     * local flag: it is a separate activity, and the answer must survive coming back
     * here and then leaving with «Apply».
     */
    private val statsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK &&
            result.data?.getBooleanExtra(StatsActivity.EXTRA_RESET, false) == true
        ) {
            statsReset = true
        }
    }

    /** Journal button; its label carries the number of saved reports. */
    private lateinit var crashLogButton: Button

    /**
     * Builds the result carrying the chosen values. Assigned once the controls exist;
     * [finish] sends it however the screen is left — the arrow, the gesture, anything.
     */
    private var valuesProvider: () -> Intent = { Intent() }

    override fun finish() {
        setResult(Activity.RESULT_OK, valuesProvider())
        super.finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        settings = AppSettings(this)
        val root: View = findViewById(R.id.settingsRoot)
        ThemeSupport.applySystemBarInsets(root)

        val rgColor = findViewById<RadioGroup>(R.id.rgColor)
        val rgLevel = findViewById<RadioGroup>(R.id.rgLevel)
        val rgOpponent = findViewById<RadioGroup>(R.id.rgOpponent)
        val rgTheme = findViewById<RadioGroup>(R.id.rgTheme)
        val rgMode = findViewById<RadioGroup>(R.id.rgMode)
        val groupColor = findViewById<View>(R.id.groupColor)
        val groupLevel = findViewById<View>(R.id.groupLevel)
        val rbModeNone = findViewById<RadioButton>(R.id.rbModeNone)
        val rbModeClassic = findViewById<RadioButton>(R.id.rbModeClassic)
        val rbModeRapid = findViewById<RadioButton>(R.id.rbModeRapid)
        val rbModeBlitz = findViewById<RadioButton>(R.id.rbModeBlitz)
        val rbLevelEasy = findViewById<RadioButton>(R.id.rbLevelEasy)
        val rbLevelNormal = findViewById<RadioButton>(R.id.rbLevelNormal)
        val rbLevelStrong = findViewById<RadioButton>(R.id.rbLevelStrong)
        val tvOpponentHint = findViewById<TextView>(R.id.tvOpponentHint)
        val swForbidden = findViewById<SwitchCompat>(R.id.swForbidden)
        val swNumbers = findViewById<SwitchCompat>(R.id.swNumbers)
        val swSound = findViewById<SwitchCompat>(R.id.swSound)
        val sbVolume = findViewById<SeekBar>(R.id.sbVolume)
        val tvVolume = findViewById<TextView>(R.id.tvVolumeValue)

        // ---- local helpers -------------------------------------------------

        fun showVolume(step: Int) {
            tvVolume.text = getString(R.string.volume_percent, SoundVolume.percentOf(step))
        }

        /** Name of a language in its own language, or the "follow the device" option. */
        fun languageLabel(tag: String): String = if (tag == AppSettings.LANGUAGE_SYSTEM) {
            getString(R.string.language_system)
        } else {
            getString(Locales.labelRes(tag))
        }

        fun selectedThemeId(): Int = when (rgTheme.checkedRadioButtonId) {
            R.id.rbThemeDark -> AppSettings.THEME_DARK
            R.id.rbThemeWarm -> AppSettings.THEME_WARM
            else -> AppSettings.THEME_LIGHT
        }

        fun selectedTheme(): GomokuTheme = Themes.byId(selectedThemeId())

        /**
         * The long choices are two lines: the name of the option and its numbers or
         * explanation under it (UI_REVIEW R3). One text on one radio — one target,
         * one TalkBack announcement. The hint is tinted by the theme, so the labels
         * are rebuilt on every theming pass.
         */
        fun refreshChoiceLabels(theme: GomokuTheme) {
            // (radio) to (title, hint): the three difficulty rows; the time controls
            // come from the shared card label, built from TimeControl itself.
            val levels = listOf(
                rbLevelEasy to (R.string.level_easy to R.string.level_easy_hint),
                rbLevelNormal to (R.string.level_normal to R.string.level_normal_hint),
                rbLevelStrong to (R.string.level_strong to R.string.level_strong_hint),
            )
            for ((radio, pair) in levels) {
                radio.text = ThemeSupport.choiceText(getString(pair.first), getString(pair.second), theme)
            }
            rbModeNone.text = ThemeSupport.timeChoice(this, TimeControl.NONE, theme)
            rbModeClassic.text = ThemeSupport.timeChoice(this, TimeControl.CLASSIC, theme)
            rbModeRapid.text = ThemeSupport.timeChoice(this, TimeControl.RAPID, theme)
            rbModeBlitz.text = ThemeSupport.timeChoice(this, TimeControl.BLITZ, theme)
        }

        fun checkedMode(): Int = when (rgMode.checkedRadioButtonId) {
            R.id.rbModeClassic -> TimeControl.CLASSIC.ordinal
            R.id.rbModeRapid -> TimeControl.RAPID.ordinal
            R.id.rbModeBlitz -> TimeControl.BLITZ.ordinal
            else -> TimeControl.NONE.ordinal
        }

        /** Two people on this device instead of a game against the computer. */
        fun hotseatSelected(): Boolean =
            rgOpponent.checkedRadioButtonId == R.id.rbOpponentHuman

        /**
         * The colour and the difficulty belong to the computer game only, so they are
         * hidden while two people play: an option that cannot change anything would
         * only invite taps. The chosen values stay stored for the computer game.
         */
        fun showOpponentGroups() {
            val visibility = if (hotseatSelected()) View.GONE else View.VISIBLE
            groupColor.visibility = visibility
            groupLevel.visibility = visibility
        }

        /** The line under the opponent segments: what the short label shortened. */
        fun refreshOpponentHint(theme: GomokuTheme) {
            tvOpponentHint.setText(
                if (hotseatSelected()) R.string.opponent_hint_hotseat
                else R.string.opponent_hint_computer
            )
            tvOpponentHint.setTextColor(ThemeSupport.dimmed(theme.statusText))
        }

        /**
         * Each theme segment carries a little disc in its own colours (UI_REVIEW §11,
         * item 17): «Тёмная» with a dark dot says what it does better than the word
         * alone, and the dots are exactly what the preview button cycles through.
         */
        fun showThemeSwatches() {
            val d = resources.displayMetrics.density
            val size = (16 * d).toInt()
            fun swatch(t: GomokuTheme): GradientDrawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(t.background)
                setStroke((1.5f * d).toInt().coerceAtLeast(1), t.boardLine)
                setBounds(0, 0, size, size)
            }
            val swatches = listOf(
                R.id.rbThemeLight to Themes.LIGHT,
                R.id.rbThemeDark to Themes.DARK,
                R.id.rbThemeWarm to Themes.WARM,
            )
            for ((id, t) in swatches) {
                val radio = findViewById<RadioButton>(id)
                radio.setCompoundDrawablesRelativeWithIntrinsicBounds(swatch(t), null, null, null)
                radio.compoundDrawablePadding = (6 * d).toInt()
            }
        }

        // The theme applies the moment it is picked — there is nothing left to confirm.
        fun previewTheme() {
            val theme = selectedTheme()
            ThemeSupport.applyWindow(this, root, theme)
            ThemeSupport.tintHierarchy(root, theme)
            findViewById<TextView>(R.id.tvSettingsHint)
                .setTextColor(ThemeSupport.dimmed(theme.statusText))
            refreshChoiceLabels(theme)
            refreshOpponentHint(theme)
            showThemeSwatches()
        }

        fun checkedLevel(): Int = when (rgLevel.checkedRadioButtonId) {
            R.id.rbLevelEasy -> AppSettings.LEVEL_EASY
            R.id.rbLevelStrong -> AppSettings.LEVEL_STRONG
            else -> AppSettings.LEVEL_NORMAL
        }

        /** What the running game needs to pick the changes up when the screen closes. */
        valuesProvider = {
            Intent().apply {
                putExtra(
                    EXTRA_PLAYER_COLOR,
                    if (rgColor.checkedRadioButtonId == R.id.rbColorWhite) Stone.WHITE.name
                    else Stone.BLACK.name
                )
                putExtra(EXTRA_HOTSEAT, hotseatSelected())
                putExtra(EXTRA_FORBIDDEN, swForbidden.isChecked)
                putExtra(EXTRA_SHOW_NUMBERS, swNumbers.isChecked)
                putExtra(EXTRA_AI_LEVEL, checkedLevel())
                putExtra(EXTRA_THEME, selectedThemeId())
                putExtra(EXTRA_SOUND_ENABLED, swSound.isChecked)
                putExtra(EXTRA_SOUND_VOLUME, sbVolume.progress)
                putExtra(EXTRA_GAME_MODE, checkedMode())
                putExtra(EXTRA_STATS_RESET, statsReset)
            }
        }

        // ---- initial values ------------------------------------------------

        rgColor.check(if (settings.playerColor == Stone.WHITE) R.id.rbColorWhite else R.id.rbColorBlack)
        rgOpponent.check(
            if (settings.hotseat) R.id.rbOpponentHuman else R.id.rbOpponentComputer
        )
        showOpponentGroups()
        rgLevel.check(
            when (settings.aiLevel) {
                AppSettings.LEVEL_EASY -> R.id.rbLevelEasy
                AppSettings.LEVEL_STRONG -> R.id.rbLevelStrong
                else -> R.id.rbLevelNormal
            }
        )
        rgTheme.check(
            when (settings.theme) {
                AppSettings.THEME_DARK -> R.id.rbThemeDark
                AppSettings.THEME_WARM -> R.id.rbThemeWarm
                else -> R.id.rbThemeLight
            }
        )
        // The two-line mode and level labels come from previewTheme below.
        rgMode.check(
            when (TimeControl.byId(settings.gameMode)) {
                TimeControl.CLASSIC -> R.id.rbModeClassic
                TimeControl.RAPID -> R.id.rbModeRapid
                TimeControl.BLITZ -> R.id.rbModeBlitz
                TimeControl.NONE -> R.id.rbModeNone
            }
        )
        swForbidden.isChecked = settings.forbiddenMoves
        swNumbers.isChecked = settings.showMoveNumbers

        // Volume is chosen in five steps of 20 %; the slider position is the step,
        // so the maximum comes from SoundVolume rather than from the layout.
        sbVolume.max = SoundVolume.STEPS - 1
        sbVolume.progress = settings.soundVolumeStep
        swSound.isChecked = settings.soundEnabled
        sbVolume.isEnabled = settings.soundEnabled
        showVolume(sbVolume.progress)

        // ---- language ------------------------------------------------------

        // Every shipped language in its own language, plus handing the choice back to
        // the device. Picking one applies it immediately: this screen is recreated in
        // the new language, and the game in the background survives the recreation
        // because its state lives in a view model.
        val btnLanguage = findViewById<Button>(R.id.btnLanguage)
        btnLanguage.text = languageLabel(settings.language)
        btnLanguage.setOnClickListener {
            val tags = listOf(AppSettings.LANGUAGE_SYSTEM) + Locales.SUPPORTED
            val theme = selectedTheme()
            // The list wears the theme the screen wears, not the system's DayNight.
            val dialog = AlertDialog.Builder(ThemeSupport.dialogContext(this, theme))
                .setTitle(R.string.language)
                .setSingleChoiceItems(
                    tags.map { languageLabel(it) }.toTypedArray(),
                    tags.indexOf(settings.language).coerceAtLeast(0)
                ) { dialog, which ->
                    dialog.dismiss()
                    val tag = tags[which]
                    if (tag != settings.language) {
                        settings.language = tag
                        Locales.apply(tag)
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            ThemeSupport.styleDialog(dialog, theme)
        }

        // ---- listeners -----------------------------------------------------
        // Every listener saves at once: the screen has no «Apply», so the value the
        // player sees is the value that is already kept (the sample's whole point).

        rgColor.setOnCheckedChangeListener { _, checkedId ->
            settings.playerColor =
                if (checkedId == R.id.rbColorWhite) Stone.WHITE else Stone.BLACK
        }
        rgLevel.setOnCheckedChangeListener { _, _ -> settings.aiLevel = checkedLevel() }
        rgOpponent.setOnCheckedChangeListener { _, _ ->
            settings.hotseat = hotseatSelected()
            showOpponentGroups()
            refreshOpponentHint(selectedTheme())
        }
        rgMode.setOnCheckedChangeListener { _, _ -> settings.gameMode = checkedMode() }
        swForbidden.setOnCheckedChangeListener { _, checked -> settings.forbiddenMoves = checked }
        swNumbers.setOnCheckedChangeListener { _, checked -> settings.showMoveNumbers = checked }

        swSound.setOnCheckedChangeListener { _, checked ->
            settings.soundEnabled = checked
            sbVolume.isEnabled = checked
        }
        sbVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                showVolume(progress)
                settings.soundVolumeStep = progress
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        rgTheme.setOnCheckedChangeListener { _, _ ->
            settings.theme = selectedThemeId()
            previewTheme()
        }

        // The statistics live on their own screen; a reset there comes back as a result.
        findViewById<Button>(R.id.btnStats).setOnClickListener {
            statsLauncher.launch(StatsActivity.intent(this))
        }

        crashLogButton = findViewById(R.id.btnCrashLog)
        crashLogButton.setOnClickListener { startActivity(CrashLogActivity.intent(this)) }

        // The policy lives on the game server next to the data it describes.
        findViewById<Button>(R.id.btnPrivacy).setOnClickListener {
            val url = BuildConfig.API_BASE_URL.trimEnd('/') + "/legal/privacy"
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        }

        previewTheme()
    }

    override fun onResume() {
        super.onResume()
        // The journal can be cleared on its own screen.
        val count = CrashStore.inFilesDir(filesDir).count()
        crashLogButton.text = if (count == 0) {
            getString(R.string.crash_log)
        } else {
            getString(R.string.crash_log_with_count, getString(R.string.crash_log), count)
        }
    }
}
