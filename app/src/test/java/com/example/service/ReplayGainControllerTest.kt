package com.example.service

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Track
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Regression tests for "switch track, scrub with the progress bar, and the sound
 * becomes quieter", and for the two ways the dynamic analysis window used to depend
 * on things other than the track itself:
 *
 * - a seek before the gain locked must abandon the analysis instead of freezing a
 *   gain computed from the section that was scrubbed to;
 * - the lock must happen after a fixed amount of audio time, not after a fixed
 *   number of visualizer frames (the frame cadence differs on/off screen);
 * - RMS measured while the incoming player is still fading in is a mix of both
 *   crossfading tracks and must not feed the incoming track's analysis.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReplayGainControllerTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val coordinator = PlayerVolumeCoordinator()
    private lateinit var controller: ReplayGainController
    private lateinit var player: ExoPlayer

    private var fakeNowMs = 0L

    @Before
    fun setUp() {
        fakeNowMs = 0L
        controller = ReplayGainController(context, coordinator)
        controller.clockMs = { fakeNowMs }
        player = ExoPlayer.Builder(context).build()
        controller.attachPlayer(player)
        ShadowLooper.idleMainLooper()
    }

    @After
    fun tearDown() {
        controller.release()
        player.release()
    }

    private fun track() = Track(
        id = 1L,
        title = "Test",
        artist = "Artist",
        album = "Album",
        duration = 180_000L,
        uriString = "content://media/external/audio/media/1",
        albumArtUriString = null
    )

    /** Feeds loud frames, advancing audio time by [stepMs] between frames. */
    private fun feedLoudFrames(count: Int, stepMs: Long = 100L) {
        repeat(count) {
            fakeNowMs += stepMs
            controller.onAudioBufferRms(0.50f)
        }
    }

    @Test
    fun `seek before the dynamic gain locks abandons the analysis`() {
        controller.onTrackChanged(track())

        // 1s of analysed audio: below the 2s lock window, still unlocked.
        feedLoudFrames(10)
        assertEquals(0f, controller.dynamicGainDb, 0.0001f)

        controller.onSeek()

        // Whatever the destination section looks like, it must not lock a gain now.
        feedLoudFrames(50)
        assertEquals(0f, controller.dynamicGainDb, 0.0001f)
        assertEquals(1f, coordinator.getReplayGain(player), 0.0001f)
    }

    @Test
    fun `seek after the dynamic gain locked keeps the locked gain`() {
        controller.onTrackChanged(track())

        // 3s of analysed audio crosses the 2s lock window with a clearly
        // negative gain for this sustained loud signal.
        feedLoudFrames(30)
        val lockedGainDb = controller.dynamicGainDb
        assertTrue("expected a locked negative gain, was $lockedGainDb", lockedGainDb < -5f)

        controller.onSeek()

        assertEquals(lockedGainDb, controller.dynamicGainDb, 0.0001f)
    }

    @Test
    fun `rms during the crossfade fade-in does not feed the analysis`() {
        controller.onTrackChanged(track())

        // Incoming player still fading in: even 5s of loud audio-time must not lock.
        coordinator.setCrossfadeGain(player, 0f)
        feedLoudFrames(50)
        assertEquals(0f, controller.dynamicGainDb, 0.0001f)

        // Once the fade completes, the same audio locks a gain normally.
        coordinator.setCrossfadeGain(player, 1f)
        feedLoudFrames(30)
        assertTrue(
            "expected a locked negative gain after the fade, was ${controller.dynamicGainDb}",
            controller.dynamicGainDb < -5f
        )
    }
}
