package com.jchuang1977.ceramichex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jchuang1977.ceramichex.CeramicUiState
import com.jchuang1977.ceramichex.CeramicViewModel
import com.jchuang1977.ceramichex.GameScreen
import com.jchuang1977.ceramichex.R
import com.jchuang1977.ceramichex.game.GameState
import com.jchuang1977.ceramichex.game.GameMode
import com.jchuang1977.ceramichex.game.Glaze
import com.jchuang1977.ceramichex.game.STEP_NANOS
import kotlinx.coroutines.delay

@Composable
internal fun CeramicApp(model: CeramicViewModel) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val ranking by model.leaderboard.ui.collectAsStateWithLifecycle()
    var showLeaderboard by rememberSaveable { mutableStateOf(false) }
    val flash = remember { Animatable(0f) }
    var showRules by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showPenalty by remember { mutableStateOf(false) }
    var seenImpact by remember { mutableStateOf(ui.feedback) }

    LaunchedEffect(ui.screen) {
        if (ui.screen != GameScreen.PLAYING) return@LaunchedEffect
        var previous = withFrameNanos { it }
        var budget = 0L
        while (true) {
            val frame = withFrameNanos { it }
            budget += (frame - previous).coerceAtLeast(0L)
            previous = frame
            while (budget >= STEP_NANOS) {
                model.tick()
                budget -= STEP_NANOS
            }
        }
    }

    LaunchedEffect(ui.feedback) {
        if (ui.feedback == seenImpact) return@LaunchedEffect
        seenImpact = ui.feedback
        if (ui.clearWaves > 0) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(420))
        }
    }

    LaunchedEffect(ui.penaltyNotice) {
        showPenalty = ui.penaltyNotice > 0
        if (showPenalty) {
            delay(1600)
            showPenalty = false
        }
    }

    BackHandler(ui.screen == GameScreen.PLAYING) { model.pause() }
    BackHandler(ui.screen == GameScreen.PAUSED || ui.screen == GameScreen.RESULT) { model.home() }

    CeramicTheme {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                val shell = Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 18.dp)
                val game = ui.game
                if (ui.screen == GameScreen.HOME || game == null) {
                    HomeScreen(ui, model::start, model::resume, { showRules = true },
                        { showSettings = true }, {
                            showLeaderboard = true
                            model.leaderboard.load(mode = ui.mode)
                        }, model::selectMode, shell)
                } else {
                    MatchScreen(game, ui, { flash.value }, showPenalty, model::rotate, model::pause, shell)
                }
            }
        }
        if (showRules) {
            RulesDialog(onClose = { showRules = false })
        }
        if (showLeaderboard) LeaderboardDialog(ranking, model.leaderboard) { showLeaderboard = false }
        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                title = { Text(stringResource(R.string.feedback_settings)) },
                text = { FeedbackOptions(ui, model::toggleMusic, model::toggleSound, model::toggleHaptics) },
                confirmButton = {
                    TextButton(onClick = { showSettings = false }) { Text(stringResource(R.string.close)) }
                },
            )
        }
        when (ui.screen) {
            GameScreen.PAUSED -> PauseDialog(
                model::resume, model::home, model::abandonRun, ui,
                model::toggleMusic, model::toggleSound, model::toggleHaptics,
            )
            GameScreen.RESULT -> ui.game?.let {
                ResultDialog(it, if (it.mode == GameMode.SPRINT) ui.sprintBestScore else ui.bestScore,
                    model::start, model::home, ranking.status)
            }
            else -> Unit
        }
    }
}

private val openingDisplay = GameState(
    stacks = listOf(
        listOf(Glaze.JADE, Glaze.JADE), listOf(Glaze.OCHRE),
        listOf(Glaze.PLUM), listOf(Glaze.OCHRE, Glaze.INDIGO),
        listOf(Glaze.CORAL), listOf(Glaze.INDIGO, Glaze.CORAL, Glaze.CORAL),
    ),
    randomState = 0,
)

