package com.oldmermaidman.gomoku.online

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.oldmermaidman.gomoku.GomokuApp
import com.oldmermaidman.gomoku.R
import com.oldmermaidman.gomoku.net.ApiError
import com.oldmermaidman.gomoku.net.ApiException
import com.oldmermaidman.gomoku.net.dto.LobbyGameDto
import com.oldmermaidman.gomoku.prefs.OnlineStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** State of the open-games screen: the rows, the chosen filters and the last failure. */
data class LobbyUi(
    val signedIn: Boolean = false,
    /** Public rooms waiting for an opponent, oldest first. */
    val rows: List<LobbyGameDto> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /** The filters of the last search — what the collapsed bar shows. */
    val filters: LobbyFilters = LobbyFilters(),
    /** One-shot signal: the room was joined, open the game it became. */
    val joinedGameId: String? = null,
)

/**
 * The open-games screen (the owner's item 12): a list of the public rooms with three
 * filters — rule, time control and the colour the creator took.
 *
 * The screen loads on every appearance and after «Apply», and a failed join that says
 * "you already have a game" opens that game instead of complaining about it, exactly
 * like the room screen does.
 */
class OnlineLobbyViewModel(app: Application) : AndroidViewModel(app) {

    private val net = (app as GomokuApp).net
    private val context = app
    private val store = OnlineStateStore(app)

    private var ui = LobbyUi()
    private val _state = MutableLiveData(ui)
    val state: LiveData<LobbyUi> = _state

    init {
        ui = ui.copy(signedIn = net.tokens.hasSession())
        publish()
        refresh()
    }

    /** Reloads the rows with the filters that are currently applied. */
    fun refresh() {
        if (!ui.signedIn) {
            ui = ui.copy(loading = false, error = context.getString(R.string.online_signed_out))
            publish()
            return
        }
        if (ui.loading) return
        ui = ui.copy(loading = true, error = null)
        publish()

        viewModelScope.launch {
            try {
                val filters = ui.filters
                val rows = withContext(Dispatchers.IO) {
                    net.api.lobby(filters.rule, filters.timeControl, filters.color)
                }
                ui = ui.copy(rows = rows, loading = false, error = null)
            } catch (e: ApiException) {
                ui = ui.copy(loading = false, error = context.getString(e.error.messageRes))
            }
            publish()
        }
    }

    /** The new filters are applied and the list is searched again at once. */
    fun applyFilters(filters: LobbyFilters) {
        ui = ui.copy(filters = filters)
        refresh()
    }

    /** Walks into a waiting room; the game opens with the id reported here. */
    fun join(row: LobbyGameDto) {
        if (ui.loading) return
        ui = ui.copy(loading = true, error = null)
        publish()

        viewModelScope.launch {
            try {
                val game = withContext(Dispatchers.IO) { net.api.joinGame(row.code) }
                store.save(game.gameId, game.code)
                ui = ui.copy(loading = false, joinedGameId = game.gameId)
                publish()
            } catch (e: ApiException) {
                handleJoinFailure(e)
            }
        }
    }

    /** The screen has opened the game it was asked to; forget the request. */
    fun consumeJoined() {
        if (ui.joinedGameId == null) return
        ui = ui.copy(joinedGameId = null)
        publish()
    }

    // ---- internals --------------------------------------------------------

    /**
     * The one failure worth recovering from: the player already has a game, and the
     * server says which. That game is opened instead of the error being shown.
     */
    private suspend fun handleJoinFailure(e: ApiException) {
        if (e.error == ApiError.ACTIVE_GAME_EXISTS) {
            val id = e.details?.get("gameId")?.jsonPrimitive?.contentOrNull
            if (id != null) {
                ui = ui.copy(loading = false, joinedGameId = id)
                publish()
                return
            }
        }
        ui = ui.copy(loading = false, error = context.getString(e.error.messageRes))
        publish()
    }

    private fun publish() {
        _state.value = ui
    }
}