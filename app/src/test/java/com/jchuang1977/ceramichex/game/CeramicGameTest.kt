package com.jchuang1977.ceramichex.game

import com.jchuang1977.ceramichex.game.Glaze.CORAL
import com.jchuang1977.ceramichex.game.Glaze.INDIGO
import com.jchuang1977.ceramichex.game.Glaze.JADE
import com.jchuang1977.ceramichex.game.Glaze.OCHRE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CeramicGameTest {
    @Test
    fun clearsThreeAdjacentTilesOnOneSide() {
        val result = CeramicGame.step(scenario(mapOf(2 to listOf(JADE, JADE)), arrival(2, JADE)))

        assertEquals(emptyList<Glaze>(), result.state.stacks[2])
        assertEquals(30, result.state.score)
        assertEquals(1, result.clearWaves)
    }

    @Test
    fun matchesAcrossAdjacentSidesAtTheSameLayerIncludingWrapAround() {
        val state = scenario(mapOf(0 to listOf(JADE, JADE)), arrival(5, JADE))
        assertEquals(setOf(TilePosition(0, 0), TilePosition(0, 1), TilePosition(5, 0)),
            CeramicGame.previewMatches(state))

        val result = CeramicGame.step(state)
        assertEquals(3, result.state.tilesCleared)
        assertEquals(30, result.state.score)
    }

    @Test
    fun appliesTwistsBeforeAWorldLaneAttaches() {
        val state = scenario(mapOf(5 to listOf(JADE, JADE)), arrival(0, JADE)).copy(turns = 1)
        val result = CeramicGame.step(state)

        assertEquals(emptyList<Glaze>(), result.state.stacks[5])
        assertEquals(1, result.clearWaves)
    }

    @Test
    fun landingTogetherFormsOneClearAndOneScore() {
        val result = CeramicGame.step(scenario(mapOf(0 to listOf(JADE)), arrival(5, JADE), arrival(1, JADE)))

        assertEquals(2, result.state.tilesPlaced)
        assertEquals(3, result.state.tilesCleared)
        assertEquals(1, result.clearWaves)
        assertEquals(30, result.state.score)
    }

    @Test
    fun fallsInwardAndScoresTheSecondWaveSeparately() {
        val result = CeramicGame.step(scenario(
            mapOf(0 to listOf(JADE, JADE, CORAL, CORAL), 1 to listOf(CORAL)),
            arrival(5, JADE),
        ))

        assertEquals(2, result.clearWaves)
        assertEquals(2, result.state.bestChain)
        assertEquals(90, result.state.score)
        assertEquals(6, result.state.tilesCleared)
        assertEquals(true, result.state.stacks.all { it.isEmpty() })
    }

    @Test
    fun checksCapacityAfterClearsAndStopsWhenSixTilesRemain() {
        val full = listOf(JADE, CORAL, INDIGO, OCHRE, JADE)
        val saved = CeramicGame.step(scenario(mapOf(0 to full, 1 to full), arrival(0, JADE)))
        assertNull(saved.state.overflowSide)
        assertEquals(4, saved.state.stacks[0].size)
        assertEquals(4, saved.state.stacks[1].size)

        val failed = CeramicGame.step(scenario(mapOf(0 to full), arrival(0, CORAL)))
        assertEquals(0, failed.state.overflowSide)
        assertEquals(6, failed.state.stacks[0].size)
        assertEquals(failed.state, CeramicGame.step(failed.state).state)
    }

    @Test
    fun repeatableFromAnIdenticalMidFlightState() {
        fun play(from: GameState, frames: Int): GameState {
            var state = from
            repeat(frames) { index ->
                if (index % 43 == 0) state = state.copy(turns = state.turns + 1)
                state = CeramicGame.step(state).state
            }
            return state
        }

        val checkpoint = play(GameState(randomState = 147), 748)
        assertEquals(play(checkpoint, 390), play(checkpoint.copy(), 390))
    }

    private fun scenario(stacks: Map<Int, List<Glaze>>, vararg arrivals: IncomingTile) = GameState(
        stacks = List(SIDE_COUNT) { stacks[it].orEmpty() },
        incoming = arrivals.toList(),
        spawnIn = 30,
        randomState = 7,
    )

    private fun arrival(lane: Int, glaze: Glaze) = IncomingTile(lane, glaze, ticksLeft = 1, travelTicks = 60)
}
