package com.example.service

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.minecraft.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.amr.AmrExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import com.example.data.local.AppDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.model.AudioTrackSpecs
import com.example.data.model.EqualizerBand
import com.example.data.model.EqualizerPreset
import com.example.data.model.RepeatMode
import com.example.data.model.ReverbPreset
import com.example.data.model.Track
import com.example.data.repository.MusicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.DataInputStream
import java.util.ArrayDeque

/**
 * Matches every queue occurrence to its stable entry id.
 *
 * The fast path (same media ids in the same order) is allocation free; a full rebuild only
 * happens when the queue identity really changed. Occurrences of the same media id keep
 * their own id, so a queue may contain the same track twice.
 */
internal fun computeQueueEntryIds(
    previousTracks: List<Track>,
    previousIds: List<Long>,
    tracks: List<Track>,
    nextEntryId: () -> Long
): List<Long> {
    if (previousIds.size == previousTracks.size && previousTracks.size == tracks.size &&
        previousTracks.indices.all { previousTracks[it].id == tracks[it].id }
    ) {
        return previousIds
    }
    val idsByMediaId = HashMap<Long, ArrayDeque<Long>>()
    previousTracks.forEachIndexed { index, track ->
        val entryId = previousIds.getOrNull(index) ?: nextEntryId()
        idsByMediaId.getOrPut(track.id) { ArrayDeque() }.addLast(entryId)
    }
    return tracks.map { track ->
        idsByMediaId[track.id]?.pollFirst() ?: nextEntryId()
    }
}

data class PlaybackQueueState(
    val tracks: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val entryIds: List<Long> = emptyList()
)

@OptIn(UnstableApi::class)
class PlaybackManager private constructor(private val context: Context) {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val database = AppDatabase.getInstance(context)
    val repository = MusicRepository(context, database)
    val settingsDataStore = SettingsDataStore(context)

    // Dual-player architecture for seamless crossfading
    private var playerA: ExoPlayer? = null
    private var playerB: ExoPlayer? = null
    private var activePlayerIndex: Int = 0 // 0 -> playerA, 1 -> playerB

    val activePlayer: ExoPlayer?
        get() = if (activePlayerIndex == 0) playerA else playerB

    val secondaryPlayer: ExoPlayer?
        get() = if (activePlayerIndex == 0) playerB else playerA

    val exoPlayer: ExoPlayer?
        get() = activePlayer

    var onActivePlayerChanged: ((ExoPlayer) -> Unit)? = null

    /**
     * Requests system audio focus and returns whether it was granted. A delayed request
     * keeps playback pending (the service resumes on AUDIOFOCUS_GAIN); a denied one must
     * not start playback over another app.
     */
    var onRequestAudioFocus: (() -> Boolean)? = null
    var onUserPlaybackPauseRequested: (() -> Unit)? = null
    var onUserPlaybackStartRequested: (() -> Unit)? = null

    val visualizerController = AudioVisualizerController(serviceScope).apply {
        frameDelayMs = com.example.ui.util.DevicePerformanceHelper.getVisualizerDelayMs(context)
    }
    val equalizerController = EqualizerController()
    val volumeCoordinator = PlayerVolumeCoordinator()
    val replayGainController = ReplayGainController(context, volumeCoordinator)
    val crossfadeController = CrossfadeController(serviceScope, volumeCoordinator)

    fun createPlayerAudioProcessors(): Array<androidx.media3.common.audio.AudioProcessor> {
        val eq = com.example.service.audio.RhythmEqualizerProcessor().apply {
            setParent(equalizerController.equalizerProcessor)
        }
        val bass = com.example.service.audio.RhythmBassBoostProcessor().apply {
            setParent(equalizerController.bassBoostProcessor)
        }
        val spatial = com.example.service.audio.RhythmSpatializationProcessor().apply {
            setParent(equalizerController.spatializationProcessor)
        }
        val reverb = com.example.service.audio.RhythmReverbProcessor().apply {
            setParent(equalizerController.reverbProcessor)
        }
        val tee = TeeAudioProcessor(visualizerController.audioBufferSink)
        return arrayOf(eq, bass, spatial, reverb, tee)
    }

    // Playback States
    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playbackPosition = MutableStateFlow(0L)
    val playbackPosition: StateFlow<Long> = _playbackPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private var shuffleIndices: MutableList<Int> = mutableListOf()
    private var shufflePosition: Int = -1

    private fun rebuildShuffleOrder(startIndex: Int = _queueIndex.value) {
        val q = _queue.value
        if (q.isEmpty()) {
            shuffleIndices.clear()
            shufflePosition = -1
            return
        }
        val indices = q.indices.toMutableList()
        if (startIndex in indices) {
            indices.remove(startIndex)
            indices.shuffle()
            indices.add(0, startIndex)
            shufflePosition = 0
        } else {
            indices.shuffle()
            shufflePosition = 0
        }
        shuffleIndices = indices
    }

    private val _queueState = MutableStateFlow(PlaybackQueueState())
    private var nextQueueEntryId: Long = 1L
    val queueState: StateFlow<PlaybackQueueState> = _queueState.asStateFlow()
    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()
    private val _queueIndex = MutableStateFlow(-1)
    val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()

    /**
     * Stable identity for every occurrence in the queue.
     *
     * Entry ids are matched by media id, not by the whole Track object: editing a track's
     * metadata replaces the object but must not change the row's identity, otherwise a
     * pending "remove this row" action would silently target nothing.
     */
    private fun reconcileQueueEntryIds(tracks: List<Track>): List<Long> {
        val previous = _queueState.value
        return computeQueueEntryIds(
            previousTracks = previous.tracks,
            previousIds = previous.entryIds,
            tracks = tracks,
            nextEntryId = { nextQueueEntryId++ }
        )
    }

    private fun publishQueue(tracks: List<Track>, index: Int, entryIds: List<Long>? = null) {
        val stableIds = entryIds?.takeIf { it.size == tracks.size } ?: reconcileQueueEntryIds(tracks)
        val snapshot = PlaybackQueueState(
            tracks = tracks.toList(),
            currentIndex = index.takeIf { it in tracks.indices } ?: -1,
            entryIds = stableIds.toList()
        )
        _queueState.value = snapshot
        _queue.value = snapshot.tracks
        _queueIndex.value = snapshot.currentIndex
    }

    private val _sleepTimerRemainingMillis = MutableStateFlow<Long?>(null)
    val sleepTimerRemainingMillis: StateFlow<Long?> = _sleepTimerRemainingMillis.asStateFlow()

    private val _sleepTimerMode = MutableStateFlow(0) // 0 = off, -1 = end of track, > 0 minutes
    val sleepTimerMode: StateFlow<Int> = _sleepTimerMode.asStateFlow()

    private val _equalizerBands = MutableStateFlow<List<EqualizerBand>>(emptyList())
    val equalizerBands: StateFlow<List<EqualizerBand>> = _equalizerBands.asStateFlow()

    private val _equalizerPreset = MutableStateFlow(EqualizerPreset.FLAT)
    val equalizerPreset: StateFlow<EqualizerPreset> = _equalizerPreset.asStateFlow()

    private val _isEqualizerEnabled = MutableStateFlow(true)
    val isEqualizerEnabled: StateFlow<Boolean> = _isEqualizerEnabled.asStateFlow()

    private val _eqPreamp = MutableStateFlow(0)
    val eqPreamp: StateFlow<Int> = _eqPreamp.asStateFlow()

    private val _isBassBoostEnabled = MutableStateFlow(false)
    val isBassBoostEnabled: StateFlow<Boolean> = _isBassBoostEnabled.asStateFlow()

    private val _bassBoostStrength = MutableStateFlow(0)
    val bassBoostStrength: StateFlow<Int> = _bassBoostStrength.asStateFlow()

    private val _isVirtualizerEnabled = MutableStateFlow(false)
    val isVirtualizerEnabled: StateFlow<Boolean> = _isVirtualizerEnabled.asStateFlow()

    private val _virtualizerStrength = MutableStateFlow(0)
    val virtualizerStrength: StateFlow<Int> = _virtualizerStrength.asStateFlow()

    private val _isReverbEnabled = MutableStateFlow(false)
    val isReverbEnabled: StateFlow<Boolean> = _isReverbEnabled.asStateFlow()

    private val _reverbPreset = MutableStateFlow(ReverbPreset.NONE)
    val reverbPreset: StateFlow<ReverbPreset> = _reverbPreset.asStateFlow()

    private val _isLoudnessEnabled = MutableStateFlow(false)
    val isLoudnessEnabled: StateFlow<Boolean> = _isLoudnessEnabled.asStateFlow()

    private val _loudnessGain = MutableStateFlow(0)
    val loudnessGain: StateFlow<Int> = _loudnessGain.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackPitch = MutableStateFlow(1.0f)
    val playbackPitch: StateFlow<Float> = _playbackPitch.asStateFlow()

    private val _isReplayGainEnabled = MutableStateFlow(true)
    val isReplayGainEnabled: StateFlow<Boolean> = _isReplayGainEnabled.asStateFlow()

    private val _isCrossfadeEnabled = MutableStateFlow(true)
    val isCrossfadeEnabled: StateFlow<Boolean> = _isCrossfadeEnabled.asStateFlow()

    private val _crossfadeDurationSeconds = MutableStateFlow(4)
    val crossfadeDurationSeconds: StateFlow<Int> = _crossfadeDurationSeconds.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _trackAudioSpecs = MutableStateFlow<AudioTrackSpecs?>(null)
    val trackAudioSpecs: StateFlow<AudioTrackSpecs?> = _trackAudioSpecs.asStateFlow()

    val visualizerData: StateFlow<FloatArray> get() = visualizerController.rawFftData
    val visualizerWaveform: StateFlow<FloatArray> get() = visualizerController.waveformData
    val audioAmplitude: StateFlow<Float> get() = visualizerController.amplitude

    fun onAudioPermissionGranted() {
        visualizerController.onPermissionGranted()
    }