@Composable
private fun HomeScreen(
    ui: CeramicUiState,
    start: () -> Unit,
    resume: () -> Unit,
    rules: () -> Unit,
    settings: () -> Unit,
    leaderboard: () -> Unit,
    selectMode: (GameMode) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.padding(top = 20.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.english_name),
            style = MaterialTheme.typography.titleMedium,
            color = Teal,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        CeramicBoard(openingDisplay, false, { 0f }, Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameMode.entries.forEach { mode ->
                val isSelected = ui.mode == mode
                Button(
                    onClick = { selectMode(mode) },
                    enabled = ui.game == null,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) Teal else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else Teal,
                    ),
                    border = BorderStroke(1.dp, Teal),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                        .semantics { selected = isSelected },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            stringResource(if (mode == GameMode.SPRINT) R.string.sprint else R.string.classic),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            stringResource(if (isSelected) R.string.mode_selected else R.string.mode_select),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
        if (ui.game != null) {
            Text(stringResource(R.string.mode_locked), color = MutedInk, style = MaterialTheme.typography.bodySmall)
        }
        // Measure both descriptions to keep the board size stable at any text scale.
        Box(Modifier.fillMaxWidth()) {
            GameMode.entries.forEach { mode ->
                val visible = ui.mode == mode
                Text(
                    stringResource(if (mode == GameMode.SPRINT) R.string.sprint_rules else R.string.classic_rules),
                    color = MutedInk,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.alpha(if (visible) 1f else 0f)
                        .then(if (visible) Modifier else Modifier.clearAndSetSemantics {}),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.best) + "  " +
                    if (ui.mode == GameMode.SPRINT) ui.sprintBestScore else ui.bestScore,
                color = MutedInk,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = leaderboard, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.ranking_title))
            }
            TextButton(onClick = settings, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.feedback_settings))
            }
        }
        val hasRun = ui.game != null
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = if (hasRun) resume else start,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(stringResource(if (hasRun) R.string.resume_game else R.string.start))
            }
            Button(
                onClick = rules,
                colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.rules_visual))
            }
        }
    }
}

@Composable
private fun FeedbackToggle(label: String, enabled: Boolean, toggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = enabled, role = Role.Switch, onValueChange = { toggle() })
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = null)
    }
}

@Composable
private fun FeedbackOptions(ui: CeramicUiState, music: () -> Unit, sound: () -> Unit, haptics: () -> Unit) {
    Column {
        FeedbackToggle(stringResource(R.string.music), ui.music, music)
        FeedbackToggle(stringResource(R.string.sound), ui.sound, sound)
        FeedbackToggle(stringResource(R.string.haptics), ui.haptics, haptics)
    }
}

@Composable
private fun MatchScreen(
    game: GameState,
    ui: CeramicUiState,
    flash: () -> Float,
    showPenalty: Boolean,
    rotate: (Int) -> Unit,
    pause: () -> Unit,
    modifier: Modifier,
) {
    val playing = ui.screen == GameScreen.PLAYING
    Column(modifier.padding(top = 12.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (game.mode == GameMode.SPRINT) R.string.sprint else R.string.classic),
                style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = pause, enabled = playing, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.pause))
            }
        }
        Spacer(Modifier.height(8.dp))
        Surface(shape = RoundedCornerShape(18.dp), color = Kiln, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
                Stat(stringResource(R.string.score), game.score)
                Stat(stringResource(R.string.best), if (game.mode == GameMode.SPRINT) ui.sprintBestScore else ui.bestScore)
                if (game.mode == GameMode.SPRINT) {
                    Stat(stringResource(R.string.seconds_left), (game.ticksRemaining + 49) / 50)
                } else {
                    Stat(stringResource(R.string.level), game.level)
                }
            }
        }
        CeramicBoard(
            game, playing, flash,
            Modifier.weight(1f).fillMaxWidth().pointerInput(playing) {
                if (playing) detectBoardRotation(rotate)
            },
        )
        Box(Modifier.fillMaxWidth().heightIn(min = 34.dp), contentAlignment = Alignment.Center) {
            if (showPenalty) {
                Text(stringResource(R.string.sprint_penalty), color = Terracotta,
                    style = MaterialTheme.typography.titleMedium)
            } else if (ui.clearWaves > 1 && flash() > 0f) {
                Text(stringResource(R.string.chain, ui.clearWaves), color = Terracotta, style = MaterialTheme.typography.titleMedium)
            } else {
                Text(stringResource(R.string.boards_help), color = MutedInk, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RotateButton(-1, playing, rotate)
            RotateButton(1, playing, rotate)
        }
    }
}

