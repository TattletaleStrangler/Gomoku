package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityPasswordResetBinding
import com.oldmermaidman.gomoku.online.PasswordResetUi
import com.oldmermaidman.gomoku.online.PasswordResetViewModel
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * Resetting a forgotten password, opened from the sign-in form of the account screen
 * (the owner's item 7): nickname and address → the code from the letter → the new
 * password.
 *
 * The screen is separate for the same reason as the others: a full screen has room for
 * three steps and their errors, and no dialog interrupts anything — there is no game
 * behind it.
 */
class PasswordResetActivity : AppCompatActivity() {

    companion object {
        fun intent(context: Context): Intent = Intent(context, PasswordResetActivity::class.java)
    }

    private lateinit var binding: ActivityPasswordResetBinding
    private val viewModel: PasswordResetViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPasswordResetBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()

        binding.btnResetBack.setOnClickListener { finish() }
        binding.btnRequestCode.setOnClickListener {
            viewModel.requestCode(
                binding.etResetNickname.text.toString(),
                binding.etResetEmail.text.toString(),
            )
        }
        binding.btnDoReset.setOnClickListener {
            viewModel.resetPassword(
                binding.etResetCode.text.toString(),
                binding.etResetPassword.text.toString(),
                binding.etResetPasswordAgain.text.toString(),
            )
        }
        // The password is replaced: back to the sign-in form of the account screen.
        binding.btnResetSignIn.setOnClickListener { finish() }

        viewModel.state.observe(this) { render(it) }
    }

    private fun render(ui: PasswordResetUi) {
        binding.tvResetError.text = ui.error
        binding.tvResetError.visibility = if (ui.error == null) View.GONE else View.VISIBLE

        binding.groupStep1.visibility = if (ui.done) View.GONE else View.VISIBLE
        binding.groupStep2.visibility =
            if (ui.codeSent && !ui.done) View.VISIBLE else View.GONE
        binding.groupDone.visibility = if (ui.done) View.VISIBLE else View.GONE

        // "If the pair matches, the code is on its way": the answer of the open endpoint
        // says nothing about the account, and neither does this line.
        binding.tvResetSent.text = getString(R.string.reset_sent, ui.address)

        val enabled = !ui.busy
        binding.btnRequestCode.isEnabled = enabled
        binding.btnDoReset.isEnabled = enabled
    }

    private fun applyTheme() {
        val theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.resetTopBar.setBackgroundColor(theme.background)
        binding.tvResetTitle.setTextColor(theme.statusText)
        binding.tvResetError.setTextColor(theme.timeLow)
        binding.btnResetBack.imageTintList = ColorStateList.valueOf(theme.statusText)
    }
}