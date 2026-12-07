package com.oldmermaidman.gomoku.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.databinding.ActivityAccountBinding
import com.oldmermaidman.gomoku.databinding.ViewListRowBinding
import com.oldmermaidman.gomoku.online.AccountUi
import com.oldmermaidman.gomoku.online.AccountViewModel
import com.oldmermaidman.gomoku.prefs.AppSettings

/**
 * Sign-in, registration and account management (TZ §11.4).
 *
 * The screen is separate from the game for the same reason the settings screen is: a
 * dialog would interrupt play, while a full screen has room for the profile, the record,
 * the email of a password reset and the destructive actions. The dialogs here — before
 * deleting the account, before changing the email and before changing the password — are
 * all outside the game and all cost the current password.
 *
 * The chosen theme is applied programmatically, like everywhere else in the app.
 */
class AccountActivity : AppCompatActivity() {

    companion object {
        fun intent(context: Context): Intent = Intent(context, AccountActivity::class.java)

        /** Same border as the server's BCrypt limit, so the dialog cannot type past it. */
        private const val PASSWORD_MAX = 72

        /** The corner radius of the profile card and its record cells. */
        private const val PANEL_RADIUS_DP = 8f
    }

    private lateinit var binding: ActivityAccountBinding
    private val viewModel: AccountViewModel by viewModels()
    private var theme: GomokuTheme = Themes.LIGHT

    /** The address already put into the field, so a re-render never fights the typing. */
    private var appliedEmail: String? = null

    /** The last session end already reflected in the password field, so it clears once. */
    private var handledSessionEnd = 0L

    /** The error already announced; focus moves to a field once per new error. */
    private var lastError: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAccountBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyTheme()

        binding.btnAccountBack.setOnClickListener { finish() }
        binding.btnSignIn.setOnClickListener {
            viewModel.signIn(binding.etNickname.text.toString(), binding.etPassword.text.toString())
        }
        binding.btnRegister.setOnClickListener {
            viewModel.register(binding.etNickname.text.toString(), binding.etPassword.text.toString())
        }
        binding.btnForgotPassword.setOnClickListener {
            startActivity(PasswordResetActivity.intent(this))
        }
        binding.btnSignOut.setOnClickListener { viewModel.signOut() }
        binding.btnDelete.setOnClickListener { confirmDelete() }
        binding.btnSaveEmail.setOnClickListener { confirmSaveEmail() }
        binding.btnConfirmEmail.setOnClickListener {
            viewModel.confirmEmail(binding.etConfirmCode.text.toString())
        }

        // The record cells all lead to the game history: the ranked record is exactly
        // what that list shows (rating deltas included).
        val openHistory = View.OnClickListener { startActivity(OnlineHistoryActivity.intent(this)) }
        binding.cellWins.setOnClickListener(openHistory)
        binding.cellLosses.setOnClickListener(openHistory)
        binding.cellDraws.setOnClickListener(openHistory)

        buildSectionRows()
        bindPasswordRow()
        viewModel.state.observe(this) { state ->
            render(state)
            if (state.passwordChanged) {
                Toast.makeText(this, R.string.account_password_changed, Toast.LENGTH_SHORT).show()
                viewModel.consumePasswordChanged()
            }
        }

