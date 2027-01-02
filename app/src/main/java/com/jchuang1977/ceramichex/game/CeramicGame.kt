package com.jchuang1977.ceramichex.game

internal const val SIDE_COUNT = 6
internal const val CAPACITY = 5
internal const val STEP_NANOS = 20_000_000L
internal const val SPRINT_TICKS = 3_000
internal const val OVERFLOW_PENALTY_TICKS = 250

internal enum class GameMode { CLASSIC, SPRINT }

internal enum class Glaze { JADE, CORAL, INDIGO, OCHRE, PLUM }

internal data class TilePosition(val side: Int, val layer: Int)

internal data class IncomingTile(
    val lane: Int,
    val glaze: Glaze,
    val ticksLeft: Int,
    val travelTicks: Int,
)

internal data class GameState(
    val stacks: List<List<Glaze>> = List(SIDE_COUNT) { emptyList() },
    val incoming: List<IncomingTile> = emptyList(),
    val turns: Int = 0,
    val score: Int = 0,
    val tilesPlaced: Int = 0,
    val tilesCleared: Int = 0,
    val bestChain: Int = 0,
    val spawnIn: Int = 1,
    val spawned: Int = 0,
    val randomState: Int,
    val overflowSide: Int? = null,
    val mode: GameMode = GameMode.CLASSIC,
    val ticksRemaining: Int = SPRINT_TICKS,
    val overflows: Int = 0,
) {
    val level: Int get() = 1 + tilesCleared / 12
    val finished: Boolean get() = if (mode == GameMode.SPRINT) ticksRemaining == 0 else overflowSide != null
    fun sideFor(lane: Int): Int = Math.floorMod(lane - turns, SIDE_COUNT)
}

internal data class StepResult(
    val state: GameState,
    val landed: Boolean = false,
    val clearWaves: Int = 0,
    val overflowed: Boolean = false,
)

internal object CeramicGame {
    fun step(state: GameState): StepResult {
        if (state.finished) return StepResult(state)

        val moving = state.incoming.map { it.copy(ticksLeft = it.ticksLeft - 1) }
        val (arrivals, remaining) = moving.partition { it.ticksLeft == 0 }
        var next = state.copy(
            incoming = remaining,
            spawnIn = state.spawnIn - 1,
            ticksRemaining = if (state.mode == GameMode.SPRINT) state.ticksRemaining - 1 else state.ticksRemaining,
        )
        var waves = 0

        if (arrivals.isNotEmpty()) {
            val stacks = withArrivals(state, arrivals)
            var points = 0
            var cleared = 0
            var matches = matchingTiles(stacks)
            while (matches.isNotEmpty()) {
                waves++
                points += 10 * matches.size * waves
                cleared += matches.size
                stacks.forEachIndexed { side, stack ->
                    for (layer in stack.lastIndex downTo 0) {
                        if (TilePosition(side, layer) in matches) stack.removeAt(layer)
                    }
                }
                matches = matchingTiles(stacks)
            }
            next = next.copy(
                stacks = stacks,
                score = state.score + points,
                tilesPlaced = state.tilesPlaced + arrivals.size,
                tilesCleared = state.tilesCleared + cleared,
                bestChain = maxOf(state.bestChain, waves),
                overflowSide = stacks.indexOfFirst { it.size > CAPACITY }.takeIf { it >= 0 },
            )
        }

        val overflowed = next.overflowSide != null
        if (overflowed && next.mode == GameMode.SPRINT) {
            next = next.copy(
                stacks = List(SIDE_COUNT) { emptyList() },
                incoming = emptyList(),
                spawned = next.tilesPlaced,
                spawnIn = 1,
                overflowSide = null,
                overflows = next.overflows + 1,
                ticksRemaining = (next.ticksRemaining - OVERFLOW_PENALTY_TICKS).coerceAtLeast(0),
            )
        }
        if (!next.finished && next.spawnIn <= 0) next = spawn(next)
        return StepResult(next, arrivals.isNotEmpty(), waves, overflowed)
    }

    fun previewMatches(state: GameState): Set<TilePosition> {
        val firstArrival = state.incoming.minOfOrNull { it.ticksLeft } ?: return emptySet()
        val arrivals = state.incoming.filter { it.ticksLeft == firstArrival }
        return matchingTiles(withArrivals(state, arrivals))
    }

    private fun withArrivals(
        state: GameState,
        arrivals: List<IncomingTile>,
    ): List<MutableList<Glaze>> {
        val stacks = state.stacks.map { it.toMutableList() }
        for (tile in arrivals.sortedBy { it.lane }) {
            stacks[state.sideFor(tile.lane)].add(tile.glaze)
        }
        return stacks
    }

    private fun matchingTiles(stacks: List<List<Glaze>>): Set<TilePosition> {
        val visited = mutableSetOf<TilePosition>()
        val matches = mutableSetOf<TilePosition>()
        stacks.forEachIndexed { side, stack ->
            stack.forEachIndexed cell@{ layer, glaze ->
                val start = TilePosition(side, layer)
                if (!visited.add(start)) return@cell
                val connected = mutableListOf(start)
                var cursor = 0
                while (cursor < connected.size) {
                    val position = connected[cursor++]
                    val neighbors = listOf(
                        position.copy(layer = position.layer - 1),
                        position.copy(layer = position.layer + 1),
                        position.copy(side = Math.floorMod(position.side - 1, SIDE_COUNT)),
                        position.copy(side = (position.side + 1) % SIDE_COUNT),
                    )
                    for (neighbor in neighbors) {
                        if (stacks[neighbor.side].getOrNull(neighbor.layer) == glaze &&
                            visited.add(neighbor)
                        ) {
                            connected.add(neighbor)
                        }
                    }
                }
                if (connected.size >= 3) matches.addAll(connected)
            }
        }
        return matches
    }

    private fun spawn(state: GameState): GameState {
        // The first three pieces let a new player discover a clear at a relaxed pace.
        val opening = state.spawned < 3
        val laneSeed = state.randomState * 1_664_525 + 1_013_904_223
        val colorSeed = laneSeed * 1_664_525 + 1_013_904_223
        val lanes = (0 until SIDE_COUNT).filter { lane -> state.incoming.none { it.lane == lane } }
        if (lanes.isEmpty()) return state.copy(spawnIn = 1)
        val lane = if (opening) 0 else lanes[(laneSeed ushr 16) % lanes.size]
        val colors = (3 + (state.level - 1) / 2).coerceAtMost(Glaze.entries.size)
        val glaze = if (opening) Glaze.JADE else Glaze.entries[(colorSeed ushr 16) % colors]
        val travel = (110 - (state.level - 1) * 8).coerceAtLeast(42)
        val interval = if (opening) 112 else (91 - (state.level - 1) * 10).coerceAtLeast(19)
        return state.copy(
            incoming = state.incoming + IncomingTile(lane, glaze, travel, travel),
            spawnIn = interval,
            spawned = state.spawned + 1,
            randomState = colorSeed,
        )
    }
}
