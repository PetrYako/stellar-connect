package dev.piakovenko.stellarconnect.managers

import android.content.Context
import android.media.MediaPlayer
import android.media.SoundPool
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SoundManager {
    // Short UI sounds (click, success, error)
    private var mediaPlayer: MediaPlayer? = null

    // SoundPool for lightweight UI sounds
    private var soundPool: SoundPool? = null
    private var clickSoundId: Int = 0
    private var successSoundId: Int = 0
    private var errorSoundId: Int = 0
    private var soundsReady: Boolean = false
    private var pendingLoads: Int = 0

    // Background music player (separate from UI sounds)
    private var bgPlayer: MediaPlayer? = null
    private var bgRestartHandler: Handler? = null
    private var bgRestartRunnable: Runnable? = null
    private var appContext: Context? = null
    private var isMuted: Boolean = false
    private var isVibrationDisabled: Boolean = false
    private const val PREFS_NAME = "sound_settings"
    private const val KEY_IS_MUTED = "is_muted"
    private const val KEY_VIBRATION_DISABLED = "vibration_disabled"

    suspend fun initializeAsync(context: Context) = withContext(Dispatchers.IO) {
        // Load settings from SharedPreferences on IO thread
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isMuted = prefs.getBoolean(KEY_IS_MUTED, false)
        isVibrationDisabled = prefs.getBoolean(KEY_VIBRATION_DISABLED, false)
        // Keep application context for background music restarts
        appContext = context.applicationContext
        // Prepare SoundPool up-front to avoid first-click latency
        ensureSoundPool(appContext!!)
    }

    private fun ensureSoundPool(context: Context) {
        if (soundPool != null) return

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(audioAttributes)
            .build()

        // Load short sounds
        pendingLoads = 3
        soundsReady = false
        soundPool?.setOnLoadCompleteListener { _, _, status ->
            if (status == 0) {
                pendingLoads -= 1
                if (pendingLoads <= 0) soundsReady = true
            }
        }
        clickSoundId = soundPool!!.load(context, dev.piakovenko.stellarconnect.R.raw.click, 1)
        successSoundId = soundPool!!.load(context, dev.piakovenko.stellarconnect.R.raw.success, 1)
        errorSoundId = soundPool!!.load(context, dev.piakovenko.stellarconnect.R.raw.error, 1)
    }

    fun setMuted(muted: Boolean, context: Context) {
        isMuted = muted
        // Save mute state to SharedPreferences
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putBoolean(KEY_IS_MUTED, muted) }
        if (muted) {
            stopBackgroundMusic()
        } else {
            startBackgroundMusic(context)
        }
    }

    fun isMuted(): Boolean = isMuted

    fun setVibrationDisabled(disabled: Boolean, context: Context) {
        isVibrationDisabled = disabled
        // Save vibration state to SharedPreferences
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putBoolean(KEY_VIBRATION_DISABLED, disabled) }
    }

    fun isVibrationDisabled(): Boolean = isVibrationDisabled

    fun playStarPlacementSound(context: Context) {
        if (isMuted) return
        ensureSoundPool(context.applicationContext)
        val sp = soundPool
        if (sp != null && soundsReady && clickSoundId != 0) {
            try { sp.play(clickSoundId, 0.5f, 0.5f, 1, 0, 1f) } catch (_: Exception) {}
        } else {
            // Fallback to one-shot MediaPlayer until SoundPool is ready
            try {
                MediaPlayer.create(context, dev.piakovenko.stellarconnect.R.raw.click)?.apply {
                    setVolume(0.5f, 0.5f)
                    setOnCompletionListener { mp -> mp.release() }
                    start()
                }
            } catch (_: Exception) { }
        }
    }

    fun playButtonClickSound(context: Context) {
        if (isMuted) return
        ensureSoundPool(context.applicationContext)
        val sp = soundPool
        if (sp != null && soundsReady && clickSoundId != 0) {
            try { sp.play(clickSoundId, 0.5f, 0.5f, 1, 0, 1f) } catch (_: Exception) {}
        } else {
            try {
                MediaPlayer.create(context, dev.piakovenko.stellarconnect.R.raw.click)?.apply {
                    setVolume(0.5f, 0.5f)
                    setOnCompletionListener { mp -> mp.release() }
                    start()
                }
            } catch (_: Exception) { }
        }
    }

    fun playSuccessSound(context: Context) {
        if (isMuted) return
        ensureSoundPool(context.applicationContext)
        val sp = soundPool
        if (sp != null && soundsReady && successSoundId != 0) {
            try { sp.play(successSoundId, 0.4f, 0.4f, 1, 0, 1f) } catch (_: Exception) {}
        } else {
            try {
                MediaPlayer.create(context, dev.piakovenko.stellarconnect.R.raw.success)?.apply {
                    setVolume(0.4f, 0.4f)
                    setOnCompletionListener { mp -> mp.release() }
                    start()
                }
            } catch (_: Exception) { }
        }
    }

    fun playErrorSound(context: Context) {
        // Play a different sound for wrong connections (only if not muted)
        if (!isMuted) {
            ensureSoundPool(context.applicationContext)
            val sp = soundPool
            if (sp != null && soundsReady && errorSoundId != 0) {
                try { sp.play(errorSoundId, 0.4f, 0.4f, 1, 0, 1f) } catch (_: Exception) {}
            } else {
                try {
                    MediaPlayer.create(context, dev.piakovenko.stellarconnect.R.raw.error)?.apply {
                        setVolume(0.4f, 0.4f)
                        setOnCompletionListener { mp -> mp.release() }
                        start()
                    }
                } catch (_: Exception) { }
            }
        }

        // Trigger vibration (only if not disabled)
        if (!isVibrationDisabled) {
            vibrateError(context)
        }
    }

    private fun vibrateError(context: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager =
                    context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Modern vibration with pattern
                val vibrationEffect = VibrationEffect.createWaveform(
                    longArrayOf(
                        0,
                        100,
                        50,
                        100
                    ), // Pattern: wait, vibrate, pause, vibrate, pause, vibrate
                    -1 // Don't repeat
                )
                vibrator.vibrate(vibrationEffect)
            } else {
                // Legacy vibration
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 100, 50, 100), -1)
            }
        } catch (e: Exception) {
            // Silently handle any vibration errors
            e.printStackTrace()
        }
    }

    fun release() {
        mediaPlayer?.release()
        mediaPlayer = null
        try { soundPool?.release() } catch (_: Exception) {}
        soundPool = null
        soundsReady = false
        pendingLoads = 0
        stopBackgroundMusic()
    }

    fun stopUiSounds() {
        try {
            mediaPlayer?.setOnCompletionListener(null)
            mediaPlayer?.stop()
        } catch (_: Exception) {
        } finally {
            mediaPlayer?.release()
            mediaPlayer = null
        }
    }

    // ----------------------------------------
    // Background music controls
    // ----------------------------------------
    private const val BG_VOLUME = 0.25f

    fun startBackgroundMusic(context: Context? = appContext) {
        if (isMuted) return
        val ctx = context ?: return

        // Cancel any pending restart
        bgRestartHandler?.removeCallbacks(bgRestartRunnable ?: Runnable { })
        bgRestartRunnable = null

        if (bgPlayer == null) {
            try {
                bgPlayer =
                    MediaPlayer.create(ctx, dev.piakovenko.stellarconnect.R.raw.theme).apply {
                        isLooping = false // We want a gap between loops
                        setVolume(BG_VOLUME, BG_VOLUME)
                        setOnCompletionListener {
                            // Release current player and schedule a delayed restart
                            it.release()
                            bgPlayer = null
                            scheduleBackgroundRestart()
                        }
                        start()
                    }
            } catch (e: Exception) {
                e.printStackTrace()
                // Ensure we don't keep a broken player reference
                bgPlayer?.release()
                bgPlayer = null
            }
        } else if (bgPlayer?.isPlaying == false) {
            try {
                bgPlayer?.start()
            } catch (_: Exception) {
                // Re-create if start fails
                bgPlayer?.release()
                bgPlayer = null
                startBackgroundMusic(ctx)
            }
        }
    }

    private fun scheduleBackgroundRestart() {
        if (isMuted) return
        val ctx = appContext ?: return
        if (bgRestartHandler == null) bgRestartHandler = Handler(Looper.getMainLooper())
        if (bgRestartRunnable != null) {
            bgRestartHandler?.removeCallbacks(bgRestartRunnable!!)
        }
        bgRestartRunnable = Runnable {
            // Double-check not muted and not already playing
            if (!isMuted && bgPlayer == null) {
                startBackgroundMusic(ctx)
            }
        }
        bgRestartHandler?.postDelayed(bgRestartRunnable!!, 0)
    }

    fun stopBackgroundMusic() {
        try {
            bgRestartHandler?.removeCallbacks(bgRestartRunnable ?: Runnable { })
            bgRestartRunnable = null
            bgPlayer?.setOnCompletionListener(null)
            bgPlayer?.stop()
        } catch (_: Exception) {
        } finally {
            bgPlayer?.release()
            bgPlayer = null
        }
    }
}
