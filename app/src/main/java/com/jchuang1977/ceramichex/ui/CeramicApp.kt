package com.jchuang1977.ceramichex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jchuang1977.ceramichex.CeramicUiState
import com.jchuang1977.ceramichex.CeramicViewModel
import com.jchuang1977.ceramichex.GameScreen
import com.jchuang1977.ceramichex.R
import com.jchuang1977.ceramichex.game.GameState
import com.jchuang1977.ceramichex.game.Glaze
import com.jchuang1977.ceramichex.game.STEP_NANOS

@Composable
internal fun CeramicApp(model: CeramicViewModel) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val flash = remember { Animatable(0f) }
    var showRules by remember { mutableStateOf(false) }
    var seenImpact by remember { mutableStateOf(ui.feedback) }

    LaunchedEffect(ui.screen) {
        if (ui.screen != GameScreen.PLAYING) return@LaunchedEffect
        var previous = withFrameNanos { it }
        var budget = 0L
        while (true) {
            val frame = withFrameNanos { it }
            budget += (frame - previous).coerceIn(0L, STEP_NANOS * 4)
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
        if (ui.haptics) {
            val type = if (ui.clearWaves > 0) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
            haptic.performHapticFeedback(type)
        }
        if (ui.clearWaves > 0) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(420))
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
                    HomeScreen(ui, model::start, model::resume, { showRules = true }, model::toggleHaptics, shell)
                } else {
                    MatchScreen(game, ui, { flash.value }, model::rotate, model::pause, shell)
                }
            }
        }
        if (showRules) {
            RulesDialog(onClose = { showRules = false })
        }
        when (ui.screen) {
            GameScreen.PAUSED -> PauseDialog(
                model::resume, model::home, model::abandonRun, ui.haptics, model::toggleHaptics,
            )
            GameScreen.RESULT -> ui.game?.let { ResultDialog(it, ui.bestScore, model::start, model::home) }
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
    toggleHaptics: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.padding(top = 20.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Text(stringResource(R.string.intro), color = MutedInk, textAlign = TextAlign.Center)
        CeramicBoard(openingDisplay, false, { 0f }, Modifier.weight(1f).fillMaxWidth())
        Surface(shape = RoundedCornerShape(18.dp), color = Kiln, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.classic), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.best) + "  " + ui.bestScore, color = MutedInk)
            }
        }
        Spacer(Modifier.height(10.dp))
        val hasRun = ui.game != null
        Button(onClick = if (hasRun) resume else start, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
            Text(stringResource(if (hasRun) R.string.resume_game else R.string.start))
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = rules,
            colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        ) {
            Text(stringResource(R.string.rules_visual))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            HapticsToggle(ui.haptics, toggleHaptics)
        }
    }
}

@Composable
private fun HapticsToggle(enabled: Boolean, toggle: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp)
            .toggleable(value = enabled, role = Role.Switch, onValueChange = { toggle() })
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.haptics), style = MaterialTheme.typography.labelLarge)
        Switch(checked = enabled, onCheckedChange = null)
    }
}

@Composable
private fun MatchScreen(
    game: GameState,
    ui: CeramicUiState,
    flash: () -> Float,
    rotate: (Int) -> Unit,
    pause: () -> Unit,
    modifier: Modifier,
) {
    val playing = ui.screen == GameScreen.PLAYING
    Column(modifier.padding(top = 12.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.classic), style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = pause, enabled = playing, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.pause))
            }
        }
        Spacer(Modifier.height(8.dp))
        Surface(shape = RoundedCornerShape(18.dp), color = Kiln, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
                Stat(stringResource(R.string.score), game.score)
                Stat(stringResource(R.string.best), ui.bestScore)
                Stat(stringResource(R.string.level), game.level)
            }
        }
        CeramicBoard(game, playing, flash, Modifier.weight(1f).fillMaxWidth())
        Box(Modifier.fillMaxWidth().heightIn(min = 34.dp), contentAlignment = Alignment.Center) {
            if (ui.clearWaves > 1 && flash() > 0f) {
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
    haptics: Boolean,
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
                HapticsToggle(haptics, toggleHaptics)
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
private fun ResultDialog(game: GameState, best: Int, restart: () -> Unit, home: () -> Unit) {
    AlertDialog(
        onDismissRequest = home,
        title = { Text(stringResource(R.string.overflow)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.overflow_body))
                Row { Stat(stringResource(R.string.score), game.score); Stat(stringResource(R.string.best), best) }
                Text(stringResource(R.string.longest_chain, game.bestChain) + "  ·  " + stringResource(R.string.placed, game.tilesPlaced))
            }
        },
        confirmButton = { Button(onClick = restart) { Text(stringResource(R.string.retry)) } },
        dismissButton = { TextButton(onClick = home) { Text(stringResource(R.string.home)) } },
    )
}
