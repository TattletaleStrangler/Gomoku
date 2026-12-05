package com.oldmermaidman.gomoku.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityOnlineJoinBinding
import com.oldmermaidman.gomoku.online.RoomCode
import com.oldmermaidman.gomoku.online.RoomForm
import com.oldmermaidman.gomoku.online.RoomJoin
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * «Войти по коду»: four cells instead of one field.
 *
 * The length of the code is part of the form — four boxes fill one by one and the
 * button unlocks on the fourth digit, so there is nothing to submit half-done. The
 * parsed result goes back to the hub, which performs the join.
 */
class OnlineJoinActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_CODE = "code"
        private const val EXTRA_COLOR = "color"

        fun intent(context: Context): Intent = Intent(context, OnlineJoinActivity::class.java)

        /** What the form answered; null means "ignore the result". */
        fun resultFrom(data: Intent?): RoomJoin? = data?.let {
            RoomForm.joinFrom(it.getStringExtra(EXTRA_CODE), it.getStringExtra(EXTRA_COLOR))
        }
    }

    private lateinit var binding: ActivityOnlineJoinBinding
    private var theme: GomokuTheme = Themes.LIGHT

    private val cells: List<EditText>
        get() = listOf(binding.etCode1, binding.etCode2, binding.etCode3, binding.etCode4)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnlineJoinBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()
        wireCells()

        binding.btnJoinBack.setOnClickListener { finish() }
        binding.btnJoinGo.setOnClickListener { answer() }
    }

    /** Each cell takes one digit and passes focus on; backspace steps back. */
    private fun wireCells() {
        // Four identical boxes are four anonymous fields to TalkBack; naming them
        // "digit 1 of 4" makes the code's length speak out loud (UI_REVIEW §7.5).
        cells.forEachIndexed { index, cell ->
            cell.contentDescription = getString(R.string.code_cell, index + 1, cells.size)
        }
        cells.forEachIndexed { index, cell ->
            cell.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (cell.text.length == 1 && index < cells.lastIndex) {
                        cells[index + 1].requestFocus()
                    }
                    binding.btnJoinGo.isEnabled = cells.all { it.text.length == 1 }
                }
            })
            cell.setOnKeyListener { _, keyCode, event ->
                if (keyCode == android.view.KeyEvent.KEYCODE_DEL &&
                    event.action == android.view.KeyEvent.ACTION_UP &&
                    cell.text.isEmpty() && index > 0
                ) {
                    cells[index - 1].requestFocus()
                    true
                } else {
                    false
                }
            }
        }
    }

    /** Sends the code back; the hub performs the join and opens the game. */
    private fun answer() {
        val code = cells.joinToString("") { it.text.toString() }
        val color = when (binding.rgJoinColor.checkedRadioButtonId) {
            R.id.rbJoinBlack -> "BLACK"
            R.id.rbJoinWhite -> "WHITE"
            else -> null // no preference: the server keeps it open for the opponent
        }
        val join = RoomForm.joinFrom(code, color) ?: return
        setResult(
            Activity.RESULT_OK,
            Intent().putExtra(EXTRA_CODE, join.code).putExtra(EXTRA_COLOR, join.color),
        )
        finish()
    }

    private fun applyTheme() {
        theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.joinTopBar.setBackgroundColor(theme.background)
        binding.tvJoinTitle.setTextColor(theme.statusText)
        binding.btnJoinBack.imageTintList = ColorStateList.valueOf(theme.statusText)
        // «Войти» is the screen's only action: filled when live, visibly dimmed until
        // the fourth digit.
        ThemeSupport.stylePrimary(binding.btnJoinGo, theme)
        // The cells are big targets, not labels: keep their text readable on both themes.
        cells.forEach { it.setTextColor(theme.statusText) }
    }
}