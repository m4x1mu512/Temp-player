package com.example.service

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The media session must not report an idle player while the app is still playing.
 *
 * The ExoPlayer is idle between two items - setMediaItem() resets it and it stays idle
 * until prepare() has finished. Media3 cancels the media notification and drops the
 * foreground state of the playback service for that idle state, and the system stops a
 * backgrounded playback service shortly after. The playback and the notification in the
 * shade die with it.
 */
class SessionPlaybackStateTest {

    @Test
    fun `an idle player between two items is reported as ready`() {
        assertEquals(
            Player.STATE_READY,
            sessionPlaybackState(
                playerState = Player.STATE_IDLE,
                hasPlayerError = false,
                isPlaying = true
            )
        )
    }

    @Test
    fun `a stopped player stays idle`() {
        // The user stopped the playback: the notification has to disappear.
        assertEquals(
            Player.STATE_IDLE,
            sessionPlaybackState(
                playerState = Player.STATE_IDLE,
                hasPlayerError = false,
                isPlaying = false
            )
        )
    }

    @Test
    fun `a player error stays idle`() {
        // An error must reach the system UI, it must not be hidden behind a ready state.
        assertEquals(
            Player.STATE_IDLE,
            sessionPlaybackState(
                playerState = Player.STATE_IDLE,
                hasPlayerError = true,
                isPlaying = true
            )
        )
    }

    @Test
    fun `a real state is never changed`() {
        assertEquals(
            Player.STATE_BUFFERING,
            sessionPlaybackState(
                playerState = Player.STATE_BUFFERING,
                hasPlayerError = false,
                isPlaying = true
            )
        )
        assertEquals(
            Player.STATE_ENDED,
            sessionPlaybackState(
                playerState = Player.STATE_ENDED,
                hasPlayerError = false,
                isPlaying = true
            )
        )
    }
}
