package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PlaybackService : MediaSessionService() {

    private var player1: ExoPlayer? = null
    private var player2: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var playbackManager: PlaybackManager

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var resumeAfterTransientFocusLoss = false

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // Resume only if playback was active before the interruption. The manager's
                // dedicated pause path does not treat this system pause as a user pause.
                resumeAfterTransientFocusLoss =
                    playbackManager.activePlayer?.let { it.playWhenReady || it.isPlaying } == true
                if (resumeAfterTransientFocusLoss) {
                    playbackManager.pauseForAudioFocus()
                }
                Log.d(TAG, "Audio focus temporarily lost; resume=$resumeAfterTransientFocusLoss")
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeAfterTransientFocusLoss = false
                playbackManager.pauseForAudioFocus()
                Log.d(TAG, "Audio focus permanently lost")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val shouldResume = resumeAfterTransientFocusLoss
                resumeAfterTransientFocusLoss = false
                Log.d(TAG, "Audio focus regained; resume=$shouldResume")
                if (shouldResume) playbackManager.play()
            }
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                playbackManager.pause()
            }
        }
    }

    companion object {
        private const val TAG = "TempPlayer"
        const val NOTIFICATION_CHANNEL_ID = "temp_playback_channel"
    }

    private fun requestSystemAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AndroidAudioAttributes.Builder()
                        .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
                        .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build().also { audioFocusRequest = it }
            am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonSystemAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(audioFocusChangeListener)
        }
    }

    private fun createForwardingPlayer(player: Player): ForwardingPlayer {
        return object : ForwardingPlayer(player) {
            override fun play() {
                Log.d(TAG, "play")
                resumeAfterTransientFocusLoss = false
                requestSystemAudioFocus()
                playbackManager.play()
            }

            override fun pause() {
                Log.d(TAG, "pause")
                resumeAfterTransientFocusLoss = false
                playbackManager.pause()
            }

            override fun stop() {
                Log.d(TAG, "stop")
                resumeAfterTransientFocusLoss = false
                playbackManager.stop()
                abandonSystemAudioFocus()
            }

            override fun seekToNext() {
                Log.d(TAG, "next")
                playbackManager.nextTrack(autoPlayIfPaused = false)
            }

            override fun seekToNextMediaItem() {
                Log.d(TAG, "next")
                playbackManager.nextTrack(autoPlayIfPaused = false)
            }

            override fun seekToPrevious() {
                Log.d(TAG, "previous")
                playbackManager.previousTrack(autoPlayIfPaused = false)
            }

            override fun seekToPreviousMediaItem() {
                Log.d(TAG, "previous")
                playbackManager.previousTrack(autoPlayIfPaused = false)
            }

            override fun seekTo(positionMs: Long) {
                playbackManager.seekTo(positionMs)
            }

            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                playbackManager.seekTo(positionMs)
            }

            // Some MP3 files (especially VBR files without a Xing/Info header) can
            // report TIME_UNSET from the extractor even though the library has a
            // known duration. Expose that known duration to MediaSession/system UI.
            override fun getDuration(): Long {
                val playerDuration = super.getDuration()
                if (playerDuration != C.TIME_UNSET && playerDuration > 0L) {
                    return playerDuration
                }
                return playbackManager.duration.value.takeIf { it > 0L } ?: C.TIME_UNSET
            }

            override fun isCurrentMediaItemSeekable(): Boolean {
                return super.isCurrentMediaItemSeekable() || playbackManager.duration.value > 0L
            }

            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    .add(Player.COMMAND_STOP)
                    .add(Player.COMMAND_PLAY_PAUSE)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_STOP,
                    Player.COMMAND_PLAY_PAUSE -> true
                    else -> super.isCommandAvailable(command)
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "PlaybackService onCreate")

        playbackManager = PlaybackManager.getInstance(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        createNotificationChannel()

        try {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            registerReceiver(noisyReceiver, filter)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register noisy receiver: ${e.message}")
        }

        playbackManager.onRequestAudioFocus = {
            requestSystemAudioFocus()
        }
        playbackManager.onUserPlaybackPauseRequested = {
            resumeAfterTransientFocusLoss = false
        }
        playbackManager.onUserPlaybackStartRequested = {
            resumeAfterTransientFocusLoss = false
        }

        // Media3 reports when Android refuses to promote this service to foreground. This
        // is especially important on Android 12+ where a service left in the background can
        // be stopped shortly after the screen turns off.
        setListener(object : MediaSessionService.Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                Log.e(TAG, "Android refused to promote PlaybackService to foreground; background playback may be stopped")
            }
        })

        // Only the first player is built here. The second one exists solely for crossfading
        // and PlaybackManager creates it a few seconds into playback, so a cold start no
        // longer constructs two full ExoPlayer instances before the first frame.
        val p1 = playbackManager.buildPlayer()
        player1 = p1

        playbackManager.attachPlayers(p1)

        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, createForwardingPlayer(p1))
            .setSessionActivity(sessionActivityPendingIntent)
            .build()

        playbackManager.onActivePlayerChanged = { newActivePlayer ->
            try {
                val currentForwarding = mediaSession?.player as? ForwardingPlayer
                if (currentForwarding?.wrappedPlayer !== newActivePlayer) {
                    mediaSession?.setPlayer(createForwardingPlayer(newActivePlayer))
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error updating player in mediaSession: ${t.message}")
            }
        }

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(NOTIFICATION_CHANNEL_ID)
                .build()
        )

        // Restore last track and queue if available and no current track in PlaybackManager
        if (playbackManager.currentTrack.value == null) {
            serviceScope.launch {
                try {
                    playbackManager.restoreSavedQueueAndTrack()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Воспроизведение музыки",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Уведомление и управление воспроизведением плеера «Темп»"
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.d(TAG, "onTaskRemoved")
        val active = playbackManager.activePlayer
        if (active == null || (!active.playWhenReady && !active.isPlaying)) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy")
        try {
            unregisterReceiver(noisyReceiver)
        } catch (_: Exception) {}
        abandonSystemAudioFocus()
        // PlaybackManager is a process singleton. Clear callbacks that capture this
        // service before releasing its players/session, otherwise a later playback event
        // can retain or call a destroyed Service instance.
        playbackManager.onRequestAudioFocus = null
        playbackManager.onUserPlaybackPauseRequested = null
        playbackManager.onUserPlaybackStartRequested = null
        playbackManager.onActivePlayerChanged = null
        serviceScope.cancel()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        // detachPlayer() releases both players, including a secondary one that only the
        // manager knows about (it is created lazily during playback).
        playbackManager.detachPlayer()
        player1 = null
        player2 = null
        super.onDestroy()
    }
}
