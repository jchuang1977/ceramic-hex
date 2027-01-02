package com.jchuang1977.ceramichex

import com.jchuang1977.ceramichex.data.LeaderboardFailure
import com.jchuang1977.ceramichex.data.LeaderboardRepository
import com.jchuang1977.ceramichex.data.RankingBoard
import com.jchuang1977.ceramichex.game.GameMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

internal data class LeaderboardUiState(
    val consent: Boolean,
    val mode: GameMode = GameMode.CLASSIC,
    val weekly: Boolean = false,
    val board: RankingBoard? = null,
    val busy: Boolean = false,
    val status: String? = null,
    val pending: Int = 0,
    val stale: Boolean = true,
)

/** Owned by CeramicViewModel; jobs die with viewModelScope and retries stop in background. */
internal class LeaderboardController(private val repo: LeaderboardRepository, private val scope: CoroutineScope) {
    private val current = MutableStateFlow(LeaderboardUiState(repo.consent, pending = repo.pendingCount))
    val ui = current.asStateFlow()
    private var request: Job? = null
    private var sync: Job? = null
    private var foreground = false

    fun foreground(active: Boolean) {
        foreground = active
        if (active) syncPending() else { sync?.cancel(); sync = null }
    }

    fun load(mode: GameMode = current.value.mode, weekly: Boolean = current.value.weekly, force: Boolean = false) {
        request?.cancel()
        current.value = current.value.copy(mode = mode, weekly = weekly, board = repo.cached(mode, weekly), stale = true)
        if (!repo.consent) return
        request = scope.launch {
            current.value = current.value.copy(busy = true, status = null)
            try {
                val board = repo.board(mode, weekly, force)
                current.value = current.value.copy(board = board, stale = false)
            } catch (e: CancellationException) { throw e }
            catch (e: IOException) { current.value = current.value.copy(status = code(e)) }
            catch (_: org.json.JSONException) { current.value = current.value.copy(status = "invalid_response") }
            finally { if (currentCoroutineContext().isActive) current.value = current.value.copy(busy = false) }
        }
        syncPending()
    }

    fun accept() {
        repo.accept()
        current.value = current.value.copy(consent = true)
        load()
    }

    fun completeCaptcha(token: String) {
        repo.setCaptchaToken(token)
        load(force = true)
    }

    fun rename(name: String) = action {
        repo.rename(name)
        current.value = current.value.copy(board = repo.board(current.value.mode, current.value.weekly), stale = false)
    }

    fun deleteData() = action {
        sync?.cancel(); sync = null
        repo.deleteGameData()
        current.value = LeaderboardUiState(consent = false, status = "deleted")
    }

    private fun action(block: suspend () -> Unit) {
        if (current.value.busy) return
        request = scope.launch {
            current.value = current.value.copy(busy = true, status = null)
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: IOException) { current.value = current.value.copy(status = code(e)) }
            catch (_: org.json.JSONException) { current.value = current.value.copy(status = "invalid_response") }
            finally { if (currentCoroutineContext().isActive) current.value = current.value.copy(busy = false) }
        }
    }

    fun completed(mode: GameMode, score: Int) {
        try {
            if (repo.enqueue(mode, score)) current.value = current.value.copy(status = "pending")
            else current.value = current.value.copy(status = "local_only")
        } catch (e: LeaderboardFailure) { current.value = current.value.copy(status = e.code) }
        current.value = current.value.copy(pending = repo.pendingCount)
        syncPending()
    }

    fun syncPending() {
        if (!foreground || !repo.consent || repo.pendingCount == 0 || sync?.isActive == true) return
        sync = scope.launch {
            var wait = 15000L
            while (repo.pendingCount > 0) {
                try {
                    val warning = repo.sync()
                    current.value = current.value.copy(pending = repo.pendingCount, status = warning ?: "synced", stale = true)
                    return@launch
                } catch (e: CancellationException) { throw e }
                catch (e: IOException) {
                    current.value = current.value.copy(pending = repo.pendingCount, status = code(e))
                    if (e is LeaderboardFailure && e.code !in setOf("network_error", "backend_unavailable",
                            "backend_not_deployed", "rate_limited", "request_failed")) return@launch
                    delay(maxOf(wait, (e as? LeaderboardFailure)?.retryAfter?.times(1000) ?: 0) + kotlin.random.Random.nextLong(2000))
                    wait = (wait * 2).coerceAtMost(300000)
                }
                catch (_: org.json.JSONException) {
                    current.value = current.value.copy(status = "invalid_response")
                    return@launch
                }
            }
        }
    }

    private fun code(e: IOException) = (e as? LeaderboardFailure)?.code ?: "network_error"
}
