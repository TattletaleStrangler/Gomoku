package com.oldmermaidman.gomoku.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityOnlineCreateBinding
import com.oldmermaidman.gomoku.model.TimeControl
import com.oldmermaidman.gomoku.online.RoomForm
import com.oldmermaidman.gomoku.online.RoomSetup
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * «Создать комнату»: the choice only — the hub sends the request.
 *
 * Splitting the form out of the hub keeps the hub to choices and this screen to one
 * decision, and it lets the form come pre-filled with the quick-match settings without
 * duplicating them. The result is parsed by [RoomForm], so an unexpected intent is
 * simply ignored instead of becoming a request the server would reject.
 */
class OnlineCreateActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_RULE = "rule"
        private const val EXTRA_TIME_CONTROL = "time_control"
        private const val EXTRA_COLOR = "color"

        /** [prefill] is the hub's current choice; null opens the defaults. */
        fun intent(context: Context, prefill: RoomSetup?): Intent =
            Intent(context, OnlineCreateActivity::class.java).apply {
                val setup = prefill ?: RoomForm.setupFrom("FREESTYLE", "UNTIMED", "BLACK")
                if (setup != null) {
                    putExtra(EXTRA_RULE, setup.rule)
                    putExtra(EXTRA_TIME_CONTROL, setup.timeControl)
                    putExtra(EXTRA_COLOR, setup.color)
                }
            }

        /** What the form answered; null means "ignore the result". */
        fun resultFrom(data: Intent?): RoomSetup? = data?.let {
            RoomForm.setupFrom(
                it.getStringExtra(EXTRA_RULE),
                it.getStringExtra(EXTRA_TIME_CONTROL),
                it.getStringExtra(EXTRA_COLOR),
            )
        }
    }

    private lateinit var binding: ActivityOnlineCreateBinding
    private var theme: GomokuTheme = Themes.LIGHT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnlineCreateBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()

        // The way the hub had it set: the same defaults make the screen stand alone.
        when (intent.getStringExtra(EXTRA_RULE)) {
            "RENJU" -> binding.rbCreateRenju.isChecked = true
            else -> binding.rbCreateFreestyle.isChecked = true
        }
        when (intent.getStringExtra(EXTRA_TIME_CONTROL)) {
            "CLASSIC" -> binding.rbCreateClassic.isChecked = true
            "RAPID" -> binding.rbCreateRapid.isChecked = true
            "BLITZ" -> binding.rbCreateBlitz.isChecked = true
            else -> binding.rbCreateUntimed.isChecked = true
        }
        when (intent.getStringExtra(EXTRA_COLOR)) {
            "WHITE" -> binding.rbCreateWhite.isChecked = true
            "ANY" -> binding.rbCreateAny.isChecked = true
            else -> binding.rbCreateBlack.isChecked = true
        }

        binding.btnCreateBack.setOnClickListener { finish() }
        binding.btnCreateRoom.setOnClickListener { answer() }
    }

    /** Sends the choice back; the hub performs the request and shows the waiting room. */
    private fun answer() {
        val setup = RoomForm.setupFrom(
            if (binding.rbCreateRenju.isChecked) "RENJU" else "FREESTYLE",
            when (binding.rgCreateTime.checkedRadioButtonId) {
                R.id.rbCreateClassic -> "CLASSIC"
                R.id.rbCreateRapid -> "RAPID"
                R.id.rbCreateBlitz -> "BLITZ"
                else -> "UNTIMED"
            },
            when (binding.rgCreateColor.checkedRadioButtonId) {
                R.id.rbCreateWhite -> "WHITE"
                R.id.rbCreateAny -> "ANY"
                else -> "BLACK"
            },
        ) ?: return
        setResult(
            Activity.RESULT_OK,
            Intent()
                .putExtra(EXTRA_RULE, setup.rule)
                .putExtra(EXTRA_TIME_CONTROL, setup.timeControl)
                .putExtra(EXTRA_COLOR, setup.color),
        )
        finish()
    }

    private fun applyTheme() {
        theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.createTopBar.setBackgroundColor(theme.background)
        binding.tvCreateTitle.setTextColor(theme.statusText)
        binding.btnCreateBack.imageTintList = ColorStateList.valueOf(theme.statusText)
        // The time control as cards — the same pattern and the same numbers as in
        // the settings and the hub (UI_REVIEW §3.5).
        binding.rbCreateUntimed.text = ThemeSupport.timeChoice(this, TimeControl.NONE, theme)
        binding.rbCreateClassic.text = ThemeSupport.timeChoice(this, TimeControl.CLASSIC, theme)
        binding.rbCreateRapid.text = ThemeSupport.timeChoice(this, TimeControl.RAPID, theme)
        binding.rbCreateBlitz.text = ThemeSupport.timeChoice(this, TimeControl.BLITZ, theme)
        // The room is what this screen is for: one main action, filled.
        ThemeSupport.stylePrimary(binding.btnCreateRoom, theme)
    }
}