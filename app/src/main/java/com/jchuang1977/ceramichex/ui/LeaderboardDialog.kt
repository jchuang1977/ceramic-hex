package com.jchuang1977.ceramichex.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jchuang1977.ceramichex.LeaderboardController
import com.jchuang1977.ceramichex.LeaderboardUiState
import com.jchuang1977.ceramichex.R
import com.jchuang1977.ceramichex.game.GameMode

@Composable
internal fun LeaderboardDialog(state: LeaderboardUiState, actions: LeaderboardController, close: () -> Unit) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var showCaptcha by rememberSaveable { mutableStateOf(false) }
    val captchaUrl = stringResource(R.string.leaderboard_captcha_url)
    var name by rememberSaveable(state.board?.name) { mutableStateOf(state.board?.name.orEmpty()) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.ranking_title), Modifier.weight(1f).padding(vertical = 14.dp),
                        style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = close) { Text(stringResource(R.string.close)) }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!state.consent) {
                        item {
                            Text(stringResource(R.string.ranking_consent))
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = actions::accept, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.ranking_accept))
                            }
                        }
                    } else {
                        item {
                            Text(stringResource(R.string.ranking_visitor_notice), style = MaterialTheme.typography.bodySmall)
                            Text(stringResource(R.string.ranking_basic_notice), style = MaterialTheme.typography.bodySmall, color = MutedInk)
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GameMode.entries.forEach { mode ->
                                    FilterChip(selected = state.mode == mode,
                                        onClick = { actions.load(mode = mode) }, enabled = !state.busy,
                                        label = { Text(stringResource(if (mode == GameMode.SPRINT) R.string.sprint else R.string.classic)) })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !state.weekly, onClick = { actions.load(weekly = false) },
                                    enabled = !state.busy, label = { Text(stringResource(R.string.ranking_all_time)) })
                                FilterChip(selected = state.weekly, onClick = { actions.load(weekly = true) },
                                    enabled = !state.busy, label = { Text(stringResource(R.string.ranking_weekly)) })
                            }
                            Text(stringResource(R.string.ranking_week_notice), style = MaterialTheme.typography.bodySmall)
                        }
                        item {
                            if (state.busy) CircularProgressIndicator()
                            state.status?.let { Text(stringResource(rankingStatus(it)), color = Terracotta) }
                            if (state.status in setOf("captcha_failed", "captcha_required") &&
                                captchaUrl.startsWith("https://")) {
                                Button(onClick = { showCaptcha = true }) { Text(stringResource(R.string.ranking_verify)) }
                            }
                            if (state.pending > 0) Text(stringResource(R.string.ranking_pending_count, state.pending))
                            TextButton(onClick = { actions.load(force = true); actions.syncPending() }, enabled = !state.busy) {
                                Text(stringResource(R.string.ranking_refresh))
                            }
                        }
                        state.board?.let { board ->
                            item {
                                OutlinedTextField(value = name, onValueChange = { if (it.length <= 128) name = it },
                                    label = { Text(stringResource(R.string.ranking_player_name)) }, singleLine = true,
                                    modifier = Modifier.fillMaxWidth(), enabled = !state.busy)
                                Text(stringResource(R.string.ranking_name_hint), style = MaterialTheme.typography.bodySmall)
                                Text(stringResource(R.string.ranking_player_id, board.publicId.take(8)), style = MaterialTheme.typography.labelSmall)
                                TextButton(onClick = { actions.rename(name) }, enabled = !state.busy && name != board.name) {
                                    Text(stringResource(R.string.ranking_save_name))
                                }
                            }
                            item {
                                Surface(color = Kiln, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (board.myRank == null) stringResource(R.string.ranking_unranked)
                                        else stringResource(R.string.ranking_my_rank, board.myRank, board.myScore ?: 0),
                                        Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
                                }
                                Text(stringResource(if (state.stale) R.string.ranking_cached else R.string.ranking_updated,
                                    board.updatedAt), style = MaterialTheme.typography.bodySmall)
                            }
                            if (board.entries.isEmpty()) item { Text(stringResource(R.string.ranking_empty)) }
                            items(board.entries, key = { it.id }) { entry ->
                                Surface(color = if (entry.id == board.publicId) Kiln else Paper) {
                                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(entry.rank.toString(), style = MaterialTheme.typography.titleMedium)
                                        Text(entry.name, Modifier.weight(1f))
                                        Text(entry.score.toString())
                                    }
                                }
                            }
                        }
                        item {
                            Text(stringResource(R.string.ranking_retention), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { confirmDelete = true }, enabled = !state.busy) {
                                Text(stringResource(R.string.ranking_delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
        if (confirmDelete) AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.ranking_delete)) },
            text = { Text(stringResource(R.string.ranking_delete_notice)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; actions.deleteData() }) {
                Text(stringResource(R.string.ranking_delete))
            } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.ranking_cancel)) } },
        )
        if (showCaptcha) CaptchaDialog(captchaUrl, { showCaptcha = false }) {
            showCaptcha = false
            actions.completeCaptcha(it)
        }
    }
}

internal fun rankingStatus(code: String): Int = when (code) {
    "pending" -> R.string.ranking_pending
    "synced" -> R.string.ranking_synced
    "local_only" -> R.string.ranking_local_only
    "backend_not_deployed", "backend_unavailable" -> R.string.ranking_backend_unavailable
    "anonymous_provider_disabled", "signup_disabled" -> R.string.ranking_auth_disabled
    "captcha_failed", "captcha_required" -> R.string.ranking_captcha_required
    "invalid_name" -> R.string.ranking_invalid_name
    "name_cooldown" -> R.string.ranking_name_cooldown
    "rate_limited", "over_request_rate_limit" -> R.string.ranking_rate_limited
    "unauthorized", "session_unavailable", "identity_changed", "invalid_refresh_token", "refresh_token_not_found" -> R.string.ranking_identity_error
    "invalid_score", "match_conflict", "blocked" -> R.string.ranking_score_rejected
    "match_expired" -> R.string.ranking_expired
    "unsupported_rules", "game_unavailable" -> R.string.ranking_unsupported
    "queue_full", "storage_failed" -> R.string.ranking_storage_error
    "deleted" -> R.string.ranking_deleted
    else -> R.string.ranking_network_error
}
