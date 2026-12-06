package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.core.content.ContextCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur as backdropBlur
import com.example.ui.theme.FavoriteRed
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import coil.request.ImageRequest
import androidx.compose.runtime.State
import com.example.ui.util.KEY_PLAYER_ALBUM_ART
import com.example.ui.util.KEY_PLAYER_CONTAINER
import com.example.ui.util.KEY_PLAYER_TRACK_TEXT
import com.example.ui.util.playerSharedBounds
import com.example.ui.util.playerSharedElement
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Repeat
import android.content.res.Configuration
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.example.ui.components.GlowProgressSlider
import com.example.ui.util.rememberPlayerColors
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AudioTrackSpecs
import com.example.data.model.MiniPlayerBgMode
import com.example.data.model.RepeatMode
import com.example.data.model.ExpandedPlayerSkin
import com.example.data.model.ThemeMode
import com.example.data.model.Track
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.AudioVisualizerView
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.EqualizerDialog
import com.example.ui.components.SleepTimerDialog
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.NeonTurquoise
import com.example.ui.util.formatTime
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun PlayerScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToQueue: () -> Unit = {
        viewModel.openPlaybackQueue()
        onNavigateBack()
    },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    BackHandler {
        onNavigateBack()
    }

    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val appUsesLightTheme = when (themeMode) {
        ThemeMode.LIGHT -> true
        ThemeMode.DARK -> false
        ThemeMode.SYSTEM -> !androidx.compose.foundation.isSystemInDarkTheme()
    }

    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val trackAudioSpecs by viewModel.trackAudioSpecs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val duration by viewModel.duration.collectAsStateWithLifecycle()
    val repeatMode by viewModel.repeatMode.collectAsStateWithLifecycle()
    val isShuffle by viewModel.isShuffle.collectAsStateWithLifecycle()

    val getPlayerControlsAlpha: () -> Float = { 1f }

    val visualizerEnabled by viewModel.visualizerEnabled.collectAsStateWithLifecycle()
    val visualizerMode by viewModel.visualizerMode.collectAsStateWithLifecycle()

    val sleepTimerMode by viewModel.sleepTimerMode.collectAsStateWithLifecycle()
    val sleepTimerRemaining by viewModel.sleepTimerRemainingMillis.collectAsStateWithLifecycle()
    val autoRotate by viewModel.autoRotate.collectAsStateWithLifecycle()
    val expandedPlayerSkin by viewModel.expandedPlayerSkin.collectAsStateWithLifecycle()
    val liquidGlassPlayerEnabled = expandedPlayerSkin == ExpandedPlayerSkin.LIQUID_GLASS

    val equalizerBands by viewModel.equalizerBands.collectAsStateWithLifecycle()
    val equalizerPreset by viewModel.equalizerPreset.collectAsStateWithLifecycle()
    val isEqualizerEnabled by viewModel.isEqualizerEnabled.collectAsStateWithLifecycle()

    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val isCurrentTrackFavorite = remember(favoriteIds, currentTrack?.id) {
        val currentId = currentTrack?.id
        if (currentId != null) {
            favoriteIds.contains(currentId)
        } else {
            false
        }
    }

    var showEqualizerDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    var dragDistanceY by remember { mutableFloatStateOf(0f) }

    val currentQueue by viewModel.currentQueue.collectAsStateWithLifecycle()
    val currentQueueIndex by viewModel.currentQueueIndex.collectAsStateWithLifecycle()

    val pagerTracks = remember(currentQueue, currentTrack) {
        if (currentQueue.isNotEmpty()) currentQueue else listOfNotNull(currentTrack)
    }

    val activeIndex = remember(pagerTracks, currentTrack, currentQueueIndex) {
        if (currentQueueIndex in pagerTracks.indices) {
            currentQueueIndex
        } else {
            val idx = pagerTracks.indexOfFirst { it.id == currentTrack?.id }
            if (idx >= 0) idx else 0
        }
    }

    val pagerState = rememberPagerState(
        initialPage = activeIndex.coerceIn(0, (pagerTracks.size - 1).coerceAtLeast(0))
    ) {
        pagerTracks.size.coerceAtLeast(1)
    }

    // Keep pager in sync with active track when track changes externally (e.g. playback completed)
    LaunchedEffect(activeIndex, pagerTracks.size) {
        if (activeIndex in pagerTracks.indices && pagerState.currentPage != activeIndex && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(
                page = activeIndex,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    // When user scrolls/swipes to a new page and it settles, change track smoothly (Auxio style)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .collect { settledPage ->
                if (settledPage in pagerTracks.indices && settledPage != activeIndex) {
                    viewModel.playTrackAtIndex(settledPage)
                }
            }
    }

    val coroutineScope = rememberCoroutineScope()
    // Pointer movement updates this scalar directly; graphicsLayer reads it without
    // recomposing the player hierarchy. Animatable is reserved for settle animation.
    val dragOffsetY = remember { mutableFloatStateOf(0f) }
    val dragSettleAnimation = remember { Animatable(0f) }
    var isDragSettling by remember { mutableStateOf(false) }
    val returnDragToStart: () -> Unit = {
        coroutineScope.launch {
            dragSettleAnimation.snapTo(dragOffsetY.value)
            isDragSettling = true
            dragSettleAnimation.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            dragOffsetY.value = 0f
            isDragSettling = false
        }
    }
    val localDensity = LocalDensity.current
    val dismissThresholdPx = with(localDensity) { 90.dp.toPx() }
    val context = LocalContext.current

    var showVisualizerModeHint by remember { mutableStateOf(false) }
    LaunchedEffect(visualizerMode) {
        showVisualizerModeHint = true
        delay(1200)
        showVisualizerModeHint = false
    }

    val miniPlayerBgMode by viewModel.miniPlayerBgMode.collectAsStateWithLifecycle()
    val miniPlayerCustomColor by viewModel.miniPlayerCustomColor.collectAsStateWithLifecycle()

    // The fallback is remembered unconditionally: a remember() inside the elvis made the
    // number of remember slots in this scope depend on whether the asynchronously parsed
    // specs had arrived yet, which shifts Compose's slot table between recompositions.
    val fallbackAudioSpecs = remember(currentTrack) {
        currentTrack?.let { t ->
            val ext = (if (t.path.isNotBlank()) t.path else t.uriString).substringBefore('?').substringAfterLast('.', "").uppercase().ifEmpty { "MP3" }
            val calcBitrate = if (t.size > 0 && t.duration > 0) ((t.size * 8L) / t.duration).toInt().coerceIn(32, 9216) else 320
            AudioTrackSpecs(
                format = ext,
                sampleRateHz = 44100,
                bitrateKbps = calcBitrate,
                bitDepth = if (ext == "FLAC") 0 else 16,
                channelCount = 2,
                isLossless = ext in listOf("FLAC", "WAV", "ALAC", "AIFF")
            )
        }
    }
    val audioSpecs = trackAudioSpecs ?: fallbackAudioSpecs

    val colorScheme = rememberPlayerColors(
        bgMode = miniPlayerBgMode,
        albumArtUri = currentTrack?.albumArtUri,
        customColorLong = miniPlayerCustomColor,
        trackKey = "${currentTrack?.id}_${currentTrack?.title}_${currentTrack?.albumArtUriString}"
    )

    val playerTimeColor = if (
        miniPlayerBgMode == MiniPlayerBgMode.LIGHT
    ) {
        Color.Black
    } else {
        colorScheme.onSurfaceVariantColor
    }

    val playerMaterialColorScheme = remember(colorScheme) {
        if (colorScheme.isDark) {
            darkColorScheme(
                surface = colorScheme.backgroundColor,
                onSurface = colorScheme.onSurfaceColor,
                onSurfaceVariant = colorScheme.onSurfaceVariantColor,
                primary = colorScheme.accentColor,
                onPrimary = colorScheme.onAccentColor,
                primaryContainer = colorScheme.accentColor.copy(alpha = 0.25f),
                onPrimaryContainer = colorScheme.accentColor,
                background = Color.Transparent,
                onBackground = colorScheme.onSurfaceColor,
                surfaceVariant = colorScheme.progressTrackColor,
                outline = colorScheme.onSurfaceVariantColor.copy(alpha = 0.35f)
            )
        } else {
            lightColorScheme(
                surface = colorScheme.backgroundColor,
                onSurface = colorScheme.onSurfaceColor,
                onSurfaceVariant = colorScheme.onSurfaceVariantColor,
                primary = colorScheme.accentColor,
                onPrimary = colorScheme.onAccentColor,
                primaryContainer = colorScheme.accentColor.copy(alpha = 0.15f),
                onPrimaryContainer = colorScheme.accentColor,
                background = Color.Transparent,
                onBackground = colorScheme.onSurfaceColor,
                surfaceVariant = colorScheme.progressTrackColor,
                outline = colorScheme.onSurfaceVariantColor.copy(alpha = 0.35f)
            )
        }
    }

    MaterialTheme(
        colorScheme = playerMaterialColorScheme,
        typography = com.example.ui.theme.Typography
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .zIndex(10f)
                .playerSharedBounds(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    key = KEY_PLAYER_CONTAINER,
                    clipShape = RectangleShape
                )
                .then(
                    if (colorScheme.isGradient && colorScheme.backgroundBrush != null) {
                        Modifier.background(colorScheme.backgroundBrush)
                    } else {
                        Modifier.background(colorScheme.backgroundColor)
                    }
                )
                .graphicsLayer {
                    translationY = (if (isDragSettling) dragSettleAnimation.value else dragOffsetY.value).coerceAtLeast(0f)
                }
                .testTag("player_screen")
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = getPlayerControlsAlpha() }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                dragDistanceY = 0f
                            },
                            onDragEnd = {
                                if (dragOffsetY.value > dismissThresholdPx) {
                                    onNavigateBack()
                                } else {
                                    returnDragToStart()
                                }
                                dragDistanceY = 0f
                            },
                            onDragCancel = {
                                returnDragToStart()
                                dragDistanceY = 0f
                            },
                            onDrag = { _, dragAmount ->
                                dragDistanceY += dragAmount.y
                                if (dragAmount.y > 0f || dragOffsetY.value > 0f) {
                                    // No coroutine or Animatable mutation per pointer event.
                                    // The graphics layer consumes this value directly.
                                    dragOffsetY.value =
                                        (dragOffsetY.value + dragAmount.y).coerceAtLeast(0f)
                                }
                            }
                        )
                    }
            ) {
                // Drag handle bar for swipe-down to dismiss
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 42.dp, height = 4.5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                }

                CenterAlignedTopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("player_collapse_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Свернуть плеер",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showSleepTimerDialog = true },
                            modifier = Modifier.testTag("player_sleep_timer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "Таймер сна",
                                tint = if (sleepTimerMode != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = { showEqualizerDialog = true },
                            modifier = Modifier.testTag("player_equalizer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Эквалайзер",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        }
    ) { paddingValues ->
        if (currentTrack == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Трек не выбран",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val track = currentTrack!!

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                val availableHeight = maxHeight
                val isCompact = availableHeight < 640.dp
                val isMedium = availableHeight in 640.dp..760.dp
                val configuration = LocalConfiguration.current
                val isLandscape = autoRotate && (maxWidth > maxHeight || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)

                if (liquidGlassPlayerEnabled) {
                    LiquidGlassPlayerContent(
                        track = track,
                        timeColor = Color.White,
                        isPlaying = isPlaying,
                        isShuffle = isShuffle,
                        repeatMode = repeatMode,
                        isFavorite = isCurrentTrackFavorite,
                        duration = duration,
                        positionFlow = viewModel.playbackPosition,
                        isCompact = isCompact,
                        onSeek = { viewModel.seekTo(it) },
                        onPrevious = { viewModel.previousTrack() },
                        onPlayPause = { viewModel.togglePlayPause() },
                        onNext = { viewModel.nextTrack() },
                        onSeekBack = { viewModel.seekBackward10s() },
                        onSeekForward = { viewModel.seekForward10s() },
                        onShuffle = { viewModel.toggleShuffle() },
                        onFavorite = { viewModel.toggleFavorite(track.id) },
                        onAddToPlaylist = { showAddToPlaylistDialog = true },
                        onRepeat = { viewModel.toggleRepeat() },
                        onQueue = onNavigateToQueue,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isLandscape) {
                    // Dedicated Landscape horizontal orientation layout for PlayerScreen
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Column: Artwork & Visualizer
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillMaxSize(),
                                    pageSpacing = 16.dp,
                                    key = { page -> "$page-${pagerTracks.getOrNull(page)?.id ?: page}" }
                                ) { page ->
                                    val pageTrack = pagerTracks.getOrNull(page)
                                    if (pageTrack != null) {
                                        PlayerArtworkCard(
                                            track = pageTrack,
                                            isPlaying = isPlaying && page == activeIndex,
                                            amplitudeFlow = viewModel.audioAmplitude,
                                            isLandscape = true,
                                            isCompact = isCompact,
                                            isMedium = isMedium,
                                            modifier = Modifier.fillMaxSize(),
                                            sharedTransitionScope = if (page == activeIndex) sharedTransitionScope else null,
                                            animatedVisibilityScope = if (page == activeIndex) animatedVisibilityScope else null
                                        )
                                    }
                                }
                            }

                            if (visualizerEnabled) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth(0.92f)
                                        .height(42.dp)
                                        .padding(top = 4.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { viewModel.cycleVisualizerMode() }
                                        .graphicsLayer { alpha = getPlayerControlsAlpha() }
                                        .testTag("player_visualizer_container_landscape")
                                ) {
                                    AudioVisualizerView(
                                        fftDataFlow = viewModel.visualizerData,
                                        waveformDataFlow = viewModel.visualizerWaveform,
                                        amplitudeFlow = viewModel.audioAmplitude,
                                        mode = visualizerMode,
                                        isPlaying = isPlaying,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = showVisualizerModeHint,
                                        enter = fadeIn(),
                                        exit = fadeOut()
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = visualizerMode.displayName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Right Column: Info, Slider, Secondary Controls, Primary Controls
                        Column(
                            modifier = Modifier
                                .weight(1.3f)
                                .fillMaxHeight()
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            // Title & Artist
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .playerSharedBounds(
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        key = KEY_PLAYER_TRACK_TEXT
                                    )
                                    .padding(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!appUsesLightTheme && miniPlayerBgMode == MiniPlayerBgMode.ALBUM_ART) {
                                        Color.Black
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (track.album.isNotBlank() && track.album != "Неизвестный альбом") {
                                    Text(
                                        text = track.album,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Progress Slider & Timestamps
                            PlayerProgressSection(
                                trackId = track.id,
                                positionFlow = viewModel.playbackPosition,
                                duration = duration,
                                isPlaying = isPlaying,
                                isCompact = isCompact,
                                onSeek = { viewModel.seekTo(it) },
                                sliderTestTag = "player_progress_slider_landscape",
                                timeColor = playerTimeColor,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .graphicsLayer { alpha = getPlayerControlsAlpha() }
                            )

                            // Secondary Controls: Shuffle, Favorite, Add to Playlist, Repeat
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = getPlayerControlsAlpha() },
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { viewModel.toggleShuffle() },
                                    modifier = Modifier.testTag("player_shuffle_button_landscape")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Shuffle,
                                        contentDescription = "Перемешать",
                                        tint = if (isShuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = { viewModel.toggleFavorite(track.id) },
                                    modifier = Modifier.testTag("player_favorite_button_landscape")
                                ) {
                                    val heartScale by animateFloatAsState(
                                        targetValue = if (isCurrentTrackFavorite) 1.2f else 1.0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessLow
                                        ),
                                        label = "heartScale_land"
                                    )
                                    Icon(
                                        imageVector = if (isCurrentTrackFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = if (isCurrentTrackFavorite) "Удалить из избранного" else "В избранное",
                                        tint = if (isCurrentTrackFavorite) FavoriteRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.graphicsLayer {
                                            scaleX = heartScale
                                            scaleY = heartScale
                                        }
                                    )
                                }

                                IconButton(
                                    onClick = { showAddToPlaylistDialog = true },
                                    modifier = Modifier.testTag("player_add_playlist_button_landscape")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlaylistAdd,
                                        contentDescription = "Добавить в плейлист",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = { viewModel.toggleRepeat() },
                                    modifier = Modifier.testTag("player_repeat_button_landscape")
                                ) {
                                    when (repeatMode) {
                                        RepeatMode.OFF -> Icon(
                                            imageVector = Icons.Default.Repeat,
                                            contentDescription = "Повтор выключен",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        RepeatMode.ALL -> Icon(
                                            imageVector = Icons.Default.Repeat,
                                            contentDescription = "Повтор всех",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        RepeatMode.ONE -> Icon(
                                            imageVector = Icons.Default.RepeatOne,
                                            contentDescription = "Повтор одного трека",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = onNavigateToQueue,
                                    modifier = Modifier.testTag("player_secondary_queue_button_landscape")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QueueMusic,
                                        contentDescription = "Список воспроизведения",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Primary Playback Controls: -10s, Prev, Play/Pause, Next, +10s
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = getPlayerControlsAlpha() },
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { viewModel.seekBackward10s() },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("player_seek_back_10_landscape")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Replay10,
                                        contentDescription = "Перемотка назад на 10 сек",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (pagerTracks.size > 1 && pagerState.currentPage > 0) {
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(
                                                    page = pagerState.currentPage - 1,
                                                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                                )
                                            }
                                        } else {
                                            viewModel.previousTrack()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("player_prev_button_landscape")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SkipPrevious,
                                        contentDescription = "Предыдущий трек",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }

                                FilledIconButton(
                                    onClick = { viewModel.togglePlayPause() },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .size(58.dp)
                                        .shadow(10.dp, CircleShape, spotColor = NeonCyan)
                                        .testTag("player_play_pause_button_landscape")
                                ) {
                                    AnimatedContent(
                                        targetState = isPlaying,
                                        transitionSpec = {
                                            (scaleIn(spring(dampingRatio = 0.6f, stiffness = 400f)) + fadeIn(tween(140)))
                                                .togetherWith(scaleOut(spring(dampingRatio = 0.6f, stiffness = 400f)) + fadeOut(tween(100)))
                                        },
                                        label = "player_play_pause_land_anim"
                                    ) { playing ->
                                        Icon(
                                            imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (playing) "Пауза" else "Воспроизведение",
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        if (pagerTracks.size > 1 && pagerState.currentPage < pagerTracks.size - 1) {
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(
                                                    page = pagerState.currentPage + 1,
                                                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                                )
                                            }
                                        } else {
                                            viewModel.nextTrack()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("player_next_button_landscape")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SkipNext,
                                        contentDescription = "Следующий трек",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { viewModel.seekForward10s() },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("player_seek_forward_10_landscape")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Forward10,
                                        contentDescription = "Перемотка вперед на 10 сек",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            // Characteristics of the played track (kHz, kbps, format) in landscape
                            if (audioSpecs != null) {
                                AudioSpecsBadge(
                                    specs = audioSpecs,
                                    track = track,
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .graphicsLayer { alpha = getPlayerControlsAlpha() }
                                        .testTag("player_audio_specs_landscape")
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = if (isCompact) 16.dp else 24.dp)
                            .padding(top = 2.dp, bottom = if (isCompact) 4.dp else 8.dp)
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        dragDistanceY = 0f
                                    },
                                    onDragEnd = {
                                        if (dragOffsetY.value > dismissThresholdPx) {
                                            onNavigateBack()
                                        } else {
                                            returnDragToStart()
                                        }
                                        dragDistanceY = 0f
                                    },
                                    onDragCancel = {
                                        returnDragToStart()
                                        dragDistanceY = 0f
                                    },
                                    onVerticalDrag = { _, dragAmount ->
                                        dragDistanceY += dragAmount
                                        if (dragAmount > 0f || dragOffsetY.value > 0f) {
                                            dragOffsetY.value =
                                                (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                        }
                                    }
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Responsive Album Art that flexibly scales to available height
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = if (isCompact) 2.dp else 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                pageSpacing = 16.dp,
                                key = { page -> "$page-${pagerTracks.getOrNull(page)?.id ?: page}" }
                            ) { page ->
                                val pageTrack = pagerTracks.getOrNull(page)
                                if (pageTrack != null) {
                                    PlayerArtworkCard(
                                        track = pageTrack,
                                        isPlaying = isPlaying && page == activeIndex,
                                        amplitudeFlow = viewModel.audioAmplitude,
                                        isLandscape = false,
                                        isCompact = isCompact,
                                        isMedium = isMedium,
                                        modifier = Modifier.fillMaxSize(),
                                        sharedTransitionScope = if (page == activeIndex) sharedTransitionScope else null,
                                        animatedVisibilityScope = if (page == activeIndex) animatedVisibilityScope else null
                                    )
                                }
                            }
                        }

                    // Visualizer Canvas View (scaled to fit screen height)
                    if (visualizerEnabled) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                // Extend beyond the padded player column so the visualizer reaches both screen edges.
                                .requiredWidth(configuration.screenWidthDp.dp)
                                .height(if (isCompact) 30.dp else if (isMedium) 36.dp else 42.dp)
                                .padding(vertical = 1.dp)
                                .clickable { viewModel.cycleVisualizerMode() }
                                .graphicsLayer { alpha = getPlayerControlsAlpha() }
                                .testTag("player_visualizer_container_portrait")
                        ) {
                            AudioVisualizerView(
                                fftDataFlow = viewModel.visualizerData,
                                waveformDataFlow = viewModel.visualizerWaveform,
                                amplitudeFlow = viewModel.audioAmplitude,
                                mode = visualizerMode,
                                isPlaying = isPlaying,
                                modifier = Modifier.fillMaxSize()
                            )

                            androidx.compose.animation.AnimatedVisibility(
                                visible = showVisualizerModeHint,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = visualizerMode.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.inverseOnSurface,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Track Title and Artist
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .playerSharedBounds(
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                key = KEY_PLAYER_TRACK_TEXT
                            )
                            .padding(horizontal = 8.dp, vertical = if (isCompact) 1.dp else 3.dp)
                    ) {
                        Text(
                            text = track.title,
                            style = if (isCompact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (!appUsesLightTheme && miniPlayerBgMode == MiniPlayerBgMode.ALBUM_ART) {
                                Color.Black
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = track.artist,
                            style = if (isCompact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (track.album.isNotBlank() && track.album != "Неизвестный альбом" && !isCompact) {
                            Text(
                                text = track.album,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Progress Slider & Timestamps
                    PlayerProgressSection(
                        trackId = track.id,
                        positionFlow = viewModel.playbackPosition,
                        duration = duration,
                        isPlaying = isPlaying,
                        isCompact = isCompact,
                        onSeek = { viewModel.seekTo(it) },
                        sliderTestTag = "player_progress_slider",
                        timeColor = playerTimeColor,
                        modifier = Modifier.graphicsLayer { alpha = getPlayerControlsAlpha() }
                    )

                    // Secondary controls: Shuffle, Favorite, Add to Playlist, Repeat
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (isCompact) 0.dp else 2.dp)
                            .graphicsLayer { alpha = getPlayerControlsAlpha() },
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Shuffle
                        IconButton(
                            onClick = { viewModel.toggleShuffle() },
                            modifier = Modifier.testTag("player_shuffle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = "Перемешать",
                                tint = if (isShuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Favorite
                        IconButton(
                            onClick = { viewModel.toggleFavorite(track.id) },
                            modifier = Modifier.testTag("player_favorite_button")
                        ) {
                            val heartScale by animateFloatAsState(
                                targetValue = if (isCurrentTrackFavorite) 1.2f else 1.0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessLow
                                ),
                                label = "heartScale"
                            )
                            Icon(
                                imageVector = if (isCurrentTrackFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = if (isCurrentTrackFavorite) "Удалить из избранного" else "В избранное",
                                tint = if (isCurrentTrackFavorite) FavoriteRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = heartScale
                                    scaleY = heartScale
                                }
                            )
                        }

                        // Add to Playlist
                        IconButton(
                            onClick = { showAddToPlaylistDialog = true },
                            modifier = Modifier.testTag("player_add_playlist_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlaylistAdd,
                                contentDescription = "Добавить в плейлист",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Repeat Mode (OFF, ALL, ONE)
                        IconButton(
                            onClick = { viewModel.toggleRepeat() },
                            modifier = Modifier.testTag("player_repeat_button")
                        ) {
                            when (repeatMode) {
                                RepeatMode.OFF -> Icon(
                                    imageVector = Icons.Default.Repeat,
                                    contentDescription = "Повтор выключен",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                RepeatMode.ALL -> Icon(
                                    imageVector = Icons.Default.Repeat,
                                    contentDescription = "Повтор всех",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                RepeatMode.ONE -> Icon(
                                    imageVector = Icons.Default.RepeatOne,
                                    contentDescription = "Повтор одного трека",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        // Queue / Список воспроизведения (First tab of Main Screen)
                        IconButton(
                            onClick = onNavigateToQueue,
                            modifier = Modifier.testTag("player_bottom_queue_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QueueMusic,
                                contentDescription = "Список воспроизведения",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Primary Playback Controls: -10s, Prev, Play/Pause, Next, +10s
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (isCompact) 1.dp else 3.dp)
                            .graphicsLayer { alpha = getPlayerControlsAlpha() },
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Replay 10s
                        IconButton(
                            onClick = { viewModel.seekBackward10s() },
                            modifier = Modifier
                                .size(if (isCompact) 40.dp else 46.dp)
                                .testTag("player_seek_back_10")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = "Перемотка назад на 10 сек",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(if (isCompact) 24.dp else 26.dp)
                            )
                        }

                        // Previous Track
                        IconButton(
                            onClick = {
                                if (pagerTracks.size > 1 && pagerState.currentPage > 0) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(
                                            page = pagerState.currentPage - 1,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                        )
                                    }
                                } else {
                                    viewModel.previousTrack()
                                }
                            },
                            modifier = Modifier
                                .size(if (isCompact) 46.dp else 52.dp)
                                .testTag("player_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = "Предыдущий трек",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(if (isCompact) 30.dp else 34.dp)
                            )
                        }

                        // Main Play/Pause Button
                        FilledIconButton(
                            onClick = { viewModel.togglePlayPause() },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .size(if (isCompact) 58.dp else 66.dp)
                                .shadow(if (isCompact) 8.dp else 12.dp, CircleShape, spotColor = NeonCyan)
                                .testTag("player_play_pause_button")
                        ) {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    (scaleIn(spring(dampingRatio = 0.6f, stiffness = 400f)) + fadeIn(tween(140)))
                                        .togetherWith(scaleOut(spring(dampingRatio = 0.6f, stiffness = 400f)) + fadeOut(tween(100)))
                                },
                                label = "player_play_pause_button_anim"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playing) "Пауза" else "Воспроизведение",
                                    modifier = Modifier.size(if (isCompact) 32.dp else 36.dp)
                                )
                            }
                        }

                        // Next Track
                        IconButton(
                            onClick = {
                                if (pagerTracks.size > 1 && pagerState.currentPage < pagerTracks.size - 1) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(
                                            page = pagerState.currentPage + 1,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                        )
                                    }
                                } else {
                                    viewModel.nextTrack()
                                }
                            },
                            modifier = Modifier
                                .size(if (isCompact) 46.dp else 52.dp)
                                .testTag("player_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Следующий трек",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(if (isCompact) 30.dp else 34.dp)
                            )
                        }

                        // Forward 10s
                        IconButton(
                            onClick = { viewModel.seekForward10s() },
                            modifier = Modifier
                                .size(if (isCompact) 40.dp else 46.dp)
                                .testTag("player_seek_forward_10")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = "Перемотка вперед на 10 сек",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(if (isCompact) 24.dp else 26.dp)
                            )
                        }
                    }

                    // Characteristics of the played track (kHz, kbps, format)
                    if (audioSpecs != null) {
                        AudioSpecsBadge(
                            specs = audioSpecs,
                            track = track,
                            modifier = Modifier
                                .padding(top = if (isCompact) 2.dp else 4.dp, bottom = if (isCompact) 2.dp else 4.dp)
                                .graphicsLayer { alpha = getPlayerControlsAlpha() }
                                .testTag("player_audio_specs_badge")
                        )
                    }
                }
                }
            }
        }
    }
    }

    // Modal Dialogs
    if (showEqualizerDialog) {
        EqualizerDialog(
            isEnabled = isEqualizerEnabled,
            bands = equalizerBands,
            currentPreset = equalizerPreset,
            onEnableChanged = { viewModel.setEqualizerEnabled(it) },
            onPresetSelected = { viewModel.setEqualizerPreset(it) },
            onBandLevelChanged = { band, level -> viewModel.setEqualizerBandLevel(band, level) },
            onDismiss = { showEqualizerDialog = false },
            viewModel = viewModel
        )
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentMode = sleepTimerMode,
            remainingMillis = sleepTimerRemaining,
            onSetTimer = { viewModel.setSleepTimer(it) },
            onCancelTimer = { viewModel.cancelSleepTimer() },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showAddToPlaylistDialog && currentTrack != null) {
        AddToPlaylistDialog(
            track = currentTrack!!,
            playlists = playlists,
            getPlaylistTracks = { viewModel.getPlaylistTracks(it) },
            onPlaylistSelected = { pl ->
                viewModel.addTrackToPlaylist(pl.id, currentTrack!!.id)
                showAddToPlaylistDialog = false
            },
            onCreateNewClicked = {
                showAddToPlaylistDialog = false
                showCreatePlaylistDialog = true
            },
            onDismiss = { showAddToPlaylistDialog = false }
        )
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            title = "Новый плейлист",
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }
    }
}

@Composable
private fun LiquidGlassPlayerContent(
    track: Track,
    timeColor: Color,
    isPlaying: Boolean,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    isFavorite: Boolean,
    duration: Long,
    positionFlow: StateFlow<Long>,
    isCompact: Boolean,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onShuffle: () -> Unit,
    onFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRepeat: () -> Unit,
    onQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier = modifier.background(Color.Black)) {
        val artworkHeight = if (maxWidth > maxHeight) {
            maxHeight * 0.62f
        } else {
            minOf(maxWidth, maxHeight * if (isCompact) 0.46f else 0.58f)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
        ) {
            AsyncImage(
                model = track.albumArtUri ?: R.drawable.ic_default_art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.30f),
                                Color.Black.copy(alpha = 0.10f),
                                Color.Black.copy(alpha = 0.54f)
                            )
                        )
                    )
            )
        }

        // Blur the captured artwork as a full-screen backdrop. The Backdrop library
        // supplies the compatibility path for older Android versions as well.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    effects = { backdropBlur(38.dp.toPx()) },
                    onDrawSurface = { drawRect(Color.Black.copy(alpha = 0.18f)) }
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(2.dp))

            // The cover deliberately touches both horizontal screen edges.
            AsyncImage(
                model = track.albumArtUri ?: R.drawable.ic_default_art,
                contentDescription = "Обложка трека",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(artworkHeight)
                    .testTag("liquid_glass_album_art")
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { RoundedCornerShape(30.dp) },
                        effects = { backdropBlur(22.dp.toPx()) },
                        onDrawSurface = { drawRect(Color.White.copy(alpha = 0.17f)) }
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(30.dp)
                    )
                    .padding(horizontal = 20.dp, vertical = if (isCompact) 12.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(if (isCompact) 8.dp else 12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(50) },
                            effects = { backdropBlur(9.dp.toPx()) },
                            onDrawSurface = { drawRect(Color.White.copy(alpha = 0.10f)) }
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    PlayerProgressSection(
                        trackId = track.id,
                        positionFlow = positionFlow,
                        duration = duration,
                        isPlaying = isPlaying,
                        isCompact = isCompact,
                        onSeek = onSeek,
                        sliderTestTag = "liquid_glass_progress_slider",
                        timeColor = timeColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onShuffle, modifier = Modifier.testTag("liquid_glass_shuffle")) {
                        Icon(Icons.Default.Shuffle, contentDescription = "Перемешать", tint = if (isShuffle) Color.White else Color.White.copy(alpha = 0.62f))
                    }
                    IconButton(onClick = onFavorite, modifier = Modifier.testTag("liquid_glass_favorite")) {
                        Icon(if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Избранное", tint = if (isFavorite) FavoriteRed else Color.White)
                    }
                    IconButton(onClick = onAddToPlaylist, modifier = Modifier.testTag("liquid_glass_add_playlist")) {
                        Icon(Icons.Default.PlaylistAdd, contentDescription = "Добавить в плейлист", tint = Color.White)
                    }
                    IconButton(onClick = onRepeat, modifier = Modifier.testTag("liquid_glass_repeat")) {
                        Icon(if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, contentDescription = "Повтор", tint = if (repeatMode == RepeatMode.OFF) Color.White.copy(alpha = 0.62f) else Color.White)
                    }
                    IconButton(onClick = onQueue, modifier = Modifier.testTag("liquid_glass_queue")) {
                        Icon(Icons.Default.QueueMusic, contentDescription = "Очередь", tint = Color.White)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onSeekBack, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Replay10, contentDescription = "Назад на 10 секунд", tint = Color.White, modifier = Modifier.size(25.dp))
                    }
                    IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp).testTag("liquid_glass_previous")) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Предыдущий трек", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                    FilledIconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.size(if (isCompact) 62.dp else 70.dp).shadow(12.dp, CircleShape),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.88f),
                            contentColor = Color(0xFF242424)
                        )
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Пауза" else "Воспроизведение",
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(52.dp).testTag("liquid_glass_next")) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Следующий трек", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                    IconButton(onClick = onSeekForward, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Forward10, contentDescription = "Вперёд на 10 секунд", tint = Color.White, modifier = Modifier.size(25.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun AudioSpecsBadge(
    specs: AudioTrackSpecs,
    track: Track,
    modifier: Modifier = Modifier
) {
    var showDetailsDialog by remember { mutableStateOf(false) }

    Surface(
        onClick = { showDetailsDialog = true },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.testTag("audio_specs_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Format chip (MP3, FLAC, AAC, WAV, etc.)
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (specs.isLossless) NeonCyan.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                border = BorderStroke(
                    1.dp,
                    if (specs.isLossless) NeonCyan.copy(alpha = 0.7f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                )
            ) {
                Text(
                    text = specs.format.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (specs.isLossless) NeonCyan else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            // Sample rate in kHz (e.g. 44.1 kHz, 48 kHz, 96 kHz)
            Text(
                text = specs.sampleRateFormatted,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = "•",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )

            // Bitrate in kbps (e.g. 320 kbps, 1411 kbps)
            Text(
                text = specs.bitrateFormatted.ifEmpty { "320 kbps" },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (specs.bitDepthFormatted.isNotEmpty()) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Text(
                    text = specs.bitDepthFormatted,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = "Характеристики звука",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp)
            )
        }
    }

    if (showDetailsDialog) {
        AudioSpecsDetailsDialog(
            specs = specs,
            track = track,
            onDismiss = { showDetailsDialog = false }
        )
    }
}

@Composable
fun AudioSpecsDetailsDialog(
    specs: AudioTrackSpecs,
    track: Track,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Характеристики звука",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AudioSpecRow(label = "Формат / Кодек", value = specs.format.uppercase() + if (specs.isLossless) " (Lossless)" else "")
                AudioSpecRow(label = "Частота дискретизации", value = "${specs.sampleRateHz} Гц (${specs.sampleRateFormatted})")
                AudioSpecRow(label = "Битрейт", value = "${specs.bitrateKbps} кбит/с")
                AudioSpecRow(label = "Разрядность", value = "${specs.bitDepth} бит")
                AudioSpecRow(label = "Каналы", value = "${specs.channelCount} (${specs.channelsFormatted})")
                if (track.size > 0) {
                    val sizeMb = track.size / (1024.0 * 1024.0)
                    AudioSpecRow(label = "Размер файла", value = String.format(java.util.Locale.US, "%.2f МБ", sizeMb))
                }
                if (track.path.isNotBlank()) {
                    AudioSpecRow(label = "Файл", value = track.path.substringAfterLast('/'))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        }
    )
}

@Composable
private fun AudioSpecRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.3f)
        )
    }
}

