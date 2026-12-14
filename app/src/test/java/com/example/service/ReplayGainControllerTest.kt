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
 * Regression test for "switch track, scrub with the progress bar, and the sound
 * becomes quieter".
 *
 * Dynamic ReplayGain locks its gain from the first ~25 RMS frames of a track. A seek
 * inside that window used to leave the partial analysis running, so the loud section
 * the user scrubbed to decided the gain for the whole track (down to -12 dB).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReplayGainControllerTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val coordinator = PlayerVolumeCoordinator()
    private lateinit var controller: ReplayGainController
    private lateinit var player: ExoPlayer

    @Before
    fun setUp() {
        controller = ReplayGainController(context, coordinator)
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

    private fun feedLoudFrames(count: Int) {
        repeat(count) { controller.onAudioBufferRms(0.50f) }
    }

    @Test
    fun `seek before the dynamic gain locks abandons the analysis`() {
        controller.onTrackChanged(track())

        // Below the 25-frame lock threshold: analysis is still running.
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

        // Crossing the 25-frame threshold locks a clearly negative gain for this
        // sustained loud signal.
        feedLoudFrames(30)
        val lockedGainDb = controller.dynamicGainDb
        assertTrue("expected a locked negative gain, was $lockedGainDb", lockedGainDb < -5f)

        controller.onSeek()

        assertEquals(lockedGainDb, controller.dynamicGainDb, 0.0001f)
    }
}
