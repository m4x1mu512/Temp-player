package com.example.service

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.IdentityHashMap
import java.util.concurrent.Executor

/**
 * Decides whether the playback service has to stay in the foreground.
 *
 * Media3 demotes a MediaSessionService to a plain background service as soon as the
 * session's player is not playing any more. A playback service that lost its foreground
 * state is a background service, and the system stops those shortly after the app goes to
 * the background: the playback ends and the media notification disappears with it.
 *
 * A transient audio-focus interruption (a system sound, a messenger notification, another
 * app) pauses the player for a moment, and that alone is enough to lose the foreground
 * state - and with it the whole playback. The service therefore stays in the foreground as
 * long as the session still has content.
 *
 * The foreground state is only kept when it is already held, so no new background
 * foreground-service start is triggered on Android 12+, where the system refuses to
 * promote a service of a backgrounded app.
 *
 * The exception is a running app: [appIsPlaying] asks for the foreground on its own, because
 * Media3 asks for it only when its own view of the session says that the player is playing,
 * and that view can lag behind the app. The request then goes out at the moment the playback
 * starts, while the app is in the foreground and the promotion is allowed.
 */
internal fun shouldKeepPlaybackServiceInForeground(
    hasContent: Boolean,
    startInForegroundRequired: Boolean,
    alreadyInForeground: Boolean,
    appIsPlaying: Boolean = false
): Boolean = hasContent && (startInForegroundRequired || appIsPlaying || alreadyInForeground)

class PlaybackService : MediaSessionService() {

    private var player1: ExoPlayer? = null
    private var player2: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var playbackManager: PlaybackManager

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var resumeAfterTransientFocusLoss = false

    // One forwarding wrapper per ExoPlayer instance. The wrapper used to be recreated on
    // every play: the old one stayed registered as a listener on the ExoPlayer (it was
    // never removed), and Media3 swapped the session's player even when the underlying
    // player had not changed at all.
    private val sessionPlayers = IdentityHashMap<ExoPlayer, ForwardingPlayer>()
    private var sessionPlayer: ForwardingPlayer? = null
    private var foregroundDecision: Boolean? = null
    private var ownController: MediaController? = null
    @Volatile
    private var sessionPublicationStarted = false

    /**
     * The outcome of the connection of the own controller.
     *
     * Media3 watches a session only through a connected controller, so this says whether the
     * session is watched at all. The failure keeps the stack trace: the connection is the one
     * thing that decides whether the media notification exists, and a silent failure here is
     * the difference between a player that survives the background and one that does not.
     */
    @Volatile
    var ownControllerState: String = "not started"
        private set

    /** Whether the journal already watches the foreground state of the service. */
    private var foregroundWatchStarted = false

    /** Whether the connection of the own controller is still running. */
    private var ownControllerConnecting = false
    private var serviceStartCommandReceived = false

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
                PlaybackDiagnostics.log("audio focus lost temporarily, resume=$resumeAfterTransientFocusLoss")
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Another app (navigation prompt, short announcement) is audible over us:
                // duck instead of pausing, and restore full volume on AUDIOFOCUS_GAIN.
                playbackManager.setDucked(true)
                Log.d(TAG, "Audio focus duck requested")
                PlaybackDiagnostics.log("audio focus duck requested")
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeAfterTransientFocusLoss = false
                playbackManager.setDucked(false)
                playbackManager.pauseForAudioFocus()
                Log.d(TAG, "Audio focus permanently lost")
                PlaybackDiagnostics.log("audio focus permanently lost")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                playbackManager.setDucked(false)
                val shouldResume = resumeAfterTransientFocusLoss
                resumeAfterTransientFocusLoss = false
                Log.d(TAG, "Audio focus regained; resume=$shouldResume")
                PlaybackDiagnostics.log("audio focus regained, resume=$shouldResume")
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

