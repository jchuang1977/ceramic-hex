package com.jchuang1977.ceramichex

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import com.jchuang1977.ceramichex.data.GameStore
import com.jchuang1977.ceramichex.game.CeramicGame
import com.jchuang1977.ceramichex.game.GameState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

internal enum class GameScreen { HOME, PLAYING, PAUSED, RESULT }

internal data class CeramicUiState(
    val game: GameState?,
    val screen: GameScreen,
    val bestScore: Int,
    val haptics: Boolean,
    val feedback: Int = 0,
    val clearWaves: Int = 0,
)

internal class CeramicViewModel(application: Application) : AndroidViewModel(application) {
    private val store = GameStore(application.getSharedPreferences("ceramic_hex", Context.MODE_PRIVATE))
    private val restored = store.restore()
    private val current = MutableStateFlow(CeramicUiState(
        game = restored,
        screen = if (restored == null) GameScreen.HOME else GameScreen.PAUSED,
        bestScore = store.bestScore,
        haptics = store.haptics,
    ))
    val ui = current.asStateFlow()

    fun start() {
        val game = GameState(randomState = Random.nextInt())
        current.value = current.value.copy(game = game, screen = GameScreen.PLAYING, clearWaves = 0)
        store.save(game, current.value.bestScore)
    }

    fun rotate(direction: Int) {
        val ui = current.value
        val game = ui.game ?: return
        if (ui.screen == GameScreen.PLAYING) current.value = ui.copy(
            game = game.copy(turns = game.turns + direction),
        )
    }

    fun tick() {
        val ui = current.value
        val game = ui.game ?: return
        if (ui.screen != GameScreen.PLAYING) return
        val (next, landed, waves) = CeramicGame.step(game)
        val best = maxOf(ui.bestScore, next.score)
        val ended = next.overflowSide != null
        current.value = ui.copy(
            game = next,
            screen = if (ended) GameScreen.RESULT else GameScreen.PLAYING,
            bestScore = best,
            feedback = if (landed) ui.feedback + 1 else ui.feedback,
            clearWaves = if (landed) waves else ui.clearWaves,
        )
        if (landed) store.save(next.takeUnless { ended }, best)
    }

    fun pause() {
        val ui = current.value
        if (ui.screen != GameScreen.PLAYING) return
        current.value = ui.copy(screen = GameScreen.PAUSED)
        store.save(ui.game, ui.bestScore)
    }

    fun resume() {
        val ui = current.value
        if (ui.game != null && ui.game.overflowSide == null &&
            (ui.screen == GameScreen.HOME || ui.screen == GameScreen.PAUSED)
        ) {
            current.value = ui.copy(screen = GameScreen.PLAYING, clearWaves = 0)
        }
    }

    fun home() {
        val ui = current.value
        current.value = ui.copy(screen = GameScreen.HOME, game = ui.game?.takeIf {
            it.overflowSide == null
        })
    }

    fun abandonRun() {
        val ui = current.value
        if (ui.screen != GameScreen.PAUSED) return
        store.save(null, ui.bestScore)
        current.value = ui.copy(game = null, screen = GameScreen.HOME, clearWaves = 0)
    }

    fun toggleHaptics() {
        val ui = current.value
        current.value = ui.copy(haptics = !ui.haptics)
        store.saveHaptics(!ui.haptics)
    }
}
