package com.oldmermaidman.gomoku.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.oldmermaidman.gomoku.R

/**
 * Passing the room code on: the same two taps in the online hub and in the game's
 * «Ещё» panel (the sample in samples/gomoku-ui-sample.html). Typing four digits by
 * hand into a messenger is exactly the friction the code exists to avoid.
 */
object CodeShare {

    /** Puts the code on the clipboard and says so; [code] must already be validated. */
    fun copy(context: Context, code: String) {
        if (code.isEmpty()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.online_code), code))
        Toast.makeText(context, context.getString(R.string.code_copied, code), Toast.LENGTH_SHORT).show()
    }

    /** Opens the system share sheet with «Гомоку: код комнаты 4821» as the message. */
    fun share(context: Context, code: String) {
        if (code.isEmpty()) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.online_share_text, code))
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share)))
    }
}