    /**
     * Returns the raw [AudioManager] result code: GRANTED, DELAYED or FAILED. Callers must
     * honour it — starting playback on a denied/delayed request plays over another app.
     */
    private fun requestSystemAudioFocus(): Int {
        val am = audioManager ?: return AudioManager.AUDIOFOCUS_REQUEST_GRANTED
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
            am.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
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

            /**
             * The state the media session has to see. The ExoPlayer is idle between two
             * items - setMediaItem() resets it and it stays idle until prepare() has
             * finished. Media3 reads that as "the session has nothing to play" and cancels
             * the media notification, which also drops the foreground service. While the app
             * is still playing, ready is reported instead.
             */
            private fun sessionState(rawState: Int): Int {
                return sessionPlaybackState(
                    playerState = rawState,
                    hasPlayerError = getPlayerError() != null,
                    isPlaying = playbackManager.isPlaying.value
                )
            }

            override fun getPlaybackState(): Int {
                return sessionState(super.getPlaybackState())
            }

            override fun play() {
                Log.d(TAG, "play")
                PlaybackDiagnostics.log("command: play")
                resumeAfterTransientFocusLoss = false
                // No focus request here: PlaybackManager.play() requests focus itself and
                // honours a delayed/denied result instead of playing over another app.
                playbackManager.play()
            }

            override fun pause() {
                Log.d(TAG, "pause")
                PlaybackDiagnostics.log("command: pause")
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

            // This ForwardingPlayer is permanently bound to one ExoPlayer instance.
            // Read state from that same instance: mixing values from PlaybackManager.activePlayer
            // with events emitted by the wrapped player can desynchronise MediaSession's
            // PlayerInfo and leave MediaController with stale playWhenReady/position values.
            // When crossfade changes the active player, onActivePlayerChanged swaps the
            // complete forwarding player through MediaSession.setPlayer().
            override fun getPlayWhenReady(): Boolean = super.getPlayWhenReady()

            override fun isPlaying(): Boolean = super.isPlaying

            override fun getCurrentPosition(): Long = super.getCurrentPosition()

            override fun getBufferedPosition(): Long = super.getBufferedPosition()

            override fun isCurrentMediaItemSeekable(): Boolean {
                return super.isCurrentMediaItemSeekable || getDuration() > 0L
            }

            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
                    .add(Player.COMMAND_GET_TIMELINE)
                    .add(Player.COMMAND_GET_METADATA)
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
                    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_GET_TIMELINE,
                    Player.COMMAND_GET_METADATA,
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
        PlaybackDiagnostics.log("service created")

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
            when (val result = requestSystemAudioFocus()) {
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> true
                AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                    // Another app currently holds focus (ducked/short). Don't start yet:
                    // the GAIN callback resumes playback via resumeAfterTransientFocusLoss.
                    resumeAfterTransientFocusLoss = true
                    Log.d(TAG, "Audio focus delayed; playback will resume on gain")
                    PlaybackDiagnostics.log("audio focus delayed")
                    false
                }
                else -> {
                    Log.d(TAG, "Audio focus denied: $result")
                    PlaybackDiagnostics.log("audio focus denied: $result")
                    false
                }
            }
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
                PlaybackDiagnostics.log("Android refused to promote the service to the foreground")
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

        // The notification provider is set before the session is added. Media3 creates its
        // notification manager with the provider, and the manager is the one that watches the
        // sessions of this service.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(NOTIFICATION_CHANNEL_ID)
                .build()
        )

        val initialForwarder = forwarderFor(p1)
        sessionPlayer = initialForwarder
        val session = MediaSession.Builder(this, initialForwarder)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()
        mediaSession = session

        // Keep the session private while the app is merely open. Media3 starts observing a
        // session (and may publish its media notification) only after addSession(). We defer
        // that registration until PlaybackManager reports actual playback, matching the
        // expected Android media-controls lifecycle: launch is silent, first play publishes.
        PlaybackDiagnostics.log("media session created but not published: id=" + session.id)

        // The controller is connected only after registration. Connecting it at service
        // startup would make Media3 observe an idle session and could publish a blank player.

