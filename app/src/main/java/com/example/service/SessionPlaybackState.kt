package com.example.service

import androidx.media3.common.Player

/**
 * The playback state that the media session reports for the app.
 *
 * The ExoPlayer reports STATE_IDLE between two items: setMediaItem() resets it, and it
 * stays idle until prepare() has finished. Media3 reads that state as "the session has
 * nothing to play" - it cancels the media notification and drops the foreground state of
 * the playback service. A backgrounded playback service is stopped by the system shortly
 * after, and with it the playback and the notification in the shade die.
 *
 * While the app is still playing, the idle state between two items is therefore reported
 * as ready. A real player error and an explicit stop keep their own state, so the
 * notification still disappears when the user stops the playback.
 */
internal fun sessionPlaybackState(
    playerState: Int,
    hasPlayerError: Boolean,
    isPlaying: Boolean
): Int = when {
    playerState != Player.STATE_IDLE -> playerState
    hasPlayerError || !isPlaying -> Player.STATE_IDLE
    else -> Player.STATE_READY
}