    private var positionProgressJob: Job? = null
    private var secondaryPlayerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var currentAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    /**
     * Time of the last user seek. While scrubbing (especially with the cassette skin,
     * which seeks on every drag event) the position tracker must not interpret a pass
     * through the last crossfade window as "track is ending": the track would switch
     * in the middle of the user's drag.
     */
    private var lastSeekAtElapsedMs: Long = 0L

    init {
        // Called from the visualizer thread 30-50 times per second. Hopping to the main
        // thread for every sample frame was pure scheduler churn; the controller is
        // thread-safe and posts its own gain updates to the audio handler.
        visualizerController.onRmsCalculated = { rms ->
            try {
                replayGainController.onAudioBufferRms(rms)
            } catch (t: Throwable) {
                Log.w("PlaybackManager", "Error in onAudioBufferRms: ${t.message}")
            }
        }

        visualizerController.onAudioFormatDetected = { sampleRate, channels, encoding ->
            serviceScope.launch {
                try {
                    val currentSpecs = _trackAudioSpecs.value
            // Visualizer encoding describes decoded PCM, not the source file.
            if (currentSpecs != null) {
                _trackAudioSpecs.value = currentSpecs.copy(
                    sampleRateHz = if (sampleRate > 0) sampleRate else currentSpecs.sampleRateHz,
                    channelCount = if (channels > 0) channels else currentSpecs.channelCount
                )
            }
        } catch (t: Throwable) {
            Log.w("PlaybackManager", "Error in onAudioFormatDetected: ${t.message}")
        }
    }
}

        serviceScope.launch {
            // Restore settings
            _repeatMode.value = settingsDataStore.repeatModeFlow.first()
            _isShuffle.value = settingsDataStore.shuffleEnabledFlow.first()
            _isEqualizerEnabled.value = settingsDataStore.eqEnabledFlow.first()
            _equalizerPreset.value = settingsDataStore.eqPresetFlow.first()
            _eqPreamp.value = settingsDataStore.eqPreampFlow.first()
            _isBassBoostEnabled.value = settingsDataStore.bassBoostEnabledFlow.first()
            _bassBoostStrength.value = settingsDataStore.bassBoostStrengthFlow.first()
            _isVirtualizerEnabled.value = settingsDataStore.virtualizerEnabledFlow.first()
            _virtualizerStrength.value = settingsDataStore.virtualizerStrengthFlow.first()
            _isReverbEnabled.value = settingsDataStore.reverbEnabledFlow.first()
            _reverbPreset.value = settingsDataStore.reverbPresetFlow.first()
            _isLoudnessEnabled.value = settingsDataStore.loudnessEnabledFlow.first()
            _loudnessGain.value = settingsDataStore.loudnessGainFlow.first()
            _playbackSpeed.value = settingsDataStore.playbackSpeedFlow.first()
            _playbackPitch.value = settingsDataStore.playbackPitchFlow.first()
            _isReplayGainEnabled.value = settingsDataStore.replayGainEnabledFlow.first()
            replayGainController.setEnabled(_isReplayGainEnabled.value)

            equalizerController.setEnabled(_isEqualizerEnabled.value)
            equalizerController.setPreamp(_eqPreamp.value)
            equalizerController.applyPreset(_equalizerPreset.value)
            val savedEqLevels = settingsDataStore.eqLevelsFlow.first()
            if (savedEqLevels.isNotEmpty()) {
                equalizerController.setLevels(savedEqLevels)
            }
            _equalizerBands.value = equalizerController.getBands()

            _isCrossfadeEnabled.value = settingsDataStore.crossfadeEnabledFlow.first()
            _crossfadeDurationSeconds.value = settingsDataStore.crossfadeDurationSecondsFlow.first()
            crossfadeController.isEnabled = _isCrossfadeEnabled.value
            crossfadeController.durationSeconds = _crossfadeDurationSeconds.value

            launch {
                combine(
                    settingsDataStore.visualizerBandsFlow,
                    settingsDataStore.visualizerSensitivityFlow
                ) { bands, sens ->
                    visualizerController.updateConfig(bands, sens)
                }.collect()
            }
        }

        // The queue used to be restored synchronously here, before the first frame: it read
        // SharedPreferences on the main thread and then issued a blocking Room query, which
        // (allowMainThreadQueries is off) only ever threw and was swallowed. restoreSavedQueueAndTrack()
        // below already does the same work off the main thread.
        serviceScope.launch {
            restoreSavedQueueAndTrack()
        }
    }

    private data class PendingPlay(val track: Track, val startPaused: Boolean, val positionMs: Long)
    private var pendingPlayTrack: PendingPlay? = null

    private fun createPlayerListener(isPlayerA: Boolean) = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val isThisPlayerActive = (isPlayerA && activePlayerIndex == 0) || (!isPlayerA && activePlayerIndex == 1)
            if (isThisPlayerActive) {
                val player = if (isPlayerA) playerA else playerB
                // Keep the UI in the playing state while a seek temporarily moves
                // ExoPlayer into BUFFERING. playWhenReady reflects the user's intent;
                // isPlaying remains the actual state used by the visualizer/tracker.
                _isPlaying.value = isPlaying || player?.playWhenReady == true
                visualizerController.onPlaybackStateChanged(isPlaying)
                if (isPlaying) {
                    startPositionTracking()
                    scheduleSecondaryPlayer()
                } else if (!crossfadeController.isCrossfading) {
                    stopPositionTracking()
                    saveCurrentState()
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val isThisPlayerActive = (isPlayerA && activePlayerIndex == 0) || (!isPlayerA && activePlayerIndex == 1)
            val player = if (isPlayerA) playerA else playerB
            Log.d("TempPlayer", "Player state: ${playbackState} (active=$isThisPlayerActive)")
            PlaybackDiagnostics.log("player state: ${playbackState} active=$isThisPlayerActive")

            if (isThisPlayerActive && player != null) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        val realDuration = player.duration
                        if (realDuration > 0) {
                            _duration.value = realDuration
                            // Synchronize real duration with database & current track
                            _currentTrack.value?.let { track ->
                                if (shouldSyncDuration(track.duration, realDuration)) {
                                    _currentTrack.value = track.copy(duration = realDuration)
                                    serviceScope.launch {
                                        repository.updateTrackDuration(track.id, realDuration)
                                    }
                                }
                            }
                        }
                        updateAudioSpecsFromPlayer(player)

                        val currentSessionId = player.audioSessionId
                        if (currentSessionId > 0 && currentSessionId != currentAudioSessionId) {
                            currentAudioSessionId = currentSessionId
                            visualizerController.attachToAudioSession(currentSessionId)
                            replayGainController.attachToAudioSession(currentSessionId, _isReplayGainEnabled.value)
                            applyAudioEffectsToSession(currentSessionId)
                        }
                    }
                    Player.STATE_ENDED -> {
                        if (_sleepTimerMode.value == -1) {
                            pause()
                            cancelSleepTimer()
                        } else if (!crossfadeController.isCrossfading) {
                            handleTrackEnded()
                        }
                    }
                    else -> {}
                }
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val isThisPlayerActive = (isPlayerA && activePlayerIndex == 0) || (!isPlayerA && activePlayerIndex == 1)
            val player = if (isPlayerA) playerA else playerB
            if (isThisPlayerActive && player != null) {
                val realDuration = player.duration
                if (realDuration > 0 && _duration.value != realDuration) {
                    _duration.value = realDuration
                    _currentTrack.value?.let { track ->
                        if (shouldSyncDuration(track.duration, realDuration)) {
                            _currentTrack.value = track.copy(duration = realDuration)
                            serviceScope.launch {
                                repository.updateTrackDuration(track.id, realDuration)
                            }
                        }
                    }
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            val isThisPlayerActive = (isPlayerA && activePlayerIndex == 0) || (!isPlayerA && activePlayerIndex == 1)
            val player = if (isPlayerA) playerA else playerB
            if (isThisPlayerActive && player != null) {
                _playbackPosition.value = player.currentPosition
            }
        }

        override fun onMetadata(metadata: Metadata) {
            val isThisPlayerActive = (isPlayerA && activePlayerIndex == 0) || (!isPlayerA && activePlayerIndex == 1)
            if (isThisPlayerActive) {
                replayGainController.onMetadata(metadata)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val isThisPlayerActive = (isPlayerA && activePlayerIndex == 0) || (!isPlayerA && activePlayerIndex == 1)
            val player = if (isPlayerA) playerA else playerB
            if (isThisPlayerActive && player != null) {
                updateAudioSpecsFromPlayer(player)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val isThisPlayerActive = (isPlayerA && activePlayerIndex == 0) || (!isPlayerA && activePlayerIndex == 1)
            // The error used to be swallowed: only the UI message was set. A decoding or
            // audio-sink failure is one of the ways the session can end up idle, and it must
            // be visible in the exported logs.
            Log.e("TempPlayer", "Playback error (code=${error.errorCode}): ${error.localizedMessage}", error)
            PlaybackDiagnostics.log("playback error code=${error.errorCode}: ${error.localizedMessage}")
            if (isThisPlayerActive) {
                _errorMessage.value = "Не удалось воспроизвести файл: ${error.localizedMessage ?: "ошибка декодирования"}"
                _isPlaying.value = false
                visualizerController.onPlaybackStateChanged(false)
            }
        }
    }

    private val playerAListener = createPlayerListener(isPlayerA = true)
    private val playerBListener = createPlayerListener(isPlayerA = false)

    fun startServiceIfNeeded() {
        try {
            val intent = Intent(context, PlaybackService::class.java)
            context.startService(intent)
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Failed to start PlaybackService", e)
        }
    }

    fun attachPlayers(player1: ExoPlayer, player2: ExoPlayer? = null) {
        if (playerA === player1 && playerB === player2) return

        playerA?.removeListener(playerAListener)
        playerB?.removeListener(playerBListener)

        playerA = player1
        playerB = player2
        activePlayerIndex = 0

        player1.addListener(playerAListener)
        player2?.addListener(playerBListener)

        volumeCoordinator.attach(player1)
        player2?.let(volumeCoordinator::attach)
        replayGainController.attachPlayer(player1)

        visualizerController.ensureStarted()
        visualizerController.onPlaybackStateChanged(_isPlaying.value)

        val currentSessionId = player1.audioSessionId
        if (currentSessionId > 0 && currentSessionId != currentAudioSessionId) {
            currentAudioSessionId = currentSessionId
            visualizerController.attachToAudioSession(currentSessionId)
            replayGainController.attachToAudioSession(currentSessionId, _isReplayGainEnabled.value)
            applyAudioEffectsToSession(currentSessionId)
        }

        // Restore pending playback if service was started on-demand or restored on launch
        val pending = pendingPlayTrack
        if (pending != null) {
            pendingPlayTrack = null
            executePlay(player1, pending.track, startPaused = pending.startPaused)
            // Carry the position together with the pending track. Reading a separately
            // persisted "last position" here can apply the previous track's position if
            // asynchronous DataStore writes have not caught up with the track change.
            if (pending.positionMs > 0L) {
                player1.seekTo(pending.positionMs)
            }
            _playbackPosition.value = pending.positionMs
        } else if (player1.currentMediaItem == null && _currentTrack.value != null) {
            val track = _currentTrack.value!!
            executePlay(player1, track, startPaused = !_isPlaying.value)
            val pos = _playbackPosition.value
            if (pos > 0) {
                player1.seekTo(pos)
            }
        } else {
            // Restore playback position if returning
            serviceScope.launch {
                val lastPos = settingsDataStore.lastPositionFlow.first()
                if (lastPos > 0 && _playbackPosition.value == 0L) {
                    _playbackPosition.value = lastPos
                    player1.seekTo(lastPos)
                }
            }
        }
    }

    fun attachPlayer(player: ExoPlayer) {
        attachPlayers(player, null)
    }

    fun detachPlayer() {
        stopPositionTracking()
        secondaryPlayerJob?.cancel()
        secondaryPlayerJob = null
        cancelSleepTimer()
        crossfadeController.release()
        playerA?.removeListener(playerAListener)
        playerB?.removeListener(playerBListener)
        // Release both here: the second player may have been created lazily by this manager,
        // so PlaybackService's own player2 field can still be null when the service dies.
        playerA?.let(volumeCoordinator::release)
        playerB?.let(volumeCoordinator::release)
        try {
            playerA?.release()
        } catch (_: Exception) {}
        try {
            playerB?.release()
        } catch (_: Exception) {}
        playerA = null
        playerB = null
        visualizerController.onPlaybackStateChanged(false)
        visualizerController.resetBuffers()
        // Stop the frame loop too: without this it outlived the service and kept allocating
        // buffers every 20-33 ms until the process died. attachPlayers() restarts it.
        visualizerController.release()
        equalizerController.release()
        replayGainController.release()
        _isPlaying.value = false
    }

    /**
     * The single place where an ExoPlayer is constructed. PlaybackService used to keep its own
     * copy of this builder for player A while this class built player B, so any change (audio
     * attributes, extractor flags, processor chain) had to be applied twice and the two
     * instances could silently drift apart.
     *
     * Audio focus is never handled by the player itself: the service owns it so that the two
     * crossfading players do not compete for it. Listeners are attached by the caller.
     */
    @OptIn(UnstableApi::class)
    fun buildPlayer(): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioOffloadSupportProvider { _, _ -> AudioOffloadSupport.DEFAULT_UNSUPPORTED }
                    .setAudioProcessors(createPlayerAudioProcessors())
                    .build()
            }
        }