@Composable
private fun PlayerArtworkCard(
    track: Track,
    isPlaying: Boolean,
    amplitudeFlow: StateFlow<Float>,
    isLandscape: Boolean,
    isCompact: Boolean,
    isMedium: Boolean,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val infiniteTransition = rememberInfiniteTransition(label = "artwork_pulse_transition")
    val pulseScaleState = infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isPlaying) 1.035f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = AnimRepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val amplitudeState = amplitudeFlow.collectAsStateWithLifecycle()
    val playbackStateScaleState = animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.94f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 300f),
        label = "playback_state_scale"
    )

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val artSize = if (isLandscape) {
            minOf(maxWidth * 0.88f, maxHeight * 0.92f).coerceAtLeast(120.dp)
        } else {
            minOf(
                maxWidth * (if (isCompact) 0.68f else if (isMedium) 0.73f else 0.78f),
                maxHeight * (if (isCompact) 0.70f else if (isMedium) 0.75f else 0.80f)
            ).coerceAtLeast(90.dp)
        }

        val context = LocalContext.current
        val artRequest = remember(track.albumArtUri) {
            ImageRequest.Builder(context)
                .data(track.albumArtUri ?: R.drawable.ic_default_art)
                .crossfade(180)
                .error(R.drawable.ic_default_art)
                .build()
        }

        Box(
            modifier = Modifier
                .size(artSize)
                .graphicsLayer {
                    val amp = amplitudeState.value
                    val ampPulse = if (isPlaying) 1.0f + (amp * 0.045f) else 1.0f
                    val scale = pulseScaleState.value * ampPulse * playbackStateScaleState.value
                    scaleX = scale
                    scaleY = scale
                    cameraDistance = 14f * density
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize(0.94f)
                    .shadow(
                        elevation = if (isPlaying) (if (isLandscape) 16.dp else 22.dp) else (if (isLandscape) 7.dp else 9.dp),
                        shape = RoundedCornerShape(if (isLandscape) 22.dp else 28.dp),
                        spotColor = if (isPlaying) NeonCyan.copy(alpha = 0.32f) else Color.Black.copy(alpha = 0.16f),
                        ambientColor = if (isPlaying) NeonPurple.copy(alpha = 0.18f) else Color.Transparent
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .playerSharedElement(
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        key = KEY_PLAYER_ALBUM_ART,
                        clipShape = RoundedCornerShape(if (isLandscape) 20.dp else 26.dp)
                    )
                    .clip(RoundedCornerShape(if (isLandscape) 20.dp else 26.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = artRequest,
                    contentDescription = "Обложка трека",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun PlayerProgressSection(
    trackId: Long,
    positionFlow: StateFlow<Long>,
    duration: Long,
    isPlaying: Boolean,
    isCompact: Boolean,
    onSeek: (Long) -> Unit,
    sliderTestTag: String,
    timeColor: Color,
    modifier: Modifier = Modifier
) {
    val rawPosition by positionFlow.collectAsStateWithLifecycle()
    var isUserScrubbing by remember(trackId) { mutableStateOf(false) }
    var scrubPosition by remember(trackId) { mutableFloatStateOf(0f) }

    val smoothAnimatedPos = remember(trackId) { Animatable(0f) }

    LaunchedEffect(trackId) {
        isUserScrubbing = false
        scrubPosition = 0f
        smoothAnimatedPos.snapTo(0f)
    }

    LaunchedEffect(rawPosition, isPlaying, isUserScrubbing, trackId) {
        if (!isUserScrubbing) {
            val rawFloat = rawPosition.toFloat()
            if (!isPlaying) {
                smoothAnimatedPos.snapTo(rawFloat)
            } else {
                if (abs(smoothAnimatedPos.value - rawFloat) > 1200f) {
                    smoothAnimatedPos.snapTo(rawFloat)
                }
                val target = if (duration > 0) minOf(duration.toFloat(), rawFloat + 250f) else rawFloat + 250f
                smoothAnimatedPos.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 250, easing = LinearEasing)
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (isCompact) 0.dp else 2.dp)
    ) {
        val currentFloat = if (isUserScrubbing) scrubPosition else smoothAnimatedPos.value
        val sliderVal = if (duration > 0) currentFloat.coerceIn(0f, duration.toFloat()) else 0f

        val accentColor = MaterialTheme.colorScheme.primary

        GlowProgressSlider(
            value = sliderVal,
            onValueChange = {
                isUserScrubbing = true
                scrubPosition = it
            },
            onValueChangeFinished = {
                onSeek(scrubPosition.toLong())
                isUserScrubbing = false
            },
            valueRange = 0f..(if (duration > 0) duration.toFloat() else 1f),
            accentColor = accentColor,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            trackHeight = 4.dp,
            thumbRadius = 5.dp,
            glowRadius = 14.dp,
            glowAlpha = 0.36f,
            testTag = sliderTestTag
        )

        val currentSeconds = (currentFloat / 1000f).toLong().coerceAtLeast(0L)
        val formattedCurrent = remember(currentSeconds) { formatTime(currentSeconds * 1000L) }
        val formattedDuration = remember(duration) { formatTime(duration) }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formattedCurrent,
                style = MaterialTheme.typography.labelSmall,
                color = timeColor
            )
            Text(
                text = formattedDuration,
                style = MaterialTheme.typography.labelSmall,
                color = timeColor
            )
        }
    }
}
