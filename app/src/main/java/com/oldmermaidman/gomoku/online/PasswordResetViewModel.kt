package com.oldmermaidman.gomoku.online

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.oldmermaidman.gomoku.GomokuApp
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.net.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State of the "forgot password" screen: the first step, the code step, the success.
 *
 * The server answers the first step alike for every nickname and address — that is what
 * keeps the open endpoint from being used to find out which accounts exist — so this
 * screen always moves forward and leaves the truth to the code.
 */
data class PasswordResetUi(
    val busy: Boolean = false,
    val error: String? = null,
    /** The code was asked for: the screen shows the code and the new password. */
    val codeSent: Boolean = false,
    /** The address the code was asked for; only words for the "sent to" line. */
    val address: String = "",
    /** The password was replaced: all that is left is to sign in. */
    val done: Boolean = false,
)

/**
 * Resetting a forgotten password (the owner's item 7): ask for a code, type it back with
 * the new password. The session is gone by definition, so both calls are open — every
 * rule (nickname shape, address shape, password length) is checked here for a fast
 * answer and again by the server, which stays authoritative.
 */
class PasswordResetViewModel(app: Application) : AndroidViewModel(app) {

    private val net = (app as GomokuApp).net
    private val context = app

    private var ui = PasswordResetUi()
    private val _state = MutableLiveData(ui)
    val state: LiveData<PasswordResetUi> = _state

    /** The nickname travels from the first step to the second. */
    private var nickname = ""

    fun requestCode(rawNickname: String, rawEmail: String) {
        if (ui.busy || ui.codeSent) return
        nickname = rawNickname.trim()
        val email = rawEmail.trim()
        if (!AccountRules.nickname(nickname) || !AccountRules.email(email)) {
            ui = ui.copy(error = context.getString(R.string.error_validation))
            publish()
            return
        }

        ui = ui.copy(busy = true, error = null, address = email)
        publish()
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { net.api.requestPasswordReset(nickname, email) }
                ui = ui.copy(busy = false, codeSent = true)
            } catch (e: ApiException) {
                ui = ui.copy(busy = false, error = message(e))
            }
            publish()
        }
    }

    fun resetPassword(rawCode: String, rawPassword: String, rawRepeat: String) {
        if (ui.busy || !ui.codeSent) return
        val code = rawCode.trim()
        if (!AccountRules.code(code) ||
            !AccountRules.password(rawPassword) ||
            rawPassword != rawRepeat
        ) {
            ui = ui.copy(error = context.getString(R.string.error_validation))
            publish()
            return
        }

        ui = ui.copy(busy = true, error = null)
        publish()
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    net.api.confirmPasswordReset(nickname, code, rawPassword)
                }
                ui = ui.copy(busy = false, done = true)
            } catch (e: ApiException) {
                ui = ui.copy(busy = false, error = message(e))
            }
            publish()
        }
    }

    fun clearError() {
        if (ui.error == null) return
        ui = ui.copy(error = null)
        publish()
    }

    private fun message(e: ApiException): String = context.getString(e.error.messageRes)

    private fun publish() {
        _state.value = ui
    }
}