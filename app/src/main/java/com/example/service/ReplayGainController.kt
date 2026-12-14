package com.example.service

import android.animation.ValueAnimator
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.animation.LinearInterpolator
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.model.Track
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * High-fidelity ReplayGain controller modeled after Rhythm and professional audio players.
 *
 * Key guarantees:
 * - Pure attenuation / scaling on ExoPlayer volume to prevent hardware DSP conflicts.
 * - Auto-locking dynamic analysis: calculates gain once at track start and freezes it,
 *   preventing annoying volume pumping/surges during breakdowns or quiet intros.
 * - A seek before the gain has locked abandons the analysis at unity gain. Without this,
 *   scrubbing the progress bar in the first fraction of a second of a track would freeze
 *   a gain computed from an unrelated loud section (the chorus the user jumped to) into
 *   the whole track, leaving it inexplicably quieter.
 * - Smooth volume interpolation to eliminate clicks, pops, and sudden jumps.
 * - Does not fight with user-configured Equalizer, Preamp, or Loudness Enhancer.
 */
@OptIn(UnstableApi::class)
class ReplayGainController(
    private val context: Context,
    private val volumeCoordinator: PlayerVolumeCoordinator
) {

    companion object {
        private const val TAG = "ReplayGainController"
        private const val TARGET_RMS = 0.18f // Reference target ~ -15 dBFS / 89 dB SPL
        private const val MIN_GAIN_DB = -12.0f
        private const val MAX_GAIN_DB = 0.0f // Pure attenuation: never amplify beyond unity to prevent digital clipping!
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var exoPlayer: ExoPlayer? = null
    private var volumeAnimator: ValueAnimator? = null

    /**
     * Guards the mutable analysis state. [onAudioBufferRms] runs on the visualizer thread
     * while track changes and seeks reset the same fields on the main thread; without the
     * lock a frame measured before a seek/track change could lock a stale gain afterwards.
     */
    private val analysisLock = Any()

    /**
     * Every user seek reaches the player eventually — progress-bar scrubbing, +/-10s
     * buttons and media-session seeks all end in [ExoPlayer.seekTo]. Listening here covers
     * all of them without each call site having to notify this controller. Only genuine
     * seeks count: media-item changes and auto-transitions already reset the analysis
     * through [onTrackChanged] and must not abandon it.
     */
    private val seekListener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                onSeek()
            }
        }
    }

    var isEnabled: Boolean = true
        private set

    // Gain state for current track
    var hasStaticTag: Boolean = false
        private set
    var staticGainDb: Float = 0f
        private set
    var dynamicGainDb: Float = 0f
        private set
    private var isGainLocked: Boolean = false

    private var smoothedRms: Float = TARGET_RMS
    private var bufferCount: Int = 0
    private var currentAppliedGainDb: Float = 0f
    private var currentAppliedGainFactor: Float = 1f

    fun attachPlayer(player: ExoPlayer) {
        if (exoPlayer !== player) {
            exoPlayer?.removeListener(seekListener)
            exoPlayer = player
            player.addListener(seekListener)
        }
        volumeCoordinator.attach(player)
        applyCurrentGain(smooth = false)
    }

    fun attachToAudioSession(audioSessionId: Int, enabled: Boolean) {
        this.isEnabled = enabled
        // No hardware DSP effect attached here: ReplayGain cleanly adjusts player volume
        applyCurrentGain(smooth = true)
    }

    fun setEnabled(enabled: Boolean) {
        this.isEnabled = enabled
        if (enabled) {
            applyCurrentGain(smooth = true)
        } else {
            setUnityGain(smooth = true)
        }
    }

    fun onTrackChanged(track: Track?) {
        volumeAnimator?.cancel()
        synchronized(analysisLock) {
            hasStaticTag = false
            staticGainDb = 0f
            dynamicGainDb = 0f
            smoothedRms = TARGET_RMS
            bufferCount = 0
            isGainLocked = false
            currentAppliedGainDb = 0f
            currentAppliedGainFactor = 1f
        }

        if (isEnabled) {
            applyCurrentGain(smooth = false)
        } else {
            setUnityGain(smooth = false)
        }
    }

    /**
     * A seek happened in the middle of this track. If the dynamic gain has not locked yet,
     * the samples collected so far describe whatever section the user happened to scrub
     * away from (and the first samples after the seek will describe the destination), so
     * locking from them would attenuate the whole track for an unrelated reason — the
     * reported "scrubbed right after switching track and it got quieter". Abandon the
     * analysis at unity gain instead. A gain that already locked, and static ReplayGain
     * tags, describe the whole track and are deliberately left untouched.
     */
    fun onSeek() {
        synchronized(analysisLock) {
            if (hasStaticTag || isGainLocked) return
            isGainLocked = true
            dynamicGainDb = 0f
            smoothedRms = TARGET_RMS
            bufferCount = 0
        }
        // Not smooth: this also cancels any gain animator a just-cancelled crossfade
        // may have started through its completion callback during the same seek.
        if (isEnabled) {
            applyCurrentGain(smooth = false)
        } else {
            setUnityGain(smooth = false)
        }
    }

    fun onMetadata(metadata: Metadata) {
        synchronized(analysisLock) {
            if (!isEnabled || hasStaticTag) return

            for (i in 0 until metadata.length()) {
                val entry = metadata.get(i)
                val parsedGain = extractGainFromEntry(entry)
                if (parsedGain != null) {
                    hasStaticTag = true
                    staticGainDb = parsedGain.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
                    isGainLocked = true
                    Log.d(TAG, "Found ReplayGain metadata tag: $staticGainDb dB")
                    applyCurrentGain(smooth = true)
                    return
                }
            }
        }
    }

    private fun extractGainFromEntry(entry: Metadata.Entry): Float? {
        val str = entry.toString()
        if (str.contains("REPLAYGAIN_TRACK_GAIN", ignoreCase = true) ||
            str.contains("replaygain_track_gain", ignoreCase = true) ||
            str.contains("R128_TRACK_GAIN", ignoreCase = true)
        ) {
            return parseGainString(str)
        }
        return null
    }

    private fun parseGainString(input: String): Float? {
        val regex = Regex("""([+-]?\d+(?:\.\d+)?)\s*(?:dB)?""", RegexOption.IGNORE_CASE)
        val match = regex.find(input) ?: return null
        val valueStr = match.groupValues[1]
        val value = valueStr.toFloatOrNull() ?: return null

        return if (value < -50f || value > 50f) {
            value / 256f
        } else {
            value
        }
    }

    fun onAudioBufferRms(rms: Float) {
        try {
            synchronized(analysisLock) {
                // Once locked or if tagged with metadata, never pump volume while track is playing!
                if (!isEnabled || hasStaticTag || isGainLocked) return
                if (rms < 0.02f) return // Skip silence or intro

                smoothedRms = smoothedRms * 0.90f + rms * 0.10f
                bufferCount++

                // Settle within the first ~25-30 frames (0.5s), then permanently lock for this track
                if (bufferCount >= 25) {
                    val ratio = TARGET_RMS / max(0.02f, smoothedRms)
                    val targetDb = (20.0 * log10(ratio.toDouble())).toFloat().coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
                    dynamicGainDb = targetDb
                    isGainLocked = true // Lock to prevent volume pumping during song drops!
                    applyCurrentGain(smooth = true)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error calculating dynamic gain: ${t.message}")
        }
    }

    fun applyCurrentGain(smooth: Boolean = true) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyCurrentGainInternal(smooth)
        } else {
            mainHandler.post {
                applyCurrentGainInternal(smooth)
            }
        }
    }

    private fun applyCurrentGainInternal(smooth: Boolean) {
        if (!isEnabled) {
            setUnityGainInternal(smooth)
            return
        }

        try {
            val targetGainDb = synchronized(analysisLock) {
                if (hasStaticTag) {
                    staticGainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
                } else {
                    dynamicGainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
                }
            }

            currentAppliedGainDb = targetGainDb
            val targetVolume = 10.0.pow(targetGainDb / 20.0).toFloat().coerceIn(0.15f, 1.0f)
            setPlayerVolume(targetVolume, smooth)
        } catch (e: Exception) {
            Log.w(TAG, "Error applying current gain: ${e.message}")
        }
    }

    private fun setUnityGain(smooth: Boolean = true) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            setUnityGainInternal(smooth)
        } else {
            mainHandler.post {
                setUnityGainInternal(smooth)
            }
        }
    }

    private fun setUnityGainInternal(smooth: Boolean) {
        currentAppliedGainDb = 0f
        setPlayerVolume(1.0f, smooth)
    }

    private fun setPlayerVolume(targetVolume: Float, smooth: Boolean) {
        val player = exoPlayer ?: return
        val currentVolume = volumeCoordinator.getReplayGain(player)

        if (!smooth || kotlin.math.abs(currentVolume - targetVolume) < 0.01f) {
            volumeAnimator?.cancel()
            currentAppliedGainFactor = targetVolume
            volumeCoordinator.setReplayGain(player, targetVolume)
            return
        }

        // Smoothly ramp volume over 80ms to avoid any audio click / pop
        volumeAnimator?.cancel()
        volumeAnimator = ValueAnimator.ofFloat(currentVolume, targetVolume).apply {
            duration = 80L
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                try {
                    val gain = anim.animatedValue as Float
                    currentAppliedGainFactor = gain
                    volumeCoordinator.setReplayGain(player, gain)
                } catch (_: Exception) {}
            }
            start()
        }
    }

    fun release() {
        volumeAnimator?.cancel()
        volumeAnimator = null
        exoPlayer?.removeListener(seekListener)
        exoPlayer?.let { volumeCoordinator.release(it) }
        exoPlayer = null
    }
}
