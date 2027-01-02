package com.jchuang1977.ceramichex

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.pow

internal class GameFeedback(context: Context, onFocusLost: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                onFocusLost()
            }
        }.build()
    private val samples = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attributes).build()
    private var sampleReady = false
    private val chime: Int
    private val background = MediaPlayer.create(context, R.raw.ceramic_loop)?.apply {
        isLooping = true
        setVolume(0f, 0f)
    }
    private var active = false
    private var hasFocus = false
    private var musicEnabled = true
    private var soundEnabled = true
    private var hapticsEnabled = true
    private val streams = mutableListOf<Int>()

    init {
        samples.setOnLoadCompleteListener { _, _, status -> sampleReady = status == 0 }
        chime = samples.load(context, R.raw.ceramic_chime, 1)
    }

    fun configure(active: Boolean, music: Boolean, sound: Boolean, haptics: Boolean) {
        this.active = active
        musicEnabled = music
        soundEnabled = sound
        hapticsEnabled = haptics
        if (active && (music || sound) && !hasFocus) {
            hasFocus = audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        val playMusic = active && music && hasFocus
        val musicVolume = if (playMusic) 0.12f else 0f
        background?.setVolume(musicVolume, musicVolume)
        if (playMusic) {
            background?.playbackParams = PlaybackParams().setSpeed(1f).setPitch(1f)
            background?.start()
        } else if (background?.isPlaying == true) {
            background?.pause()
        }
        if (!sound || !active) {
            handler.removeCallbacksAndMessages(null)
            streams.forEach(samples::stop)
            streams.clear()
        }
        if (!active || (!music && !sound)) {
            if (hasFocus) audioManager.abandonAudioFocusRequest(focus)
            hasFocus = false
        }
        if (!active || !haptics) vibrator?.cancel()
    }

    fun rotate() {
        play(0.5f, 0.20f)
        vibrate(8, 45)
    }

    fun landing(waves: Int, overflow: Boolean) {
        if (overflow) {
            play(0.5f, 0.5f)
            if (active && hapticsEnabled && vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 28, 45, 35),
                    intArrayOf(0, 110, 0, 150), -1))
            }
        } else if (waves == 0) {
            play(0.75f, 0.30f)
            vibrate(14, 70)
        } else {
            repeat(waves.coerceAtMost(6)) { index ->
                handler.postDelayed({
                    val semitones = intArrayOf(0, 2, 4, 7, 9, 12)[index]
                    play(2.0.pow(semitones / 12.0).toFloat(), 0.65f)
                    vibrate((18 + index * 6).toLong(), (90 + index * 22).coerceAtMost(220))
                }, index * 140L)
            }
            if (active && musicEnabled && hasFocus) {
                background?.playbackParams = PlaybackParams().setSpeed(1f)
                    .setPitch((1f + (waves - 1) * 0.08f).coerceAtMost(1.32f))
                handler.postDelayed({
                    if (active && musicEnabled && hasFocus) {
                        background?.playbackParams = PlaybackParams().setSpeed(1f).setPitch(1f)
                    }
                }, 1000)
            }
        }
    }

    private fun play(rate: Float, volume: Float) {
        if (active && hasFocus && soundEnabled && sampleReady) {
            streams.add(samples.play(chime, volume, volume, 1, 0, rate))
            if (streams.size > 12) streams.removeAt(0)
        }
    }

    private fun vibrate(duration: Long, amplitude: Int) {
        if (active && hapticsEnabled && vibrator?.hasVibrator() == true) {
            vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
        }
    }

    fun release() {
        configure(false, false, false, false)
        background?.release()
        samples.release()
    }
}