        val mediaSourceFactory = DefaultMediaSourceFactory(context, createExtractorsFactory())

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    private fun getOrCreateSecondaryPlayer(): ExoPlayer {
        val existing = secondaryPlayer
        if (existing != null) return existing
        val isForPlayerB = (activePlayerIndex == 0)
        val newPlayer = buildPlayer()
        // attachPlayers() normally wires the listener; a lazily created player must get it
        // here, otherwise its state changes and end-of-track would never be handled.
        if (isForPlayerB) {
            playerB = newPlayer
            newPlayer.addListener(playerBListener)
        } else {
            playerA = newPlayer
            newPlayer.addListener(playerAListener)
        }
        volumeCoordinator.attach(newPlayer)
        volumeCoordinator.setTransitionGain(newPlayer, equalizerTransitionGain)
        return newPlayer
    }

    /**
     * The second player exists only for crossfading, yet it used to be constructed inside
     * PlaybackService.onCreate - two complete ExoPlayer instances (renderers, audio sinks,
     * five processors each) before the first frame. Build it a few seconds into playback,
     * when the UI is idle. A crossfade that starts sooner still creates it on demand.
     */
    private fun scheduleSecondaryPlayer() {
        if (playerB != null || playerA == null) return
        if (!_isCrossfadeEnabled.value) return
        if (secondaryPlayerJob?.isActive == true) return
        secondaryPlayerJob = serviceScope.launch {
            delay(3_000L)
            if (playerB == null && playerA != null && _isCrossfadeEnabled.value) {
                try {
                    getOrCreateSecondaryPlayer()
                } catch (t: Throwable) {
                    Log.w("PlaybackManager", "Could not prepare secondary player: ${t.message}")
                }
            }
        }
    }

