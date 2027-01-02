package com.jchuang1977.ceramichex

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jchuang1977.ceramichex.data.LeaderboardRepository
import com.jchuang1977.ceramichex.data.GameStore
import com.jchuang1977.ceramichex.game.CeramicGame
import com.jchuang1977.ceramichex.game.GameState
import com.jchuang1977.ceramichex.game.GameMode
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
    val mode: GameMode = GameMode.CLASSIC,
    val sprintBestScore: Int = 0,
    val music: Boolean = true,
    val sound: Boolean = true,
    val penaltyNotice: Int = 0,
)

internal class CeramicViewModel(application: Application) : AndroidViewModel(application) {
    private val rankingRepository = LeaderboardRepository(application)
    val leaderboard = LeaderboardController(rankingRepository, viewModelScope)
    private val store = GameStore(application.getSharedPreferences("ceramic_hex", Context.MODE_PRIVATE))
    private val restored = store.restore()
    private val current = MutableStateFlow(CeramicUiState(
        game = restored,
        screen = if (restored == null) GameScreen.HOME else GameScreen.PAUSED,
        bestScore = store.bestScore,
        haptics = store.haptics,
        mode = restored?.mode ?: GameMode.CLASSIC,
        sprintBestScore = store.sprintBestScore,
        music = store.music,
        sound = store.sound,
    ))
    val ui = current.asStateFlow()
    private val feedback = GameFeedback(application, ::pause)

    fun start() {
        rankingRepository.startRun()
        val game = GameState(randomState = Random.nextInt(), mode = current.value.mode)
        current.value = current.value.copy(game = game, screen = GameScreen.PLAYING, clearWaves = 0)
        save()
        configureFeedback()
    }

    fun selectMode(mode: GameMode) {
        if (current.value.game == null) current.value = current.value.copy(mode = mode)
    }

    fun rotate(direction: Int) {
        val ui = current.value
        val game = ui.game ?: return
        if (ui.screen == GameScreen.PLAYING) {
            current.value = ui.copy(game = game.copy(turns = game.turns + direction))
            feedback.rotate()
        }
    }

    fun tick() {
        val ui = current.value
        val game = ui.game ?: return
        if (ui.screen != GameScreen.PLAYING) return
        val (next, landed, waves, overflow) = CeramicGame.step(game)
        val best = if (next.mode == GameMode.CLASSIC) maxOf(ui.bestScore, next.score) else ui.bestScore
        val sprintBest = if (next.mode == GameMode.SPRINT) maxOf(ui.sprintBestScore, next.score) else ui.sprintBestScore
        val ended = next.finished
        current.value = ui.copy(
            game = next,
            screen = if (ended) GameScreen.RESULT else GameScreen.PLAYING,
            bestScore = best,
            sprintBestScore = sprintBest,
            feedback = if (landed) ui.feedback + 1 else ui.feedback,
            clearWaves = if (landed) waves else ui.clearWaves,
            penaltyNotice = if (overflow && next.mode == GameMode.SPRINT) ui.penaltyNotice + 1 else ui.penaltyNotice,
        )
        if (landed) feedback.landing(waves, overflow)
        if (landed || ended) save()
        if (ended) {
            leaderboard.completed(next.mode, next.score)
            configureFeedback()
        }
    }

    fun pause() {
        val ui = current.value
        if (ui.screen != GameScreen.PLAYING) return
        current.value = ui.copy(screen = GameScreen.PAUSED)
        save()
        configureFeedback()
    }

    fun resume() {
        val ui = current.value
        if (ui.game != null && !ui.game.finished &&
            (ui.screen == GameScreen.HOME || ui.screen == GameScreen.PAUSED)
        ) {
            current.value = ui.copy(screen = GameScreen.PLAYING, clearWaves = 0)
            configureFeedback()
        }
    }

    fun home() {
        val ui = current.value
        current.value = ui.copy(screen = GameScreen.HOME, game = ui.game?.takeIf {
            !it.finished
        })
        configureFeedback()
    }

    fun abandonRun() {
        val ui = current.value
        if (ui.screen != GameScreen.PAUSED) return
        rankingRepository.abandonRun()
        current.value = ui.copy(game = null, screen = GameScreen.HOME, clearWaves = 0)
        save()
        configureFeedback()
    }

    fun toggleHaptics() {
        val ui = current.value
        current.value = ui.copy(haptics = !ui.haptics)
        store.saveHaptics(!ui.haptics)
        configureFeedback()
    }

    fun toggleMusic() {
        current.value = current.value.copy(music = !current.value.music)
        store.saveMusic(current.value.music)
        configureFeedback()
    }

    fun toggleSound() {
        current.value = current.value.copy(sound = !current.value.sound)
        store.saveSound(current.value.sound)
        configureFeedback()
    }

    private fun save() {
        val ui = current.value
        store.save(ui.game?.takeUnless { it.finished }, ui.bestScore, ui.sprintBestScore)
    }

    private fun configureFeedback() {
        val ui = current.value
        feedback.configure(ui.screen == GameScreen.PLAYING, ui.music, ui.sound, ui.haptics)
    }

    override fun onCleared() {
        feedback.release()
        super.onCleared()
    }
}