@Composable
private fun RowScope.Stat(label: String, value: Int) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MutedInk, style = MaterialTheme.typography.labelLarge)
        Text(value.toString(), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun RowScope.RotateButton(direction: Int, enabled: Boolean, action: (Int) -> Unit) {
    Button(
        onClick = { action(direction) },
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.weight(1f).heightIn(min = 58.dp),
    ) {
        val color = MaterialTheme.colorScheme.onPrimary.copy(alpha = if (enabled) 1f else 0.55f)
        Canvas(Modifier.size(19.dp)) {
            scale(scaleX = direction.toFloat(), scaleY = 1f) {
                val stroke = size.width * 0.11f
                drawArc(color, -90f, 285f, false,
                    topLeft = Offset(size.width * 0.15f, size.height * 0.15f),
                    size = Size(size.width * 0.7f, size.height * 0.7f),
                    style = Stroke(stroke, cap = StrokeCap.Round))
                val end = Offset(size.width * 0.21f, size.height * 0.40f)
                drawLine(color, end, Offset(size.width * 0.12f, size.height * 0.65f), stroke, StrokeCap.Round)
                drawLine(color, end, Offset(size.width * 0.45f, size.height * 0.54f), stroke, StrokeCap.Round)
            }
        }
        Text(stringResource(if (direction < 0) R.string.left else R.string.right), Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun PauseDialog(
    resume: () -> Unit,
    home: () -> Unit,
    abandonRun: () -> Unit,
    ui: CeramicUiState,
    toggleMusic: () -> Unit,
    toggleSound: () -> Unit,
    toggleHaptics: () -> Unit,
) {
    var confirmAbandon by rememberSaveable { mutableStateOf(false) }
    if (confirmAbandon) {
        AlertDialog(
            onDismissRequest = { confirmAbandon = false },
            title = { Text(stringResource(R.string.abandon_run_title)) },
            text = { Text(stringResource(R.string.abandon_run_body)) },
            confirmButton = {
                TextButton(onClick = abandonRun) {
                    Text(stringResource(R.string.abandon_run), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAbandon = false }) {
                    Text(stringResource(R.string.keep_run))
                }
            },
        )
        return
    }
    AlertDialog(
        onDismissRequest = home,
        title = { Text(stringResource(R.string.paused)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.paused_body))
                FeedbackOptions(ui, toggleMusic, toggleSound, toggleHaptics)
                TextButton(onClick = { confirmAbandon = true }) {
                    Text(stringResource(R.string.abandon_run), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { Button(onClick = resume) { Text(stringResource(R.string.resume_game)) } },
        dismissButton = { TextButton(onClick = home) { Text(stringResource(R.string.home)) } },
    )
}

@Composable
private fun ResultDialog(game: GameState, best: Int, restart: () -> Unit, home: () -> Unit, rankingStatus: String?) {
    AlertDialog(
        onDismissRequest = home,
        title = { Text(stringResource(if (game.mode == GameMode.SPRINT) R.string.time_up else R.string.overflow)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (game.mode == GameMode.SPRINT) R.string.sprint_result else R.string.overflow_body))
                Row { Stat(stringResource(R.string.score), game.score); Stat(stringResource(R.string.best), best) }
                Text(stringResource(R.string.longest_chain, game.bestChain) + "  ·  " + stringResource(R.string.placed, game.tilesPlaced))
                if (game.mode == GameMode.SPRINT) Text(stringResource(R.string.sprint_overflows, game.overflows))
                rankingStatus?.let { Text(stringResource(com.jchuang1977.ceramichex.ui.rankingStatus(it)),
                    style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { Button(onClick = restart) { Text(stringResource(R.string.retry)) } },
        dismissButton = { TextButton(onClick = home) { Text(stringResource(R.string.home)) } },
    )
}