        // Bottom tabs: this screen is the Profile tab.
        binding.tabs?.let { RootTabs.bind(this, it, R.id.tabProfile) }
    }

    /**
     * The section rows (Statistics, History, Leaderboard, Blocked players) are built
     * from data: one list instead of four copies of the same markup, and the icon, the
     * title and the second line of the sample always travel together with the screen
     * they open.
     */
    private fun buildSectionRows() {
        val rows = listOf(
            SectionRow(R.drawable.ic_chart, R.string.stats_title, R.string.stats_subtitle) {
                startActivity(StatsActivity.intent(this))
            },
            SectionRow(R.drawable.ic_history, R.string.online_history, R.string.profile_history_sub) {
                startActivity(OnlineHistoryActivity.intent(this))
            },
            SectionRow(R.drawable.ic_trophy, R.string.online_leaders, R.string.profile_leaders_sub) {
                startActivity(LeaderboardActivity.intent(this))
            },
            SectionRow(R.drawable.ic_ban, R.string.blocks_title, R.string.profile_blocks_sub) {
                startActivity(OnlineBlocksActivity.intent(this))
            },
        )
        for (section in rows) {
            val row = ViewListRowBinding.inflate(layoutInflater, binding.rowsGames, false)
            bindRow(row, section.icon, section.title, section.sub, section.open)
            binding.rowsGames.addView(row.root)
        }
    }

    /** The «Password» row of the sample: change under the current password. */
    private fun bindPasswordRow() {
        binding.rowPassword?.let { row ->
            bindRow(
                row,
                R.drawable.ic_key,
                R.string.account_password,
                R.string.account_password_change,
                ::confirmChangePassword,
            )
        }
    }

    /** One navigable row: icon, title, the optional second line, chevron and the action. */
    private fun bindRow(
        row: ViewListRowBinding,
        icon: Int,
        title: Int,
        sub: Int? = null,
        open: () -> Unit,
    ) {
        row.rowIcon.setImageResource(icon)
        row.rowIcon.imageTintList = ColorStateList.valueOf(theme.statusText)
        row.rowTitle.setText(getString(title))
        row.rowTitle.setTextColor(theme.statusText)
        row.rowSub.visibility = if (sub == null) View.GONE else View.VISIBLE
        if (sub != null) {
            row.rowSub.setText(getString(sub))
            row.rowSub.setTextColor(ThemeSupport.dimmed(theme.statusText))
        }
        row.rowChevron.imageTintList = ColorStateList.valueOf(ThemeSupport.dimmed(theme.statusText))
        row.root.setOnClickListener { open() }
    }

    /** One row of [buildSectionRows]: what it shows and where it leads. */
    private class SectionRow(
        val icon: Int,
        val title: Int,
        val sub: Int?,
        val open: () -> Unit,
    )

    override fun onStart() {
        super.onStart()
        // The record changes as games finish; a returning screen re-reads it.
        viewModel.refreshProfile()
    }

    private fun render(ui: AccountUi) {
        val signedIn = ui.signedIn
        binding.groupSignedOut.visibility = if (signedIn) View.GONE else View.VISIBLE
        binding.groupSignedIn.visibility = if (signedIn) View.VISIBLE else View.GONE

        binding.tvAccountError.text = ui.error
        binding.tvAccountError.visibility = if (ui.error == null) View.GONE else View.VISIBLE

        // A rejected sign-in sends the player to the field that needs the fix,
        // once per error — not on every re-render of the same one (UI_REVIEW §7.4).
        if (ui.error != lastError) {
            lastError = ui.error
            if (ui.error != null && !signedIn) {
                val blank = binding.etNickname.text.isEmpty() || binding.etPassword.text.isEmpty()
                if (blank) {
                    (if (binding.etNickname.text.isEmpty()) binding.etNickname else binding.etPassword)
                        .requestFocus()
                }
            }
        }

        // The card and the cells carry the RANKED record: it sits next to the rating
        // and the server counts ranked games only (0.20.0). The per-level record
        // against the computer lives on the statistics screen and is not repeated.
        binding.tvProfileNick.text = ui.nickname
        binding.tvAvatar.text = avatarLetter(ui.nickname)
        binding.tvAccountRating.text = getString(
            R.string.profile_summary,
            ui.rating,
            ui.stats.wins + ui.stats.losses + ui.stats.draws,
        )
        binding.tvRankedWins.text = getString(R.string.stats_value, ui.stats.wins)
        binding.tvRankedLosses.text = getString(R.string.stats_value, ui.stats.losses)
        binding.tvRankedDraws.text = getString(R.string.stats_value, ui.stats.draws)

        forgetPassword(ui)

        renderEmail(ui)

        val enabled = !ui.busy
        binding.btnSignIn.isEnabled = enabled
        binding.btnRegister.isEnabled = enabled
        binding.btnForgotPassword.isEnabled = enabled
        binding.btnSignOut.isEnabled = enabled
        binding.btnDelete.isEnabled = enabled
        binding.btnSaveEmail.isEnabled = enabled
        binding.btnConfirmEmail.isEnabled = enabled
    }

    /**
     * The password never outlives the session it was typed for: the field is emptied when
     * a sign-in succeeds and when the session ends (sign-out, deletion, rejected refresh).
     * The nickname stays — retyping it is the annoying part, the password is the secret.
     */
    private fun forgetPassword(ui: AccountUi) {
        val ended = ui.sessionEnded != handledSessionEnd
        handledSessionEnd = ui.sessionEnded
        if ((ended || ui.signedIn) && binding.etPassword.text.isNotEmpty()) {
            binding.etPassword.setText("")
        }
    }

    /**
     * The address, the line under it and the code field: either a confirmed address,
     * or the one waiting for its code (the field the player is typing in is left alone —
     * a re-render must not overwrite what they are in the middle of writing).
     */
    private fun renderEmail(ui: AccountUi) {
        val source = ui.pendingEmail ?: ui.email
        if (source != appliedEmail) {
            appliedEmail = source
            if (!binding.etEmail.hasFocus()) {
                binding.etEmail.setText(source ?: "")
            }
        }

        when {
            ui.pendingEmail != null -> {
                binding.tvEmailState.text = getString(R.string.account_email_sent, ui.pendingEmail)
                binding.tvEmailState.visibility = View.VISIBLE
            }
            ui.email != null -> {
                binding.tvEmailState.text = getString(R.string.account_email_confirmed, ui.email)
                binding.tvEmailState.visibility = View.VISIBLE
            }
            else -> binding.tvEmailState.visibility = View.GONE
        }

        val waiting = ui.pendingEmail != null
        binding.etConfirmCode.visibility = if (waiting) View.VISIBLE else View.GONE
        binding.btnConfirmEmail.visibility = if (waiting) View.VISIBLE else View.GONE
    }

    /**
     * Deletes the account only after the password is typed again: the server requires
     * it anyway, and a destructive action deserves one deliberate step.
     */
    private fun confirmDelete() {
        val dialogContext = ThemeSupport.dialogContext(this, theme)
        val password = EditText(dialogContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.account_delete_password)
            ThemeSupport.styleField(this, theme)
        }

        val dialog = AlertDialog.Builder(dialogContext)
            .setTitle(R.string.account_delete_title)
            .setMessage(R.string.account_delete_message)
            .setView(password)
            .setPositiveButton(R.string.account_delete_confirm) { _, _ ->
                viewModel.deleteAccount(password.text.toString())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        ThemeSupport.styleDialog(dialog, theme)
    }

    /**
 * Changing the address costs the current password: the address is where the reset code
 * goes, so a stolen session alone must not be enough to redirect one (the owner's rule).
 */
    private fun confirmSaveEmail() {
        val dialogContext = ThemeSupport.dialogContext(this, theme)
        val password = EditText(dialogContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.account_current_password)
            ThemeSupport.styleField(this, theme)
        }

        val dialog = AlertDialog.Builder(dialogContext)
            .setTitle(R.string.account_email_save)
            .setMessage(R.string.account_email_password_note)
            .setView(password)
            .setPositiveButton(R.string.account_email_save) { _, _ ->
                viewModel.saveEmail(binding.etEmail.text.toString(), password.text.toString())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        ThemeSupport.styleDialog(dialog, theme)
    }

    /**
     * Changing the password costs the current one — the server re-checks it, and a
     * stolen session alone must not let anybody lock the owner out. The dialog keeps
     * both fields in one panel, like the email change next to it.
     */
    private fun confirmChangePassword() {
        val dialogContext = ThemeSupport.dialogContext(this, theme)
        val density = resources.displayMetrics.density
        val inset = (20 * density).toInt()

        val current = EditText(dialogContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.account_current_password)
            filters = arrayOf(InputFilter.LengthFilter(PASSWORD_MAX))
            ThemeSupport.styleField(this, theme)
        }
        val next = EditText(dialogContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.reset_new_password)
            filters = arrayOf(InputFilter.LengthFilter(PASSWORD_MAX))
            ThemeSupport.styleField(this, theme)
        }
        val fields = LinearLayout(dialogContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(inset, inset / 2, inset, 0)
            addView(current)
            addView(next)
        }

        val dialog = AlertDialog.Builder(dialogContext)
            .setTitle(R.string.account_password_change)
            .setMessage(R.string.account_password_change_note)
            .setView(fields)
            .setPositiveButton(R.string.account_password_change) { _, _ ->
                viewModel.changePassword(current.text.toString(), next.text.toString())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        ThemeSupport.styleDialog(dialog, theme)
    }

    private fun applyTheme() {
        theme = Themes.byId(AppSettings(this).theme)
        ThemeSupport.applySystemBarInsets(binding.root)
        ThemeSupport.applyWindow(this, binding.root, theme)
        ThemeSupport.tintHierarchy(binding.root, theme)

        binding.accountTopBar.setBackgroundColor(theme.background)
        binding.tvAccountTitle.setTextColor(theme.statusText)
        binding.tvAccountError.setTextColor(theme.timeLow)
        binding.btnAccountBack.imageTintList = ColorStateList.valueOf(theme.statusText)

        // The card and the three record cells read as tiles of the panel colour.
        val density = resources.displayMetrics.density
        binding.cardProfile.background = ThemeSupport.rounded(theme, density, PANEL_RADIUS_DP)
        binding.cellWins.background = ThemeSupport.rounded(theme, density, PANEL_RADIUS_DP)
        binding.cellLosses.background = ThemeSupport.rounded(theme, density, PANEL_RADIUS_DP)
        binding.cellDraws.background = ThemeSupport.rounded(theme, density, PANEL_RADIUS_DP)

        binding.tvAvatar.setBackgroundColor(
            ThemeSupport.dimmed(theme.accent, 40)
        )
        binding.tvAvatar.setTextColor(theme.accentText)
        binding.tvProfileNick.setTextColor(theme.statusText)
        binding.tvAccountRating.setTextColor(ThemeSupport.dimmed(theme.statusText))
        binding.tvRankedLabel.setTextColor(ThemeSupport.dimmed(theme.statusText))
        binding.tvRankedWins.setTextColor(theme.statusText)
        binding.tvRankedLosses.setTextColor(theme.statusText)
        binding.tvRankedDraws.setTextColor(theme.statusText)
        binding.capWins.setTextColor(ThemeSupport.dimmed(theme.statusText))
        binding.capLosses.setTextColor(ThemeSupport.dimmed(theme.statusText))
        binding.capDraws.setTextColor(ThemeSupport.dimmed(theme.statusText))

        // Deleting the account is the one red action on the screen.
        ThemeSupport.styleDanger(binding.btnDelete, theme)

        binding.tabs?.let { RootTabs.apply(it, R.id.tabProfile, theme) }
    }
}