        playbackManager.onActivePlayerChanged = { newActivePlayer ->
            try {
                val forwarder = forwarderFor(newActivePlayer)
                if (sessionPlayer !== forwarder) {
                    sessionPlayer = forwarder
                    mediaSession?.setPlayer(forwarder)
                    PlaybackDiagnostics.log(
                        "session player swapped: track=" + playbackManager.currentTrack.value?.title +
                            " raw=" + newActivePlayer.currentMediaItem?.mediaMetadata?.title
                    )
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error updating player in mediaSession: ${t.message}")
            }
        }

        // StateFlow replays the current value on collection, so this also covers a service
        // restart while playback is already active. A pause does not unregister the session:
        // Android keeps the same controls visible and can resume through the same session.
        serviceScope.launch {
            playbackManager.isPlaying.collect { playing ->
                if (playing) publishMediaSession()
            }
        }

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

    /**
     * Registers the session exactly once, at the first real playback start. The session
     * remains registered across pauses and track changes so system controls never flicker.
     */
    @OptIn(UnstableApi::class)
    private fun publishMediaSession() {
        val session = mediaSession ?: return
        if (sessionPublicationStarted || isSessionAdded(session)) return
        sessionPublicationStarted = true
        try {
            addSession(session)
            val registered = isSessionAdded(session)
            Log.d(TAG, "Media session published after playback: id=${session.id} registered=$registered")
            PlaybackDiagnostics.log("media session published after playback: id=${session.id} registered=$registered")
            if (registered && serviceStartCommandReceived && ownController == null && !ownControllerConnecting) {
                connectOwnController()
            }
            if (!registered) sessionPublicationStarted = false
        } catch (t: Throwable) {
            sessionPublicationStarted = false
            Log.e(TAG, "Could not publish media session", t)
            PlaybackDiagnostics.log("media session publish failed: " + t.javaClass.simpleName + ": " + t.message)
        }
    }

    /**
     * Connects a controller to this service's own session.
     *
     * Media3 watches the sessions of a service through their controllers: the notification
     * manager of the service asks the controller for the state and the queue of the session,
     * and only then does it create the media notification and promote the service to the
     * foreground. A session that was only added to the service stays invisible to that part
     * of Media3, and the service stays an ordinary background service that Android stops.
     *
     * The reference player (InterTune) is built the same way: the connection of its player is
     * a MediaController of the app's own service.
     */
    private fun connectOwnController() {
        try {
            ownControllerState = "connecting"
            ownControllerConnecting = true
            val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
            val future = MediaController.Builder(this, token)
                .setApplicationLooper(Looper.getMainLooper())
                .buildAsync()
            future.addListener({
                try {
                    val controller = future.get()
                    ownController = controller
                    ownControllerConnecting = false
                    val connected = controller.isConnected
                    ownControllerState = if (connected) "connected" else "not connected"
                    Log.d(TAG, "Own media controller connected: " + connected)
                    PlaybackDiagnostics.log("own controller connected: " + connected)
                } catch (t: Throwable) {
                    ownControllerConnecting = false
                    ownControllerState = "failed: " + t.javaClass.simpleName + ": " + t.message +
                        "\n" + Log.getStackTraceString(t)
                    Log.w(TAG, "Own media controller could not connect", t)
                    PlaybackDiagnostics.log("own controller failed: " + ownControllerState)
                }
            }, Executor { it.run() })
        } catch (t: Throwable) {
            ownControllerConnecting = false
            ownControllerState = "failed: " + t.javaClass.simpleName + ": " + t.message +
                "\n" + Log.getStackTraceString(t)
            Log.w(TAG, "Own media controller could not be created", t)
            PlaybackDiagnostics.log("own controller creation failed: " + ownControllerState)
        }
    }

    /**
     * Whether Android lists this service in the foreground right now.
     *
     * Since Android 8 the list of running services shows the services of the app itself and
     * of no other app, which is exactly what is needed here: it is the system's own answer
     * to the question whether the playback is protected from being stopped.
     */
    @Suppress("DEPRECATION")
    private fun isServiceInForeground(): Boolean? {
        return try {
            val manager = getSystemService(ActivityManager::class.java)
            manager?.getRunningServices(Int.MAX_VALUE)
                ?.firstOrNull { it.service == ComponentName(this, PlaybackService::class.java) }
                ?.foreground
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Writes the state of the foreground service into the journal every few seconds.
     *
     * The journal has to show what Android thinks of the service: whether it is in the
     * foreground, whether Media3 holds it there, and how many controllers watch the session.
     * Those three numbers tell apart the reasons why the playback can end.
     */
    @OptIn(UnstableApi::class)
    private fun startForegroundWatch() {
        serviceScope.launch {
            while (true) {
                delay(10_000)
                val session = mediaSession
                PlaybackDiagnostics.log(
                    "watch: systemFg=" + isServiceInForeground() +
                        " media3Fg=" + foregroundDecision +
                        " ongoing=" + runCatching { isPlaybackOngoing }.getOrDefault(false) +
                        " ownController=" + ownControllerState +
                        " controllerPwr=" + ownController?.playWhenReady +
                        " controllerState=" + ownController?.playbackState +
                        " controllerPos=" + ownController?.currentPosition +
                        " controllerDur=" + ownController?.duration +
                        " appPlaying=" + playbackManager.isPlaying.value
                )
                session?.let { PlaybackDiagnostics.log(sessionStateLine(it)) }
            }
        }
    }

    /**
     * Returns the forwarding wrapper for a player, creating it once per player instance.
     */
    private fun forwarderFor(player: ExoPlayer): ForwardingPlayer {
        sessionPlayers[player]?.let { return it }
        val forwarder = createForwardingPlayer(player)
        sessionPlayers[player] = forwarder
        return forwarder
    }

    /**
     * Keeps the playback service in the foreground while the media session has content.
     *
     * Media3 stops the foreground service as soon as the session's player is paused. For a
     * music player that is fatal: the service becomes a background service, the system stops
     * it shortly afterwards, and playback and the media notification die with it. Keeping the
     * foreground state means that a transient audio-focus interruption no longer ends the
     * playback - the service survives and the resume-on-focus-gain path can still run.
     */
    @OptIn(UnstableApi::class)
    override fun onUpdateNotificationAsync(
        session: MediaSession,
        startInForegroundRequired: Boolean
    ): ListenableFuture<Void?> {
        val hasContent = !session.player.currentTimeline.isEmpty
        val alreadyInForeground = isPlaybackOngoing
        val playing = playbackManager.isPlaying.value
        val keepInForeground = shouldKeepPlaybackServiceInForeground(
            hasContent = hasContent,
            startInForegroundRequired = startInForegroundRequired,
            alreadyInForeground = alreadyInForeground,
            appIsPlaying = playing
        )

        Log.d(
            TAG,
            "Notification update: foreground=$keepInForeground content=$hasContent " +
                "required=$startInForegroundRequired playing=$playing was=$alreadyInForeground " +
                "playerState=${session.player.playbackState} " +
                "playWhenReady=${session.player.playWhenReady} " +
                "windows=${session.player.currentTimeline.windowCount}"
        )
        foregroundDecision = keepInForeground
        PlaybackDiagnostics.log(sessionStateLine(session))
        PlaybackDiagnostics.log(
            "notification update: foreground=$keepInForeground content=$hasContent " +
                "required=$startInForegroundRequired playing=$playing was=$alreadyInForeground " +
                "playerState=${session.player.playbackState} " +
                "playWhenReady=${session.player.playWhenReady} " +
                "windows=${session.player.currentTimeline.windowCount}"
        )

        // Media3 1.11.1 lets the service pass its foreground decision directly to the
        // notification manager. The synchronous callback cannot override the manager's
        // original startInForegroundRequired value.
        return super.onUpdateNotificationAsync(session, keepInForeground)
    }

    /**
     * What the media session tells Media3 about the playback.
     *
     * The notification is built from these values: a notification with the wrong track, a
     * stuck progress bar or no time at all means that the session reports something else
     * than the player does. The line is written into the journal on every notification
     * update, so an export shows both sides of it - what the session says and what the
     * player behind it really is.
     */
    private fun sessionStateLine(session: MediaSession): String {
        val player = session.player
        val raw = playbackManager.activePlayer
        val metadata = player.currentMediaItem?.mediaMetadata
        return "session: state=" + player.playbackState +
            " pwr=" + player.playWhenReady +
            " pos=" + player.currentPosition +
            " dur=" + player.duration +
            " buffered=" + player.bufferedPosition +
            " windows=" + player.currentTimeline.windowCount +
            " title=" + metadata?.title +
            " artist=" + metadata?.artist +
            " art=" + metadata?.artworkUri +
            " controllers=" + session.connectedControllers.size +
            " | raw: state=" + raw?.playbackState +
            " pos=" + raw?.currentPosition +
            " dur=" + raw?.duration +
            " title=" + raw?.currentMediaItem?.mediaMetadata?.title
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
        serviceStartCommandReceived = true

        // A service started only for lifecycle setup must not publish an idle session.
        // If playback was already active before this start command, connect now; otherwise
        // publishMediaSession() will connect the controller after the first real Play.
        if (mediaSession?.let { isSessionAdded(it) } == true && ownController == null && !ownControllerConnecting) {
            connectOwnController()
        }
        if (!foregroundWatchStarted) {
            foregroundWatchStarted = true
            startForegroundWatch()
        }
        return START_STICKY
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        // Do not expose an idle session to system controllers before the first Play.
        return mediaSession?.takeIf { isSessionAdded(it) }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away from Recents is an explicit request to close the player.
        // This is intentionally different from pressing Home or switching apps: those only
        // trigger Activity.onStop(), while onTaskRemoved() is called when the task is removed.
        Log.d(TAG, "onTaskRemoved: stopping playback and removing media session")
        PlaybackDiagnostics.log("task removed (swiped away): stopping playback and removing media session")

        try {
            playbackManager.stop()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not stop playback after task removal", t)
            PlaybackDiagnostics.log("task removal playback stop failed: " + t.javaClass.simpleName)
        }

        resumeAfterTransientFocusLoss = false
        abandonSystemAudioFocus()

        // Remove the session from Media3 before stopping the service so the system media
        // notification is cancelled immediately rather than leaving stale controls behind.
        mediaSession?.let { session ->
            try {
                if (isSessionAdded(session)) {
                    removeSession(session)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Could not remove media session after task removal", t)
                PlaybackDiagnostics.log("task removal session removal failed: " + t.javaClass.simpleName)
            }
        }

        super.onTaskRemoved(rootIntent)
        stopSelf()
    }

    override fun onDestroy() {
        // Read before the session is released: the registration tells whether Media3 ever
        // watched this session, and without it there was never a notification.
        val sessionRegistered = mediaSession?.let { isSessionAdded(it) } ?: false
        PlaybackDiagnostics.log(
            "service destroyed: foreground=$foregroundDecision " +
                "playerState=${playbackManager.activePlayer?.playbackState} " +
                "playing=${playbackManager.isPlaying.value} " +
                "sessionRegistered=$sessionRegistered"
        )
        Log.d(
            TAG,
            "onDestroy: foreground=$foregroundDecision " +
                "playerState=${playbackManager.activePlayer?.playbackState} " +
                "playing=${playbackManager.isPlaying.value} " +
                "sessionRegistered=$sessionRegistered " +
                "track=${playbackManager.currentTrack.value?.title}"
        )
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
        try {
            ownController?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not release the own media controller: " + t.message)
        }
        ownController = null
        mediaSession?.run {
            release()
            mediaSession = null
        }
        sessionPlayer = null
        sessionPlayers.clear()
        // detachPlayer() releases both players, including a secondary one that only the
        // manager knows about (it is created lazily during playback).
        playbackManager.detachPlayer()
        player1 = null
        player2 = null
        super.onDestroy()
    }
}
