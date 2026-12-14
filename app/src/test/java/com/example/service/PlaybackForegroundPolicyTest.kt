package com.example.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The playback service must not lose its foreground state while the media session still
 * has content.
 *
 * Media3 demotes the service to a background service as soon as the player is paused. The
 * system stops backgrounded playback services, and with them the playback and the media
 * notification die - which is exactly the reported symptom: the music stops after a while
 * and the notification in the shade disappears completely.
 */
class PlaybackForegroundPolicyTest {

    @Test
    fun `a paused session keeps the service in the foreground`() {
        // The player is paused, but the service already holds the foreground state.
        assertTrue(
            shouldKeepPlaybackServiceInForeground(
                hasContent = true,
                startInForegroundRequired = false,
                alreadyInForeground = true
            )
        )
    }

    @Test
    fun `a session without content does not hold the foreground`() {
        // Nothing to play: the notification has to disappear and the service may stop.
        assertFalse(
            shouldKeepPlaybackServiceInForeground(
                hasContent = false,
                startInForegroundRequired = false,
                alreadyInForeground = true
            )
        )
    }

    @Test
    fun `the foreground is not requested from the background`() {
        // Android 12+ refuses to promote the service of a backgrounded app to the
        // foreground, so the foreground must not be requested when it is not held yet.
        assertFalse(
            shouldKeepPlaybackServiceInForeground(
                hasContent = true,
                startInForegroundRequired = false,
                alreadyInForeground = false
            )
        )
    }

    @Test
    fun `a playing app asks for the foreground on its own`() {
        // Media3 asks for the foreground only when its own view of the session says that the
        // player is playing, and that view can lag behind the app. A service that never got
        // the foreground is a background service, and the system stops it about a minute into
        // the playback.
        assertTrue(
            shouldKeepPlaybackServiceInForeground(
                hasContent = true,
                startInForegroundRequired = false,
                alreadyInForeground = false,
                appIsPlaying = true
            )
        )
    }

    @Test
    fun `a paused app without content does not ask for the foreground`() {
        assertFalse(
            shouldKeepPlaybackServiceInForeground(
                hasContent = false,
                startInForegroundRequired = false,
                alreadyInForeground = false,
                appIsPlaying = true
            )
        )
    }

    @Test
    fun `playing always keeps the service in the foreground`() {
        assertTrue(
            shouldKeepPlaybackServiceInForeground(
                hasContent = true,
                startInForegroundRequired = true,
                alreadyInForeground = false
            )
        )
    }
}