    private fun handleTrackEnded() {
        if (_sleepTimerMode.value == -1) {
            // Stop on end of current track
            pause()
            cancelSleepTimer()
            return
        }

        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                activePlayer?.seekTo(0)
                activePlayer?.play()
            }
            RepeatMode.ALL -> {
                nextTrack(autoPlayIfPaused = true)
            }
            RepeatMode.OFF -> {
                val nextIdx = getNextTrackIndex()
                if (nextIdx != null) {
                    if (_isShuffle.value && shuffleIndices.isNotEmpty()) {
                        val nextShufflePos = shufflePosition + 1
                        if (nextShufflePos in shuffleIndices.indices) {
                            shufflePosition = nextShufflePos
                        }
                    }
                    playTrackAtIndex(nextIdx, autoPlay = true)
                } else {
                    // Reached end of queue
                    activePlayer?.pause()
                    _isPlaying.value = false
                    activePlayer?.seekTo(0)
                    _playbackPosition.value = 0
                }
            }
        }
    }

    fun playWithShuffle(tracks: List<Track>, startTrack: Track? = null) {
        if (tracks.isEmpty()) return
        val chosenTrack = startTrack ?: tracks.random()
        setShuffle(true)
        playTrack(track = chosenTrack, newQueue = tracks)
    }

    fun playTrack(track: Track, newQueue: List<Track>? = null, startIndex: Int = -1, startPaused: Boolean = false) {
        try {
            crossfadeController.cancelCrossfade()

            val previousQueue = _queueState.value
            val selectedQueue = if (!newQueue.isNullOrEmpty()) newQueue else if (previousQueue.tracks.any { it.id == track.id }) previousQueue.tracks else listOf(track)
            val selectedIndex = when {
                !newQueue.isNullOrEmpty() && startIndex in selectedQueue.indices && selectedQueue[startIndex].id == track.id -> startIndex
                else -> selectedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            }
            publishQueue(selectedQueue, selectedIndex)
            if (_isShuffle.value) rebuildShuffleOrder(selectedIndex)

            _currentTrack.value = track
            _duration.value = if (track.duration > 0) track.duration else {
                if (track.size > 0) (track.size * 8000L / 192_000L).coerceAtLeast(30_000L) else 0L
            }
            _playbackPosition.value = 0L
            visualizerController.resetBuffers()
            updateAudioSpecsForTrack(track, activePlayer)

            val player = activePlayer
            if (player == null) {
                pendingPlayTrack = PendingPlay(track, startPaused, _playbackPosition.value)
                saveCurrentState()
                startServiceIfNeeded()
                return
            }
            // Stop secondary player to prevent concurrent playback
            secondaryPlayer?.let { sec ->
                try {
                    sec.stop()
                    sec.clearMediaItems()
                    volumeCoordinator.setCrossfadeGain(sec, 1f)
                    volumeCoordinator.setReplayGain(sec, 1f)
                    volumeCoordinator.setTransitionGain(sec, 1f)
                } catch (_: Exception) {}
            }
            executePlay(player, track, startPaused)
            saveCurrentState()
        } catch (t: Throwable) {
            Log.e("PlaybackManager", "Error in playTrack: ${t.message}", t)
            _errorMessage.value = "Ошибка воспроизведения: ${t.localizedMessage ?: "неизвестная ошибка"}"
        }
    }

    private fun createMediaItem(track: Track): MediaItem {
        val mediaMetadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.albumArtUri)
            .build()

        val mimeType = when {
            track.path.endsWith(".aac", ignoreCase = true) ||
                track.title.endsWith(".aac", ignoreCase = true) ||
                track.uriString.endsWith(".aac", ignoreCase = true) ||
                track.path.contains(".aac?", ignoreCase = true) -> MimeTypes.AUDIO_AAC
            track.path.endsWith(".mp3", ignoreCase = true) || track.title.endsWith(".mp3", ignoreCase = true) -> MimeTypes.AUDIO_MPEG
            track.path.endsWith(".flac", ignoreCase = true) || track.title.endsWith(".flac", ignoreCase = true) -> MimeTypes.AUDIO_FLAC
            track.path.endsWith(".wav", ignoreCase = true) || track.title.endsWith(".wav", ignoreCase = true) -> MimeTypes.AUDIO_WAV
            track.path.endsWith(".ogg", ignoreCase = true) || track.title.endsWith(".ogg", ignoreCase = true) -> MimeTypes.AUDIO_OGG
            track.path.endsWith(".m4a", ignoreCase = true) || track.title.endsWith(".m4a", ignoreCase = true) -> MimeTypes.AUDIO_MP4
            else -> null
        }

        return MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.uri)
            .apply {
                if (mimeType != null) {
                    setMimeType(mimeType)
                }
            }
            .setMediaMetadata(mediaMetadata)
            .build()
    }

    private fun executePlay(player: ExoPlayer, track: Track, startPaused: Boolean) {
        try {
            val mediaItem = createMediaItem(track)

            replayGainController.attachPlayer(player)
            replayGainController.onTrackChanged(track)
            player.playbackParameters = PlaybackParameters(_playbackSpeed.value, _playbackPitch.value)
            player.setMediaItem(mediaItem)
            player.prepare()
            if (startPaused) {
                player.playWhenReady = false
                _isPlaying.value = false
                visualizerController.onPlaybackStateChanged(false)
            } else {
                val focusGranted = onRequestAudioFocus?.invoke() ?: true
                if (focusGranted) {
                    setDucked(false)
                    player.playWhenReady = true
                    player.play()
                    _isPlaying.value = true
                    visualizerController.onPlaybackStateChanged(true)
                } else {
                    // Prepared but silent until focus is granted; the service resumes
                    // via play() on AUDIOFOCUS_GAIN when the request was only delayed.
                    player.playWhenReady = false
                    _isPlaying.value = false
                    visualizerController.onPlaybackStateChanged(false)
                }
            }
            onActivePlayerChanged?.invoke(player)
        } catch (t: Throwable) {
            Log.e("PlaybackManager", "Error in executePlay: ${t.message}", t)
            _errorMessage.value = "Ошибка воспроизведения: ${t.localizedMessage ?: "неизвестная ошибка"}"
        }
    }

    fun playTrackAtIndex(index: Int, autoPlay: Boolean) {
        crossfadeController.cancelCrossfade()
        val q = _queue.value
        if (index in q.indices) {
            // Preserve the selected queue occurrence. Calling playTrack(track) without
            // an explicit index resolves duplicate Track.id values to the first match.
            playTrack(
                track = q[index],
                newQueue = q,
                startIndex = index,
                startPaused = !autoPlay
            )
        }
    }

    fun togglePlayPause() {
        val player = activePlayer
        if (player != null && (player.isPlaying || player.playWhenReady)) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        Log.d("TempPlayer", "play")
        onUserPlaybackStartRequested?.invoke()
        val focusGranted = onRequestAudioFocus?.invoke() ?: true
        if (!focusGranted) {
            // Focus is delayed (the service resumes on AUDIOFOCUS_GAIN) or denied:
            // do not start playback over another app.
            return
        }
        setDucked(false)
        val player = activePlayer
        val track = _currentTrack.value
        if (player == null) {
            if (track != null) {
                pendingPlayTrack = PendingPlay(track, startPaused = false, positionMs = _playbackPosition.value)
            }
            startServiceIfNeeded()
            return
        }
        if ((player.playbackState == Player.STATE_IDLE || player.playerError != null) && track != null) {
            val resumePos = _playbackPosition.value
            executePlay(player, track, startPaused = false)
            if (resumePos > 0) {
                player.seekTo(resumePos)
            }
        } else if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
            player.play()
            _isPlaying.value = true
            visualizerController.onPlaybackStateChanged(true)
        } else if (player.currentMediaItem == null && track != null) {
            val resumePos = _playbackPosition.value
            executePlay(player, track, startPaused = false)
            if (resumePos > 0) {
                player.seekTo(resumePos)
            }
        } else {
            player.play()
            _isPlaying.value = true
            visualizerController.onPlaybackStateChanged(true)
        }
    }

    fun pause() {
        onUserPlaybackPauseRequested?.invoke()
        pauseForAudioFocus()
    }

    /**
     * Pauses both crossfade players without treating a system audio-focus interruption as
     * an explicit user pause. PlaybackService may resume after AUDIOFOCUS_GAIN when appropriate.
     */
    fun pauseForAudioFocus() {
        Log.d("TempPlayer", "pauseForAudioFocus")
        crossfadeController.cancelCrossfade()
        activePlayer?.pause()
        secondaryPlayer?.pause()
        _isPlaying.value = false
        visualizerController.onPlaybackStateChanged(false)
        stopPositionTracking()
        saveCurrentState()
    }

    /**
     * Ducks (or un-ducks) both players for a transient CAN_DUCK focus loss (e.g. a
     * navigation prompt speaking over the music). The duck is a separate coordinator
     * factor, so ReplayGain/crossfade/EQ gains survive it unchanged.
     */
    fun setDucked(ducked: Boolean) {
        val gain = if (ducked) DUCK_GAIN else 1f
        playerA?.let { volumeCoordinator.setDuckGain(it, gain) }
        playerB?.let { volumeCoordinator.setDuckGain(it, gain) }
    }

    fun stop() {
        Log.d("TempPlayer", "stop")
        crossfadeController.cancelCrossfade()
        // The flag has to be cleared before the players are stopped: stopping raises the
        // idle state, and the session must report that idle state so the notification
        // disappears when the user stops the playback.
        _isPlaying.value = false
        playerA?.stop()
        playerB?.stop()
        visualizerController.onPlaybackStateChanged(false)
        stopPositionTracking()
        saveCurrentState()
    }

    fun seekTo(positionMs: Long) {
        crossfadeController.cancelCrossfade()
        lastSeekAtElapsedMs = SystemClock.elapsedRealtime()
        val player = activePlayer
        val trackDur = _currentTrack.value?.duration ?: 0L
        val playerDur = player?.duration?.takeIf { it > 0 } ?: 0L
        val stateDur = _duration.value.takeIf { it > 0 } ?: 0L
        val effectiveDuration = maxOf(stateDur, playerDur, trackDur)

        val clamped = if (effectiveDuration > 0) {
            positionMs.coerceIn(0, effectiveDuration)
        } else {
            positionMs.coerceAtLeast(0)
        }
        _playbackPosition.value = clamped
        if (effectiveDuration > _duration.value) {
            _duration.value = effectiveDuration
        }
        visualizerController.resetBuffers()
        player?.seekTo(clamped)
    }

    fun seekForward10s() {
        seekTo(_playbackPosition.value + 10_000L)
    }

    fun seekBackward10s() {
        seekTo(_playbackPosition.value - 10_000L)
    }

    fun nextTrack(autoPlayIfPaused: Boolean = false) {
        Log.d("TempPlayer", "next")
        crossfadeController.cancelCrossfade()
        val q = _queue.value
        if (q.isEmpty()) return
        val currentIdx = _queueIndex.value
        val shouldPlay = if (autoPlayIfPaused) true else _isPlaying.value

        val nextIdx = if (_isShuffle.value && q.size > 1) {
            if (shuffleIndices.isEmpty() || shuffleIndices.size != q.size) {
                rebuildShuffleOrder(currentIdx)
            }
            val nextShufflePos = shufflePosition + 1
            if (nextShufflePos in shuffleIndices.indices) {
                shufflePosition = nextShufflePos
                shuffleIndices[nextShufflePos]
            } else if (_repeatMode.value == RepeatMode.ALL) {
                rebuildShuffleOrder(startIndex = -1)
                shufflePosition = 0
                shuffleIndices.getOrNull(0) ?: 0
            } else {
                rebuildShuffleOrder(startIndex = -1)
                shufflePosition = 0
                shuffleIndices.getOrNull(0) ?: 0
            }
        } else {
            if (currentIdx + 1 < q.size) currentIdx + 1 else 0
        }

        playTrackAtIndex(nextIdx, autoPlay = shouldPlay)
    }

    /**
     * The single previous-track rule for every surface (all expanded-player skins,
     * their buttons and swipes, the mini-player and the media session): while
     * playing past the first 3 seconds, "previous" restarts the current track;
     * otherwise it goes to the previous queue entry. Deliberately no force
     * bypass — skins must not be able to diverge, including future ones.
     */
    fun previousTrack(autoPlayIfPaused: Boolean = false) {
        Log.d("TempPlayer", "previous")
        crossfadeController.cancelCrossfade()
        val q = _queue.value
        if (q.isEmpty()) return
        val currentIdx = _queueIndex.value
        val shouldPlay = if (autoPlayIfPaused) true else _isPlaying.value

        // If more than 3 seconds of the track have played while playing, replay it
        // from the beginning instead of skipping to the previous queue entry.
        if (_isPlaying.value && _playbackPosition.value > 3000L) {
            seekTo(0)
            return
        }

        val prevIdx = if (_isShuffle.value && q.size > 1) {
            if (shuffleIndices.isNotEmpty() && shufflePosition > 0) {
                shufflePosition--
                shuffleIndices[shufflePosition]
            } else {
                if (currentIdx - 1 >= 0) currentIdx - 1 else q.size - 1
            }
        } else {
            if (currentIdx - 1 >= 0) currentIdx - 1 else q.size - 1
        }
        playTrackAtIndex(prevIdx, autoPlay = shouldPlay)
    }

    fun updateTrackFavorite(trackId: Long, isFavorite: Boolean) {
        // The queue is deliberately not rebuilt here. Hearts are rendered from favoriteIds,
        // so Track.isFavorite is no longer read anywhere; remapping every Track in the queue
        // (and re-emitting the queue flow, which recomposed the library screen) on each
        // favourite tap was pure waste on large queues.
        val curr = _currentTrack.value
        if (curr != null && curr.id == trackId && curr.isFavorite != isFavorite) {
            _currentTrack.value = curr.copy(isFavorite = isFavorite)
        }
    }

    fun updateTrackMetadata(updatedTrack: Track) {
        val curr = _currentTrack.value
        if (curr != null && curr.id == updatedTrack.id) {
            _currentTrack.value = updatedTrack
        }
        val q = _queue.value
        if (q.isNotEmpty()) {
            val updatedQueue = q.map { track ->
                if (track.id == updatedTrack.id) updatedTrack else track
            }
            publishQueue(updatedQueue, _queueIndex.value)
        }
    }

    private fun getNextTrackIndex(): Int? {
        val q = _queue.value
        if (q.isEmpty()) return null
        if (_repeatMode.value == RepeatMode.ONE) return null
        val currentIdx = _queueIndex.value
        return if (_isShuffle.value && q.size > 1) {
            if (shuffleIndices.isEmpty() || shuffleIndices.size != q.size) {
                rebuildShuffleOrder(currentIdx)
            }
            val nextShufflePos = shufflePosition + 1
            if (nextShufflePos in shuffleIndices.indices) {
                shuffleIndices[nextShufflePos]
            } else if (_repeatMode.value == RepeatMode.ALL) {
                shuffleIndices.getOrNull(0)
            } else {
                null
            }
        } else {
            if (currentIdx + 1 < q.size) {
                currentIdx + 1
            } else if (_repeatMode.value == RepeatMode.ALL) {
                0
            } else {
                null
            }
        }
    }

    private fun hasNextTrack(): Boolean {
        return getNextTrackIndex() != null
    }

    private fun triggerCrossfadeTransition() {
        val nextIdx = getNextTrackIndex() ?: return
        val nextTrack = _queue.value.getOrNull(nextIdx) ?: return
        val outgoingPlayer = activePlayer ?: return
        val incomingPlayer = getOrCreateSecondaryPlayer()

        if (outgoingPlayer === incomingPlayer) {
            Log.w("PlaybackManager", "Crossfade aborted: active and secondary players are the same instance.")
            return
        }

        Log.d("PlaybackManager", "Triggering crossfade from index $_queueIndex to $nextIdx: ${nextTrack.title}")

        val mediaItem = createMediaItem(nextTrack)

        // Register the incoming player with the shared volume owner before fading it in.
        volumeCoordinator.attach(incomingPlayer)
        volumeCoordinator.setCrossfadeGain(incomingPlayer, 0f)
        incomingPlayer.setMediaItem(mediaItem)
        incomingPlayer.prepare()
        incomingPlayer.playWhenReady = true
        incomingPlayer.play()

        // Switch active index to incomingPlayer
        activePlayerIndex = if (activePlayerIndex == 0) 1 else 0
        _currentTrack.value = nextTrack
        publishQueue(_queue.value, nextIdx)
        if (_isShuffle.value && shuffleIndices.isNotEmpty()) {
            val pos = shuffleIndices.indexOf(nextIdx)
            if (pos >= 0) {
                shufflePosition = pos
            }
        }
        _duration.value = if (nextTrack.duration > 0) nextTrack.duration else {
            if (nextTrack.size > 0) (nextTrack.size * 8000L / 192_000L).coerceAtLeast(30_000L) else 0L
        }
        _playbackPosition.value = 0L
        updateAudioSpecsForTrack(nextTrack, incomingPlayer)

        replayGainController.attachPlayer(incomingPlayer)
        replayGainController.onTrackChanged(nextTrack)

        onActivePlayerChanged?.invoke(incomingPlayer)

        crossfadeController.startCrossfade(
            outgoingPlayer = outgoingPlayer,
            incomingPlayer = incomingPlayer,
            onCrossfadeComplete = {
                replayGainController.applyCurrentGain()
            }
        )
    }

    fun setRepeatMode(mode: RepeatMode) {
        _repeatMode.value = mode
        serviceScope.launch {
            settingsDataStore.setRepeatMode(mode)
        }
    }

    fun toggleRepeatMode() {
        val next = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(next)
    }

    fun toggleShuffle() {
        val newValue = !_isShuffle.value
        setShuffle(newValue)
    }

    fun setShuffle(enabled: Boolean) {
        _isShuffle.value = enabled
        if (enabled) {
            rebuildShuffleOrder(_queueIndex.value)
        } else {
            shuffleIndices.clear()
            shufflePosition = -1
        }
        serviceScope.launch {
            settingsDataStore.setShuffleEnabled(enabled)
        }
    }

    fun addTrackNext(track: Track) {
        val old = _queueState.value
        val updated = old.tracks.toMutableList()
        val insertIndex = if (old.currentIndex in updated.indices) old.currentIndex + 1 else 0
        updated.add(insertIndex, track)
        val newCurrentIndex = when {
            old.currentIndex !in old.tracks.indices -> -1
            insertIndex <= old.currentIndex -> old.currentIndex + 1
            else -> old.currentIndex
        }
        publishQueue(updated, newCurrentIndex)
        if (_isShuffle.value) rebuildShuffleOrder(newCurrentIndex)
        saveCurrentState()
    }

    /**
     * Removes one queue occurrence by its stable entry id.
     *
     * The media id is a fallback: if the entry id is unknown (the row was already removed,
     * or the queue was rebuilt between opening the menu and tapping delete) the occurrence
     * with the same media id is removed instead of doing nothing at all.
     */
    fun removeTrackFromQueueEntry(entryId: Long, trackId: Long) {
        val state = _queueState.value
        val index = state.entryIds.indexOf(entryId).takeIf { it >= 0 }
            ?: state.tracks.indexOfFirst { it.id == trackId }.takeIf { it >= 0 }
            ?: return
        removeTrackFromQueueAt(index)
    }

    fun removeTrackFromQueueAt(removeIndex: Int) {
        val state = _queueState.value
        if (removeIndex !in state.tracks.indices) return

        // Queue entries may reference the same media Track more than once.
        // Remove the exact tapped occurrence, not the first matching Track.id.
        val removedCurrentTrack = removeIndex == state.currentIndex
        val wasPlaying = _isPlaying.value || activePlayer?.playWhenReady == true
        val oldShuffleOrder = if (_isShuffle.value) shuffleIndices.toList() else emptyList()
        val oldShufflePosition = shufflePosition
        val updated = state.tracks.toMutableList().apply { removeAt(removeIndex) }

        if (removedCurrentTrack) {
            // When shuffle is active, follow the already established shuffled sequence
            // instead of choosing the item that happens to follow in the visible list.
            val nextIndex = if (_isShuffle.value) {
                oldShuffleOrder
                    .drop((oldShufflePosition + 1).coerceAtLeast(0))
                    .firstOrNull { it != removeIndex }
                    ?.let { oldIndex -> if (oldIndex > removeIndex) oldIndex - 1 else oldIndex }
            } else {
                removeIndex.takeIf { it in updated.indices }
            }

            val shouldWrap = nextIndex == null && _repeatMode.value == RepeatMode.ALL && updated.isNotEmpty()
            // Without a next occurrence the first queue item stays visible in the mini-player;
            // Repeat All additionally keeps playing. Both branches used to be `0`, which made
            // `shouldWrap` look meaningful while it decided nothing.
            val targetIndex = nextIndex ?: 0

            publishQueue(updated, targetIndex.takeIf { updated.isNotEmpty() } ?: -1)
            if (_isShuffle.value) rebuildShuffleOrder(targetIndex)

            if (updated.isNotEmpty()) {
                // Without Repeat All, reaching the end stops playback but keeps the
                // first queue item visible in the mini-player. Repeat All wraps to it.
                val autoPlay = wasPlaying && (nextIndex != null || shouldWrap)
                playTrackAtIndex(targetIndex, autoPlay = autoPlay)
            } else {
                stop()
                publishQueue(emptyList(), -1)
            }
            return
        }

        val newCurrentIndex = when {
            state.currentIndex !in state.tracks.indices -> -1
            removeIndex < state.currentIndex -> state.currentIndex - 1
            else -> state.currentIndex
        }
        publishQueue(updated, newCurrentIndex)
        if (_isShuffle.value) rebuildShuffleOrder(newCurrentIndex)
        saveCurrentState()
    }

    fun clearQueue() {
        publishQueue(emptyList(), -1)
        if (_isShuffle.value) rebuildShuffleOrder(-1)
        saveCurrentState()
    }

    fun setQueue(newQueue: List<Track>) {
        val old = _queueState.value
        val activeTrackId = _currentTrack.value?.id
        val oldActive = old.tracks.getOrNull(old.currentIndex)
        val newIndex = when {
            oldActive == null || oldActive.id != activeTrackId ->
                activeTrackId?.let { id -> newQueue.indexOfFirst { it.id == id } } ?: -1
            newQueue.getOrNull(old.currentIndex)?.id == oldActive.id -> old.currentIndex
            else -> newQueue.indices.filter { newQueue[it].id == oldActive.id }
                .minByOrNull { kotlin.math.abs(it - old.currentIndex) } ?: -1
        }
        publishQueue(newQueue, newIndex)
        if (_isShuffle.value) rebuildShuffleOrder(newIndex)
        saveCurrentState()
    }

    fun moveQueueTrack(fromIndex: Int, toIndex: Int) {
        val oldTracks = _queue.value
        if (fromIndex !in oldTracks.indices || toIndex !in oldTracks.indices || fromIndex == toIndex) return
        val updated = oldTracks.toMutableList()
        val updatedEntryIds = _queueState.value.entryIds.toMutableList()
        val moved = updated.removeAt(fromIndex)
        updated.add(toIndex, moved)
        val movedEntryId = updatedEntryIds.removeAt(fromIndex)
        updatedEntryIds.add(toIndex, movedEntryId)
        val oldIndex = _queueIndex.value
        val newIndex = when {
            oldIndex !in oldTracks.indices -> -1
            oldIndex == fromIndex -> toIndex
            fromIndex < oldIndex && toIndex >= oldIndex -> oldIndex - 1
            fromIndex > oldIndex && toIndex <= oldIndex -> oldIndex + 1
            else -> oldIndex
        }
        publishQueue(updated, newIndex, updatedEntryIds)
        if (_isShuffle.value) rebuildShuffleOrder(newIndex)
        saveCurrentState()
    }

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        _sleepTimerMode.value = minutes

        if (minutes > 0) {
            val durationMillis = minutes * 60 * 1000L
            val targetTime = SystemClock.elapsedRealtime() + durationMillis
            _sleepTimerRemainingMillis.value = durationMillis
            sleepTimerJob = serviceScope.launch {
                while (isActive) {
                    val remaining = targetTime - SystemClock.elapsedRealtime()
                    if (remaining <= 0L) {
                        _sleepTimerRemainingMillis.value = null
                        _sleepTimerMode.value = 0
                        pause()
                        break
                    }
                    _sleepTimerRemainingMillis.value = remaining
                    // The countdown is shown in whole seconds; ticking twice per second only
                    // doubled wakeups and recompositions of whatever still reads the value.
                    delay(1000L)
                }
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerRemainingMillis.value = null
        _sleepTimerMode.value = 0
    }

    private var equalizerVolumeTransitionJob: Job? = null
    private var equalizerVolumeTransitionGeneration: Long = 0L
    private var equalizerTransitionGain: Float = 1f

    fun setEqualizerEnabled(enabled: Boolean) {
        _isEqualizerEnabled.value = enabled
        serviceScope.launch {
            settingsDataStore.setEqualizerEnabled(enabled)
        }

        val player = activePlayer
        if (player == null || (!player.isPlaying && !player.playWhenReady)) {
            ++equalizerVolumeTransitionGeneration
            equalizerVolumeTransitionJob?.cancel()
            equalizerVolumeTransitionJob = null
            equalizerTransitionGain = 1f
            playerA?.let { volumeCoordinator.setTransitionGain(it, 1f) }
            playerB?.let { volumeCoordinator.setTransitionGain(it, 1f) }
            if (!enabled) {
                // When disabling without active playback: zero bands first as in Rhythm
                equalizerController.equalizerProcessor.setLevels(List(5) { 0 })
            }
            equalizerController.setEnabled(enabled)
            return
        }

        val generation = ++equalizerVolumeTransitionGeneration
        equalizerVolumeTransitionJob?.cancel()

        // Duck only the temporary transition factor. ReplayGain and crossfade factors remain
        // intact and are multiplied back in by PlayerVolumeCoordinator on every update.
        equalizerTransitionGain = 0f
        playerA?.let { volumeCoordinator.setTransitionGain(it, 0f) }
        playerB?.let { volumeCoordinator.setTransitionGain(it, 0f) }

        equalizerVolumeTransitionJob = serviceScope.launch(Dispatchers.Main.immediate) {
            try {
                if (!enabled) {
                    equalizerController.equalizerProcessor.setLevels(List(5) { 0 })
                }

                val drainDelay = if (enabled) 120L else 300L
                delay(drainDelay)
                equalizerController.setEnabled(enabled)

                val settleDelay = if (enabled) 45L else 550L
                delay(settleDelay)

                val rampSteps = 10
                val rampStepDelayMs = 20L
                repeat(rampSteps) { step ->
                    val fraction = (step + 1).toFloat() / rampSteps.toFloat()
                    equalizerTransitionGain = fraction
                    playerA?.let { volumeCoordinator.setTransitionGain(it, fraction) }
                    playerB?.let { volumeCoordinator.setTransitionGain(it, fraction) }
                    delay(rampStepDelayMs)
                }
            } finally {
                // A cancelled older transition must not un-duck a newer one.
                if (equalizerVolumeTransitionGeneration == generation) {
                    equalizerTransitionGain = 1f
                    playerA?.let { volumeCoordinator.setTransitionGain(it, 1f) }
                    playerB?.let { volumeCoordinator.setTransitionGain(it, 1f) }
                    equalizerVolumeTransitionJob = null
                }
            }
        }
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        _equalizerPreset.value = preset
        equalizerController.applyPreset(preset)
        _equalizerBands.value = equalizerController.getBands()
        serviceScope.launch {
            settingsDataStore.setEqualizerPreset(preset)
            val levels = _equalizerBands.value.map { it.levelMilliBels.toInt() }
            settingsDataStore.setEqualizerLevels(levels)
        }
    }

    private var eqPersistJob: Job? = null

    /**
     * Sliders fire on every pixel of movement, and each write serialises the whole DataStore
     * file. Persist once the user stops moving instead of ~60 times per second.
     */
    private fun scheduleEqualizerPersist() {
        eqPersistJob?.cancel()
        eqPersistJob = serviceScope.launch {
            delay(400)
            settingsDataStore.setEqualizerPreset(_equalizerPreset.value)
            settingsDataStore.setEqualizerLevels(_equalizerBands.value.map { it.levelMilliBels.toInt() })
            settingsDataStore.setEqPreamp(_eqPreamp.value)
        }
    }

    fun setEqualizerBandLevel(bandIndex: Short, levelMilliBels: Short) {
        equalizerController.setBandLevel(bandIndex, levelMilliBels)
        _equalizerPreset.value = EqualizerPreset.CUSTOM
        _equalizerBands.value = equalizerController.getBands()
        scheduleEqualizerPersist()
    }

    fun setEqPreamp(preampMilliBels: Int) {
        _eqPreamp.value = preampMilliBels
        equalizerController.setPreamp(preampMilliBels)
        _equalizerBands.value = equalizerController.getBands()
        scheduleEqualizerPersist()
    }

    fun setBassBoostEnabled(enabled: Boolean) {
        _isBassBoostEnabled.value = enabled
        equalizerController.setBassBoostEnabled(enabled)
        serviceScope.launch {
            settingsDataStore.setBassBoostEnabled(enabled)
        }
    }

    fun setBassBoostStrength(strength: Int) {
        _bassBoostStrength.value = strength
        equalizerController.setBassBoostStrength(strength)
        serviceScope.launch {
            settingsDataStore.setBassBoostStrength(strength)
        }
    }

    fun setVirtualizerEnabled(enabled: Boolean) {
        _isVirtualizerEnabled.value = enabled
        equalizerController.setVirtualizerEnabled(enabled)
        serviceScope.launch {
            settingsDataStore.setVirtualizerEnabled(enabled)
        }
    }

    fun setVirtualizerStrength(strength: Int) {
        _virtualizerStrength.value = strength
        equalizerController.setVirtualizerStrength(strength)
        serviceScope.launch {
            settingsDataStore.setVirtualizerStrength(strength)
        }
    }

    fun setReverbEnabled(enabled: Boolean) {
        _isReverbEnabled.value = enabled
        equalizerController.setReverbEnabled(enabled)
        serviceScope.launch {
            settingsDataStore.setReverbEnabled(enabled)
        }
    }

    fun setReverbPreset(preset: ReverbPreset) {
        _reverbPreset.value = preset
        equalizerController.setReverbPreset(preset)
        serviceScope.launch {
            settingsDataStore.setReverbPreset(preset)
        }
    }

    fun setLoudnessEnabled(enabled: Boolean) {
        _isLoudnessEnabled.value = enabled
        equalizerController.setLoudnessEnabled(enabled)
        serviceScope.launch {
            settingsDataStore.setLoudnessEnabled(enabled)
        }
    }

    private var audioParamPersistJob: Job? = null

    /**
     * The speed, pitch and loudness sliders fire on every pixel of movement, and each write
     * serialises the whole DataStore file. The audible effect is applied immediately; only
     * the persistence waits until the user stops moving.
     */
    private fun scheduleAudioParamPersist() {
        audioParamPersistJob?.cancel()
        audioParamPersistJob = serviceScope.launch {
            delay(400)
            settingsDataStore.setPlaybackSpeed(_playbackSpeed.value)
            settingsDataStore.setPlaybackPitch(_playbackPitch.value)
            settingsDataStore.setLoudnessGain(_loudnessGain.value)
        }
    }

    fun setLoudnessGain(gainMilliBels: Int) {
        _loudnessGain.value = gainMilliBels
        equalizerController.setLoudnessGain(gainMilliBels)
        scheduleAudioParamPersist()
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        _playbackSpeed.value = clamped
        val params = PlaybackParameters(clamped, _playbackPitch.value)
        playerA?.playbackParameters = params
        playerB?.playbackParameters = params
        scheduleAudioParamPersist()
    }

    fun setPlaybackPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.25f, 3.0f)
        _playbackPitch.value = clamped
        val params = PlaybackParameters(_playbackSpeed.value, clamped)
        playerA?.playbackParameters = params
        playerB?.playbackParameters = params
        scheduleAudioParamPersist()
    }

    fun resetAudioEffects() {
        setBassBoostEnabled(false)
        setBassBoostStrength(0)
        setVirtualizerEnabled(false)
        setVirtualizerStrength(0)
        setReverbEnabled(false)
        setReverbPreset(ReverbPreset.NONE)
        setLoudnessEnabled(false)
        setLoudnessGain(0)
        setEqPreamp(0)
    }

    fun resetEqualizer() {
        setEqualizerPreset(EqualizerPreset.FLAT)
        setEqPreamp(0)
    }

    fun resetPlaybackSpeedAndPitch() {
        setPlaybackSpeed(1.0f)
        setPlaybackPitch(1.0f)
    }

    private fun applyAudioEffectsToSession(sessionId: Int) {
        if (sessionId <= 0) return
        serviceScope.launch {
            // Prefer the in-memory bands over the DataStore snapshot: slider changes
            // update _equalizerBands immediately but persist after a 400 ms debounce,
            // so on a fast track change the stored levels can be one edit behind and
            // re-applying them here would silently undo the user's adjustment. The
            // in-memory bands are empty only before the initial restore completes.
            val savedLevels = _equalizerBands.value.takeIf { it.isNotEmpty() }
                ?.map { it.levelMilliBels.toInt() }
                ?: settingsDataStore.eqLevelsFlow.first()
            equalizerController.attachToAudioSession(
                audioSessionId = sessionId,
                savedLevels = savedLevels,
                eqEnabled = _isEqualizerEnabled.value,
                preamp = _eqPreamp.value,
                bbEnabled = _isBassBoostEnabled.value,
                bbStrength = _bassBoostStrength.value,
                virtEnabled = _isVirtualizerEnabled.value,
                virtStrength = _virtualizerStrength.value,
                revEnabled = _isReverbEnabled.value,
                revPreset = _reverbPreset.value,
                loudEnabled = _isLoudnessEnabled.value,
                loudGain = _loudnessGain.value
            )
            if (_equalizerPreset.value != EqualizerPreset.CUSTOM) {
                equalizerController.applyPreset(_equalizerPreset.value)
            } else if (savedLevels.isNotEmpty()) {
                equalizerController.setLevels(savedLevels)
            }
            _equalizerBands.value = equalizerController.getBands()
        }
    }

    fun setReplayGainEnabled(enabled: Boolean) {
        _isReplayGainEnabled.value = enabled
        replayGainController.setEnabled(enabled)
        serviceScope.launch {
            settingsDataStore.setReplayGainEnabled(enabled)
        }
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        _isCrossfadeEnabled.value = enabled
        crossfadeController.isEnabled = enabled
        serviceScope.launch {
            settingsDataStore.setCrossfadeEnabled(enabled)
        }
    }

    fun setCrossfadeDurationSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(1, 10)
        _crossfadeDurationSeconds.value = clamped
        crossfadeController.durationSeconds = clamped
        serviceScope.launch {
            settingsDataStore.setCrossfadeDurationSeconds(clamped)
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    private fun startPositionTracking() {
        positionProgressJob?.cancel()
        positionProgressJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                activePlayer?.let { player ->
                    _playbackPosition.value = player.currentPosition
                    if (player.duration > 0 && _duration.value != player.duration) {
                        _duration.value = player.duration
                    }

                    // A crossfade must not fire while the user is scrubbing: dragging through
                    // the last crossfade window would switch the track mid-drag (the cassette
                    // skin seeks on every drag event). It fires normally once the drag settled.
                    if (_sleepTimerMode.value == -1) {
                        // Stop on end of current track: do not crossfade, stop cleanly when track reaches end
                        if (_duration.value > 0L && player.currentPosition >= _duration.value - 300L) {
                            pause()
                            cancelSleepTimer()
                        }
                    } else if (SystemClock.elapsedRealtime() - lastSeekAtElapsedMs > SEEK_CROSSFADE_SUPPRESS_MS &&
                        crossfadeController.shouldTriggerCrossfade(
                            currentPositionMs = player.currentPosition,
                            totalDurationMs = _duration.value,
                            hasNextTrack = hasNextTrack()
                        )
                    ) {
                        triggerCrossfadeTransition()
                    }
                }
                tickCount++
                if (tickCount % 60 == 0) {
                    saveCurrentState()
                    // Позиция в журнале показывает, дошёл ли плеер до конца трека или
                    // остановился намертво: без неё не отличить остановку от зависания.
                    PlaybackDiagnostics.log(
                        "position: ${activePlayer?.currentPosition}ms " +
                            "state=${activePlayer?.playbackState} " +
                            "track=${_currentTrack.value?.title}"
                    )
                }
                delay(250)
            }
        }
    }

    private fun stopPositionTracking() {
        positionProgressJob?.cancel()
        positionProgressJob = null
        activePlayer?.let { player ->
            _playbackPosition.value = player.currentPosition
        }
    }

    private val restoreMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Called from the view model (twice), the service and the activity start. Without a lock
     * two callers could race: both would hit the database and both could issue a play command,
     * duplicating the expensive part of a cold start.
     */
    suspend fun restoreSavedQueueAndTrack(availableTracks: List<Track>? = null) {
        restoreMutex.lock()
        try {
            restoreSavedQueueAndTrackLocked(availableTracks)
        } finally {
            restoreMutex.unlock()
        }
    }

    private suspend fun restoreSavedQueueAndTrackLocked(availableTracks: List<Track>? = null) {
        try {
            if (_queue.value.isNotEmpty() || _currentTrack.value != null) return

            // null means no queue snapshot exists (legacy install); emptyList() means the
            // user explicitly saved an empty queue. Never substitute the library for the latter.
            val savedQueueIds = settingsDataStore.getSavedQueueTrackIds()
            // DataStore first: the SharedPreferences cache is flushed asynchronously, so
            // after a process kill it can hold the previous save while DataStore already
            // has the newer one. The cache remains only a legacy fallback.
            val savedQueueIndex = settingsDataStore.getSavedLastQueueIndex()
            val lastTrackId = settingsDataStore.getSavedLastTrackId()
            val lastPos = settingsDataStore.getSavedLastPosition().coerceAtLeast(0L)

            val restoredQueue = if (!savedQueueIds.isNullOrEmpty()) {
                if (!availableTracks.isNullOrEmpty()) {
                    val tracksById = availableTracks.associateBy { it.id }
                    val resolved = savedQueueIds.mapNotNull { tracksById[it] }
                    if (resolved.size == savedQueueIds.size) resolved
                    else repository.getTracksByIds(savedQueueIds)
                } else {
                    repository.getTracksByIds(savedQueueIds)
                }
            } else {
                emptyList()
            }

            if (restoredQueue.isNotEmpty()) {
                // Prefer the saved index only when it points at the saved current track.
                // For duplicate IDs, this preserves the exact occurrence. If the index is stale,
                // choose the matching occurrence nearest to it rather than the first duplicate.
                //
                // The saved index is in *saved queue* coordinates, but restoredQueue is the
                // saved queue with missing tracks filtered out (still in saved order). Map
                // each restored entry back to its original position before comparing, or a
                // scan that pruned earlier entries shifts the index onto a different track.
                val matchingIndices = if (lastTrackId > 0L) {
                    restoredQueue.indices.filter { restoredQueue[it].id == lastTrackId }
                } else {
                    emptyList()
                }
                val originalIndexByRestoredIndex = mutableListOf<Int>()
                run {
                    var restoredCursor = 0
                    // restoredQueue is non-empty here, so a queue snapshot exists;
                    // orEmpty() only satisfies the compiler (the smart cast from the
                    // isNullOrEmpty check above does not extend into this block).
                    for ((originalIndex, savedId) in savedQueueIds.orEmpty().withIndex()) {
                        if (restoredCursor < restoredQueue.size &&
                            restoredQueue[restoredCursor].id == savedId
                        ) {
                            originalIndexByRestoredIndex.add(originalIndex)
                            restoredCursor++
                        }
                    }
                }
                val targetIndex = when {
                    matchingIndices.isNotEmpty() && savedQueueIndex >= 0 ->
                        matchingIndices.minByOrNull {
                            kotlin.math.abs((originalIndexByRestoredIndex.getOrNull(it) ?: it) - savedQueueIndex)
                        }!!
                    matchingIndices.isNotEmpty() -> matchingIndices.first()
                    savedQueueIndex >= 0 -> {
                        val shifted = originalIndexByRestoredIndex.indexOfFirst { it >= savedQueueIndex }
                        if (shifted >= 0) shifted else restoredQueue.lastIndex
                    }
                    else -> 0
                }

                // Current track and queue index are derived from the same exact queue slot.
                val trackToRestore = restoredQueue[targetIndex]
                publishQueue(restoredQueue, targetIndex)
                restoreTrackAtPosition(trackToRestore, lastPos)
            } else if (savedQueueIds == null && lastTrackId > 0L) {
                // Legacy data without a saved queue snapshot: retain the old alphabetical
                // library fallback. A deliberately empty saved snapshot never enters this path.
                val allTracks = repository.allTracks.first()
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                val matchingIndices = allTracks.indices.filter { allTracks[it].id == lastTrackId }
                if (matchingIndices.isNotEmpty()) {
                    val targetIndex = matchingIndices.first()
                    val track = allTracks[targetIndex]
                    publishQueue(allTracks, targetIndex)
                    restoreTrackAtPosition(track, lastPos)
                } else {
                    restoreStandaloneTrack(lastTrackId, lastPos)
                }
            } else if (savedQueueIds != null && savedQueueIds.isEmpty() && lastTrackId > 0L) {
                // The queue was intentionally empty. Restore the last track for the player
                // without populating the queue with the entire media library.
                restoreStandaloneTrack(lastTrackId, lastPos)
            }
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error restoring saved queue: ${e.message}", e)
        }
    }

    private suspend fun restoreStandaloneTrack(trackId: Long, positionMs: Long) {
        val track = repository.getTracksByIds(listOf(trackId)).firstOrNull() ?: return
        publishQueue(emptyList(), -1)
        restoreTrackAtPosition(track, positionMs)
    }

    private fun restoreTrackAtPosition(track: Track, positionMs: Long) {
        if (_currentTrack.value != null) return
        _currentTrack.value = track
        _duration.value = track.duration
        _playbackPosition.value = positionMs
        updateAudioSpecsForTrack(track, activePlayer)
        val player = activePlayer
        if (player != null) {
            executePlay(player, track, startPaused = true)
            if (positionMs > 0L) player.seekTo(positionMs)
        } else {
            pendingPlayTrack = PendingPlay(track, startPaused = true, positionMs = positionMs)
        }
    }

    private var lastSavedQueueIds: List<Long>? = null

    /**
     * A single writer keeps the persisted state in the same order as the events that
     * produced it. A mutex alone did not: the snapshot was read before the writing
     * coroutine was scheduled, so an older track/position could land on disk last.
     */
    private val playbackStateWriter = PlaybackStateWriter(serviceScope) { trackId, position, queueIds, queueIndex ->
        settingsDataStore.savePlaybackState(
            trackId = trackId,
            position = position,
            queueIds = queueIds,
            queueIndex = queueIndex
        )
    }

    /**
     * MediaStore/ID3 durations routinely differ from ExoPlayer's by tens of milliseconds.
     * Rewriting the row for such a difference invalidates the tracks table on every track
     * start, which made the whole library re-filter and recompose while the user was
     * scrolling. Only persist a genuinely different duration.
     */
    private fun shouldSyncDuration(storedMs: Long, actualMs: Long): Boolean {
        if (actualMs <= 0L) return false
        if (storedMs <= 0L) return true
        return kotlin.math.abs(storedMs - actualMs) > 1500L
    }

    private fun saveCurrentState() {
        val track = _currentTrack.value
        val pos = _playbackPosition.value
        val q = _queue.value
        val idx = _queueIndex.value
        val ids = q.map { it.id }
        // An empty queue is still a meaningful state and must be persisted even when no
        // track is currently playing (for example, after the user clears the queue).
        // Serialising the whole queue id list is only needed when the queue actually changed;
        // it used to be rebuilt and written to disk every few seconds during playback.
        val queueChanged = ids != lastSavedQueueIds
        if (track == null && q.isEmpty() && !queueChanged) return
        if (queueChanged) lastSavedQueueIds = ids

        // Never write on the main thread: this runs on every track change and periodically
        // during playback, and the disk flush used to land inside the frame budget.
        playbackStateWriter.submit(
            trackId = track?.id ?: -1L,
            position = pos,
            queueIds = if (queueChanged) ids else null,
            queueIndex = idx
        )
    }

    private fun updateAudioSpecsFromPlayer(player: ExoPlayer?) {
        val track = _currentTrack.value ?: return
        val audioFormat = player?.audioFormat
        val currentSpecs = _trackAudioSpecs.value ?: buildInitialSpecs(track)

        var sampleRate = audioFormat?.sampleRate ?: 0
        if (sampleRate <= 0) sampleRate = visualizerController.getCurrentSampleRate()
        if (sampleRate <= 0) sampleRate = currentSpecs.sampleRateHz

        var bitrateKbps = if ((audioFormat?.bitrate ?: 0) > 0) audioFormat!!.bitrate / 1000 else currentSpecs.bitrateKbps
        var channels = if ((audioFormat?.channelCount ?: 0) > 0) audioFormat!!.channelCount else visualizerController.getCurrentChannelCount()
        if (channels <= 0) channels = currentSpecs.channelCount

        val format = detectFormat(track, audioFormat?.sampleMimeType)
        val isLossless = format in listOf("FLAC", "WAV", "ALAC", "AIFF", "DSD")

        _trackAudioSpecs.value = AudioTrackSpecs(
            format = format,
            sampleRateHz = sampleRate,
            bitrateKbps = bitrateKbps,
            bitDepth = currentSpecs.bitDepth,
            channelCount = channels,
            isLossless = isLossless
        )
    }

    private fun detectFormat(track: Track, sampleMimeType: String? = null): String {
        sampleMimeType?.let { mime ->
            when {
                mime.contains("flac", ignoreCase = true) -> return "FLAC"
                mime.contains("mpeg", ignoreCase = true) || mime.contains("mp3", ignoreCase = true) -> return "MP3"
                mime.contains("mp4a", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> return "AAC"
                mime.contains("wav", ignoreCase = true) || mime.contains("raw", ignoreCase = true) -> return "WAV"
                mime.contains("ogg", ignoreCase = true) || mime.contains("vorbis", ignoreCase = true) -> return "OGG"
                mime.contains("opus", ignoreCase = true) -> return "OPUS"
                mime.contains("alac", ignoreCase = true) -> return "ALAC"
                mime.contains("wma", ignoreCase = true) -> return "WMA"
            }
        }

        val raw = if (track.path.isNotBlank()) track.path else track.uriString
        val ext = raw.substringBefore('?').substringAfterLast('.', "").uppercase()
        if (ext.isNotBlank() && ext.length in 2..5) {
            return ext
        }

        return "MP3"
    }

    private fun buildInitialSpecs(track: Track): AudioTrackSpecs {
        val format = detectFormat(track)
        val isLossless = format in listOf("FLAC", "WAV", "ALAC", "AIFF", "DSD")

        var calcBitrate = 0
        if (track.size > 0 && track.duration > 0) {
            calcBitrate = ((track.size * 8L) / track.duration).toInt()
        }
        // Do not invent a bitrate from the codec name: variable-bitrate and
        // lossless files can differ substantially. Zero means "unknown" in the UI.
        if (calcBitrate !in 32..9216) calcBitrate = 0

        val sampleRate = if (isLossless && (format == "FLAC" || format == "WAV")) 48000 else 44100
        // FLAC bit depth is read from STREAMINFO; bitrate is not a reliable indicator.
        val bitDepth = if (format == "FLAC") 0 else 16

        return AudioTrackSpecs(
            format = format,
            sampleRateHz = sampleRate,
            bitrateKbps = calcBitrate,
            bitDepth = bitDepth,
            channelCount = 2,
            isLossless = isLossless
        )
    }

    private fun updateAudioSpecsForTrack(track: Track, player: ExoPlayer?) {
        val initial = buildInitialSpecs(track)
        _trackAudioSpecs.value = initial

        serviceScope.launch(Dispatchers.IO) {
            var sampleRate = initial.sampleRateHz
            var bitrate = initial.bitrateKbps
            var detectedFormat = initial.format
            var isLossless = initial.isLossless
            var bitDepth = initial.bitDepth
            var channelCount = initial.channelCount

            val mmr = MediaMetadataRetriever()
            try {
                if (track.path.isNotBlank() && File(track.path).isFile) {
                    mmr.setDataSource(track.path)
                } else {
                    mmr.setDataSource(context, track.uri)
                }

                val mmrBitrate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
                if (mmrBitrate != null && mmrBitrate > 0) bitrate = mmrBitrate / 1000

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val mmrSampleRate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
                    if (mmrSampleRate != null && mmrSampleRate > 0) sampleRate = mmrSampleRate
                }

                val mime = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                if (!mime.isNullOrBlank()) {
                    detectedFormat = detectFormat(track, mime)
                    isLossless = detectedFormat in listOf("FLAC", "WAV", "ALAC", "AIFF", "DSD")
                }
            } catch (e: Exception) {
                // Keep initial values if platform metadata is unavailable.
            } finally {
                try { mmr.release() } catch (_: Exception) {}
            }

            // Read original encoded characteristics, independently of the decoded PCM output.
            if (detectedFormat == "FLAC") {
                readFlacStreamInfo(track)?.let { info ->
                    sampleRate = info.sampleRateHz
                    bitDepth = info.bitDepth
                    channelCount = info.channelCount
                }
            }

            val playerFormat = withContext(Dispatchers.Main) { player?.audioFormat }
            if (playerFormat != null) {
                if (playerFormat.sampleRate > 0 && detectedFormat != "FLAC") sampleRate = playerFormat.sampleRate
                if (playerFormat.bitrate > 0) bitrate = playerFormat.bitrate / 1000
                if (!playerFormat.sampleMimeType.isNullOrBlank()) {
                    detectedFormat = detectFormat(track, playerFormat.sampleMimeType)
                    isLossless = detectedFormat in listOf("FLAC", "WAV", "ALAC", "AIFF", "DSD")
                }
            }

            if (_currentTrack.value?.id != track.id) return@launch

            _trackAudioSpecs.value = AudioTrackSpecs(
                format = detectedFormat,
                sampleRateHz = sampleRate,
                bitrateKbps = bitrate,
                bitDepth = bitDepth,
                channelCount = if (channelCount > 0) channelCount else (playerFormat?.channelCount ?: 2),
                isLossless = isLossless
            )
        }
    }

    private data class FlacStreamInfo(val sampleRateHz: Int, val channelCount: Int, val bitDepth: Int)

    /** Reads the FLAC STREAMINFO block (original sample rate, channels and bits per sample). */
    private fun readFlacStreamInfo(track: Track): FlacStreamInfo? {
        return try {
            val input = if (track.path.isNotBlank() && File(track.path).isFile) {
                File(track.path).inputStream()
            } else {
                context.contentResolver.openInputStream(track.uri) ?: return null
            }
            input.use { raw ->
                val data = DataInputStream(raw)
                if (data.readInt() != 0x664C6143) return null // fLaC

                var blockCount = 0
                while (true) {
                    // A FLAC metadata chain is finite. Reject malformed headers and cap
                    // the number/size of blocks so corrupt files cannot cause unbounded work.
                    if (++blockCount > 128) return null
                    val header = data.read()
                    if (header < 0) return null
                    val isLast = (header and 0x80) != 0
                    val blockType = header and 0x7F
                    val blockLength = (data.readUnsignedByte() shl 16) or
                        (data.readUnsignedByte() shl 8) or data.readUnsignedByte()
                    if (blockLength > 16 * 1024 * 1024) return null

                    if (blockType == 0) {
                        if (blockLength != 34) return null
                        val info = ByteArray(34)
                        data.readFully(info)
                        var packed = 0L
                        for (index in 10..17) packed = (packed shl 8) or (info[index].toLong() and 0xFFL)
                        val rate = (packed ushr 44).toInt()
                        val channels = ((packed ushr 41) and 0x7L).toInt() + 1
                        val depth = ((packed ushr 36) and 0x1FL).toInt() + 1
                        if (rate <= 0 || channels !in 1..8 || depth !in 4..32) return null
                        return FlacStreamInfo(rate, channels, depth)
                    }

                    var remaining = blockLength
                    while (remaining > 0) {
                        val skipped = data.skip(remaining.toLong()).coerceAtMost(remaining.toLong()).toInt()
                        if (skipped > 0) {
                            remaining -= skipped
                        } else {
                            // skip() is allowed to return zero; consume one byte or stop at EOF.
                            if (data.read() < 0) return null
                            remaining--
                        }
                    }
                    if (isLast) return null
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
        } catch (error: Exception) {
            Log.w("PlaybackManager", "Unable to read FLAC STREAMINFO: " + error.message)
            null
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: PlaybackManager? = null

        /** Window after a user seek during which a new crossfade must not be triggered. */
        private const val SEEK_CROSSFADE_SUPPRESS_MS = 1_200L

        /** Output factor applied to both players while another app is ducking us. */
        private const val DUCK_GAIN = 0.2f

        fun getInstance(context: Context): PlaybackManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: PlaybackManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        @OptIn(UnstableApi::class)
        fun createExtractorsFactory(): DefaultExtractorsFactory {
            return DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setConstantBitrateSeekingAlwaysEnabled(true)
                .setAdtsExtractorFlags(
                    AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING or
                    AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING_ALWAYS
                )
                .setMp3ExtractorFlags(
                    Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING or
                    Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING_ALWAYS or
                    Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING
                )
                .setAmrExtractorFlags(
                    AmrExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING or
                    AmrExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING_ALWAYS
                )
        }
    }
}
