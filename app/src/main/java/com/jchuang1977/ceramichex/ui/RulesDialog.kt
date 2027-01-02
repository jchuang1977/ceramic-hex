package com.jchuang1977.ceramichex.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.jchuang1977.ceramichex.R
import com.jchuang1977.ceramichex.game.CeramicGame
import com.jchuang1977.ceramichex.game.GameState
import com.jchuang1977.ceramichex.game.Glaze
import com.jchuang1977.ceramichex.game.IncomingTile

private data class RuleExample(
    val title: Int,
    val explanation: Int,
    val before: GameState,
    val intermediate: GameState? = null,
) {
    val after = CeramicGame.step(before).state
}

private fun exampleState(stacks: Map<Int, List<Glaze>>, lane: Int): GameState = GameState(
    stacks = List(6) { stacks[it].orEmpty() },
    incoming = listOf(IncomingTile(lane, Glaze.JADE, 1, 60)),
    spawnIn = 30,
    randomState = 7,
)

private val examples = listOf(
    RuleExample(
        R.string.rule_same, R.string.rule_same_body,
        exampleState(mapOf(0 to listOf(Glaze.JADE, Glaze.JADE)), 0),
    ),
    RuleExample(
        R.string.rule_cross, R.string.rule_cross_body,
        exampleState(mapOf(0 to listOf(Glaze.JADE, Glaze.JADE)), 1),
    ),
    RuleExample(
        R.string.rule_group, R.string.rule_group_body,
        exampleState(mapOf(0 to listOf(Glaze.JADE, Glaze.JADE), 2 to listOf(Glaze.JADE)), 1),
    ),
    RuleExample(
        R.string.rule_separate, R.string.rule_separate_body,
        exampleState(mapOf(0 to listOf(Glaze.JADE, Glaze.CORAL, Glaze.JADE, Glaze.INDIGO)), 0),
    ),
    RuleExample(
        R.string.rule_chain, R.string.rule_chain_body,
        exampleState(mapOf(
            0 to listOf(Glaze.JADE, Glaze.JADE, Glaze.CORAL, Glaze.CORAL),
            1 to listOf(Glaze.CORAL),
        ), 5),
        intermediate = GameState(
            stacks = List(6) {
                when (it) {
                    0 -> listOf(Glaze.CORAL, Glaze.CORAL)
                    1 -> listOf(Glaze.CORAL)
                    else -> emptyList()
                }
            },
            score = 30,
            randomState = 7,
        ),
    ),
)

@Composable
internal fun RulesDialog(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(24.dp), color = Paper) {
            Column(Modifier.fillMaxWidth().heightIn(max = 720.dp).padding(16.dp)) {
                Text(stringResource(R.string.rules_visual), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.rules_controls), color = MutedInk,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Text(stringResource(R.string.rule_scoring), color = Teal,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    items(examples, key = { it.title }) { example -> RuleCard(example) }
                    item {
                        Text(stringResource(R.string.rule_limit), color = Terracotta,
                            modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.close))
                }
            }
        }
    }
}

@Composable
private fun RuleCard(example: RuleExample) {
    var stage by rememberSaveable { mutableIntStateOf(0) }
    val lastStage = if (example.intermediate == null) 1 else 2
    val board = when {
        stage == 0 -> example.before
        stage == 1 && example.intermediate != null -> example.intermediate
        else -> example.after
    }
    val title = stringResource(example.title)
    val explanation = stringResource(example.explanation)
    Surface(shape = RoundedCornerShape(16.dp), color = Kiln) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            CeramicBoard(
                board, preview = stage == 0, flash = { 0f },
                modifier = Modifier.fillMaxWidth().height(220.dp).semantics {
                    contentDescription = "$title。$explanation"
                },
            )
            val status = when {
                stage == 0 -> stringResource(R.string.rule_before)
                stage < lastStage -> stringResource(R.string.rule_wave, 1, board.score)
                example.after.score == 0 -> stringResource(R.string.rule_no_clear)
                else -> stringResource(R.string.rule_after, example.after.score)
            }
            Text(status, color = Teal, style = MaterialTheme.typography.labelLarge)
            Text(explanation, style = MaterialTheme.typography.bodyMedium)
            Row {
                Button(
                    onClick = { stage = if (stage == lastStage) 0 else stage + 1 },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(when {
                        stage == lastStage -> R.string.rule_reset
                        stage == 0 -> R.string.rule_show
                        else -> R.string.rule_step
                    }))
                }
            }
        }
    }
}
