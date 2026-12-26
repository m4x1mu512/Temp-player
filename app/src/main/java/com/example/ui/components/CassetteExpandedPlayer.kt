package com.example.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimationRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.SettingsDataStore
import com.example.data.model.RepeatMode
import com.example.data.model.Track
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random

private val CassetteBody = Color(0xFF0F1013)
private val CassettePanel = Color(0xFFE4E3F0)
private val CassetteOrange = Color(0xFFFFA51F)
private val CassetteInk = Color(0xFF171821)
private val CassetteWhite = Color(0xFFF7F5F0)
private val CassetteRed = Color(0xFFD93A2C)

@Composable
internal fun CassetteExpandedPlayer(
    track: Track,
    isPlaying: Boolean,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    duration: Long,
    positionFlow: StateFlow<Long>,
    onCollapse: () -> Unit,
    onQueue: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The cassette deck is drawn for portrait only: lock the orientation
    // while it is on screen (even when the auto-rotate setting is on) and
    // hand rotation back to the setting when it leaves the composition.
    // Liquid Glass and the classic skin keep following the setting because
    // this composable only exists for the cassette skin while expanded.
    val context = LocalContext.current
    val activity = context as? Activity
    val settingsDataStore = remember(context.applicationContext) {
        SettingsDataStore(context.applicationContext)
    }
    val autoRotate by settingsDataStore.autoRotateFlow.collectAsStateWithLifecycle(initialValue = true)
    val currentAutoRotate by rememberUpdatedState(autoRotate)
    LaunchedEffect(autoRotate) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    DisposableEffect(activity) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            activity?.requestedOrientation = if (currentAutoRotate) {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    val position by positionFlow.collectAsStateWithLifecycle(initialValue = 0L)
    val total = duration.coerceAtLeast(0L)
    val current = position.coerceIn(0L, total.coerceAtLeast(1L))
    val timeText = remember(current) { cassetteTime(current) }
    val totalText = remember(total) { cassetteTime(total) }

    Surface(modifier = modifier.fillMaxSize(), color = CassetteBody) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight
            if (landscape) {
                Row(Modifier.fillMaxSize()) {
                    CassetteMainDeck(
                        track, isPlaying, timeText, totalText, current, total,
                        onSeek, onCollapse, Modifier.weight(1f).fillMaxHeight()
                    )
                    CassetteControlPanel(
                        isPlaying, isShuffle, repeatMode, onPlayPause, onPrevious, onNext, onSeekBack,
                        onSeekForward, onShuffle, onRepeat, onQueue,
                        Modifier.width(132.dp).fillMaxHeight()
                    )
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    CassetteMainDeck(
                        track, isPlaying, timeText, totalText, current, total,
                        onSeek, onCollapse, Modifier.weight(1f).fillMaxHeight()
                    )
                    CassetteControlPanel(
                        isPlaying, isShuffle, repeatMode, onPlayPause, onPrevious, onNext, onSeekBack,
                        onSeekForward, onShuffle, onRepeat, onQueue,
                        Modifier.width(112.dp).fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun CassetteMainDeck(
    track: Track,
    isPlaying: Boolean,
    timeText: String,
    totalText: String,
    position: Long,
    duration: Long,
    onSeek: (Long) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier
) {
    // Scrub like the classic skin: dragging only moves the thumb (and the time
    // label), the actual seek happens once on release. Seeking on every drag event
    // flushed the player pipeline dozens of times per drag and could trigger a
    // crossfade while the user was still holding the thumb near the end.
    var isScrubbing by remember(track.id) { mutableStateOf(false) }
    var scrubPositionMs by remember(track.id) { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        val cassetteMaxHeight = maxHeight * 0.48f
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "TEMPMAN",
                    color = Color(0xFFF2F1F8),
                    fontSize = 31.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 6.sp,
                    maxLines = 1
                )
                Text(
                    "STEREO CASSETTE PLAYER  •  FM-8",
                    color = Color(0xFFE0DFE9),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, top = 26.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(9.dp).clip(CircleShape)
                            .background(if (isPlaying) CassetteOrange else Color(0xFF625C58))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "OPERATION",
                        color = CassetteWhite,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
            }

            CassetteWindow(
                track = track,
                isPlaying = isPlaying,
                progress = if (duration > 0L) {
                    position.toFloat() / duration.toFloat()
                } else {
                    0f
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .heightIn(max = cassetteMaxHeight)
                    .aspectRatio(33f / 52f)
            )

            Column(
                Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val displayedTimeText = if (isScrubbing) {
                        cassetteTime(scrubPositionMs.toLong())
                    } else {
                        timeText
                    }
                    Text("$displayedTimeText / $totalText", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    Text(
                        "TAPE COUNTER",
                        color = CassetteWhite,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        textAlign = TextAlign.Center
                    )
                }
                Slider(
                    value = when {
                        isScrubbing -> scrubPositionMs.coerceIn(0f, duration.coerceAtLeast(1L).toFloat())
                        duration > 0 -> position.toFloat().coerceIn(0f, duration.toFloat())
                        else -> 0f
                    },
                    onValueChange = { value ->
                        isScrubbing = true
                        scrubPositionMs = value
                    },
                    onValueChangeFinished = {
                        onSeek(scrubPositionMs.toLong())
                        isScrubbing = false
                    },
                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(30.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = CassetteOrange,
                        activeTrackColor = CassetteOrange,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                    )
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val titleSize = (
                        maxWidth.value * 0.92f /
                            (track.title.length.coerceAtLeast(1) * 0.56f)
                        ).coerceIn(8f, 14f).sp
                    Text(
                        text = track.title,
                        color = Color.White,
                        fontSize = titleSize,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val artistSize = (
                        maxWidth.value * 0.92f /
                            (track.artist.length.coerceAtLeast(1) * 0.54f)
                        ).coerceIn(7f, 11f).sp
                    Text(
                        text = track.artist,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = artistSize,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text(
                    "OPEN  ▶",
                    color = Color(0xFFF1F0F6),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    modifier = Modifier.clickable(onClick = onCollapse)
                )
            }
        }
    }
}

/**
 * Portrait cassette drawn after the TDK A90 reference: cream paper label on the
 * left, reel wells + tape window in the middle, printed brand column, and the
 * head-access panel with four oval holes on the right edge.
 */
@Composable
private fun CassetteWindow(
    track: Track,
    isPlaying: Boolean,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val shellShape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .shadow(16.dp, shellShape)
            .clip(shellShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF34373E),
                        Color(0xFF212329),
                        Color(0xFF15161A),
                        Color(0xFF24262C)
                    )
                )
            )
            .border(1.dp, Color(0xFF454A52), shellShape)
            .padding(8.dp)
    ) {
        // Molded shell below everything: fine vertical ribs, recessed inner
        // panel, dust and hairline scratches.
        Canvas(Modifier.fillMaxSize()) {
            drawCassetteShellTexture()
        }

        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CassetteLabel(
                track = track,
                modifier = Modifier.weight(0.80f).fillMaxHeight()
            )

            CassetteCentreColumn(
                isPlaying = isPlaying,
                progress = progress.coerceIn(0f, 1f),
                modifier = Modifier.weight(1.55f).fillMaxHeight()
            )

            CassetteBranding(
                modifier = Modifier.weight(0.50f).fillMaxHeight()
            )

            CassetteHeadPanel(
                modifier = Modifier.weight(0.55f).fillMaxHeight()
            )
        }

        // Soft vignette and edge light over the whole shell, like a studio
        // photo on black: bright top/left rim, falling to shadow at the edges.
        Canvas(Modifier.fillMaxSize().clip(shellShape)) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.10f),
                        Color.Black.copy(alpha = 0.34f)
                    ),
                    center = center,
                    radius = size.maxDimension * 0.72f
                )
            )
            drawLine(
                color = Color.White.copy(alpha = 0.22f),
                start = Offset(2.dp.toPx(), 1.dp.toPx()),
                end = Offset(size.width - 2.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = Color.White.copy(alpha = 0.10f),
                start = Offset(1.dp.toPx(), 2.dp.toPx()),
                end = Offset(1.dp.toPx(), size.height - 2.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = Color.Black.copy(alpha = 0.5f),
                start = Offset(2.dp.toPx(), size.height - 1.dp.toPx()),
                end = Offset(size.width - 2.dp.toPx(), size.height - 1.dp.toPx()),
                strokeWidth = 1.2.dp.toPx()
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.028f),
                radius = size.width * 0.35f,
                center = Offset(size.width * 0.25f, size.height * 0.16f)
            )
        }

        // Four recessed Phillips screws in the corners, each turned a little
        // differently, as screws on a real shell never line up.
        Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CassetteScrew(rotation = 24f)
                CassetteScrew(rotation = 78f)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CassetteScrew(rotation = 141f)
                CassetteScrew(rotation = 312f)
            }
        }
    }
}

@Composable
private fun CassetteLabel(track: Track, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(3.dp)
    BoxWithConstraints(
        modifier = modifier
            .shadow(2.dp, shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF2EDE0),
                        Color(0xFFECE6D6),
                        Color(0xFFE3DBC8)
                    )
                )
            )
            .border(1.dp, Color(0xFF9A9584), shape),
        contentAlignment = Alignment.Center
    ) {
        // Paper grain: deterministic speckles and fibres over the cream stock.
        Canvas(Modifier.fillMaxSize()) {
            val rnd = Random(99)
            repeat(320) {
                val x = rnd.nextFloat() * size.width
                val y = rnd.nextFloat() * size.height
                val dotAlpha = 0.03f + rnd.nextFloat() * 0.06f
                drawCircle(
                    color = if (rnd.nextBoolean()) {
                        Color(0xFF8A8171).copy(alpha = dotAlpha)
                    } else {
                        Color(0xFF5B5648).copy(alpha = dotAlpha)
                    },
                    radius = 0.4.dp.toPx() + rnd.nextFloat() * 0.8.dp.toPx(),
                    center = Offset(x, y)
                )
            }
            repeat(50) {
                val x = rnd.nextFloat() * size.width
                val y = rnd.nextFloat() * size.height
                val len = 2.dp.toPx() + rnd.nextFloat() * 5.dp.toPx()
                drawLine(
                    color = Color(0xFF7A7360).copy(alpha = 0.05f + rnd.nextFloat() * 0.05f),
                    start = Offset(x, y),
                    end = Offset(x + len * 0.3f, y + len),
                    strokeWidth = 0.6.dp.toPx()
                )
            }
        }

        // Characteristic red edge stripes, proportional to the label width.
        val stripeWidth = maxWidth * 0.11f
        Box(
            Modifier.align(Alignment.CenterStart).fillMaxHeight().width(stripeWidth)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFFE04434), CassetteRed, Color(0xFFC23225))
                    )
                )
        )
        Box(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(stripeWidth)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFFC23225), CassetteRed, Color(0xFFE04434))
                    )
                )
        )

        val cassetteLabel = "${track.artist} — ${track.title}"
        // The rotated label uses the full height of the cream paper area.
        // Shrink the type for long artist/title combinations instead of clipping the text.
        val labelFontSize = (
            maxHeight.value * 0.96f /
                (cassetteLabel.length.coerceAtLeast(1) * 0.52f)
            ).coerceIn(4f, 16f).sp
        Text(
            text = cassetteLabel,
            color = Color(0xFF174EA6),
            fontSize = labelFontSize,
            fontFamily = FontFamily(Font(R.font.neucha)),
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = TextAlign.Center,
            modifier = Modifier.requiredWidth(maxHeight).graphicsLayer { rotationZ = 270f }
        )

        // Black side-A box at the foot of the label, letter turned along the label.
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                .size(17.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF141518)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "A",
                color = Color(0xFFF0EBDD),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer { rotationZ = 270f }
            )
        }
    }
}

@Composable
private fun CassetteCentreColumn(
    isPlaying: Boolean,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(5.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1E2227),
                        Color(0xFF0C0E11),
                        Color(0xFF16191E)
                    )
                )
            )
            .border(1.dp, Color(0xFF3D434B), shape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Layout weights on each side of the window add up to the same 0.40
        // as before (0.16 strip + 0.24 reel), so the window below keeps its
        // exact size and position — only the reel centres move closer to it.
        CassetteRibbedStrip(
            Modifier.weight(0.16f).fillMaxWidth(0.88f).align(Alignment.CenterHorizontally)
        )
        // Reels are plain hubs in dark wells: the wound tape stays hidden
        // behind the shell plate and is only seen through the window below.
        CassetteReel(
            isPlaying = isPlaying,
            modifier = Modifier.weight(0.24f).fillMaxWidth()
        )
        CassetteTape(
            progress = progress,
            modifier = Modifier.weight(0.20f).fillMaxWidth(0.64f).align(Alignment.CenterHorizontally)
        )
        CassetteReel(
            isPlaying = isPlaying,
            modifier = Modifier.weight(0.24f).fillMaxWidth()
        )
        CassetteRibbedStrip(
            Modifier.weight(0.16f).fillMaxWidth(0.88f).align(Alignment.CenterHorizontally)
        )
    }
}

/** Grey ribbed rectangle closing the top/bottom of the centre mechanism. */
@Composable
private fun CassetteRibbedStrip(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier.clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF3C4148), Color(0xFF22252B), Color(0xFF31353C))
                )
            )
            .border(1.dp, Color(0xFF05070A), shape)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 2.dp.toPx()
            var x = step
            while (x < size.width) {
                drawLine(
                    color = Color.Black.copy(alpha = 0.35f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 0.8.dp.toPx()
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.10f),
                    start = Offset(x + 0.8.dp.toPx(), 0f),
                    end = Offset(x + 0.8.dp.toPx(), size.height),
                    strokeWidth = 0.6.dp.toPx()
                )
                x += step
            }
        }
    }
}

/**
 * Printed brand column: white lettering running bottom-to-top along the long
 * axis of the cassette, drawn with the native canvas so every line can sit
 * exactly where it sits on the reference shell.
 */
@Composable
private fun CassetteBranding(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1C1E23), Color(0xFF121317), Color(0xFF1A1C20))
                )
            )
            .border(1.dp, Color(0xFF33363D), shape)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val canvas = drawContext.canvas.nativeCanvas

            fun verticalText(
                text: String,
                x: Float,
                y: Float,
                textSize: Float,
                style: Int,
                spacing: Float = 0f
            ) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(233, 235, 238)
                    this.textSize = textSize
                    typeface = Typeface.create(Typeface.SANS_SERIF, style)
                    this.letterSpacing = spacing
                    textAlign = Paint.Align.CENTER
                }
                canvas.save()
                canvas.translate(x, y)
                canvas.rotate(-90f)
                canvas.drawText(text, 0f, textSize * 0.35f, paint)
                canvas.restore()
            }

            verticalText(
                "MADE IN JAPAN",
                size.width * 0.68f,
                size.height * 0.20f,
                size.width * 0.20f,
                Typeface.NORMAL,
                0.12f
            )
            verticalText(
                "A|90",
                size.width * 0.52f,
                size.height * 0.375f,
                size.width * 0.60f,
                Typeface.BOLD
            )
            verticalText(
                "Normal Bias 120µs EQ",
                size.width * 0.38f,
                size.height * 0.56f,
                size.width * 0.27f,
                Typeface.NORMAL,
                0.02f
            )
            verticalText(
                "TDK",
                size.width * 0.52f,
                size.height * 0.735f,
                size.width * 0.66f,
                Typeface.BOLD
            )

            // Diamond maker's mark below the TDK lettering.
            val diamondCenter = Offset(size.width * 0.52f, size.height * 0.825f)
            val diamondRadius = size.width * 0.30f
            val diamond = Path().apply {
                moveTo(diamondCenter.x, diamondCenter.y - diamondRadius)
                lineTo(diamondCenter.x + diamondRadius, diamondCenter.y)
                lineTo(diamondCenter.x, diamondCenter.y + diamondRadius)
                lineTo(diamondCenter.x - diamondRadius, diamondCenter.y)
                close()
            }
            val diamondStroke = maxOf(0.8.dp.toPx(), size.width * 0.05f)
            drawPath(
                path = diamond,
                color = Color(0xFFE9EBEE),
                style = Stroke(width = diamondStroke)
            )
            listOf(
                Offset(diamondCenter.x, diamondCenter.y - diamondRadius),
                Offset(diamondCenter.x + diamondRadius, diamondCenter.y),
                Offset(diamondCenter.x, diamondCenter.y + diamondRadius),
                Offset(diamondCenter.x - diamondRadius, diamondCenter.y)
            ).forEach { vertex ->
                drawLine(
                    color = Color(0xFFE9EBEE).copy(alpha = 0.8f),
                    start = diamondCenter,
                    end = vertex,
                    strokeWidth = diamondStroke * 0.7f
                )
            }
            drawLine(
                color = Color(0xFFE9EBEE).copy(alpha = 0.8f),
                start = Offset(diamondCenter.x - diamondRadius, diamondCenter.y),
                end = Offset(diamondCenter.x + diamondRadius, diamondCenter.y),
                strokeWidth = diamondStroke * 0.7f
            )
        }
    }
}

/**
 * Head-access panel on the right edge of the shell: trapezoidal recess with
 * diagonal grooves, four oval inspection holes, centre screw and the small
 * triangular marker window at the top.
 */
@Composable
private fun CassetteHeadPanel(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF2B2E34), Color(0xFF17191D), Color(0xFF23262C))
                )
            )
            .border(1.dp, Color(0xFF3F434B), shape)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Fine vertical moulding ribs, denser than on the outer shell.
            val ribStep = 2.dp.toPx()
            var ribX = ribStep
            while (ribX < w) {
                drawLine(
                    color = Color.White.copy(alpha = 0.05f),
                    start = Offset(ribX, 0f),
                    end = Offset(ribX, h),
                    strokeWidth = 0.7.dp.toPx()
                )
                drawLine(
                    color = Color.Black.copy(alpha = 0.16f),
                    start = Offset(ribX + 0.8.dp.toPx(), 0f),
                    end = Offset(ribX + 0.8.dp.toPx(), h),
                    strokeWidth = 0.7.dp.toPx()
                )
                ribX += ribStep
            }

            // Trapezoidal recess: diagonal cut corners on the panel's left side.
            val panel = Path().apply {
                moveTo(w * 0.20f, h * 0.04f)
                lineTo(w * 0.97f, h * 0.04f)
                lineTo(w * 0.97f, h * 0.96f)
                lineTo(w * 0.20f, h * 0.96f)
                lineTo(w * 0.045f, h * 0.81f)
                lineTo(w * 0.045f, h * 0.19f)
                close()
            }
            drawPath(
                path = panel,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF32363E),
                        Color(0xFF1E2025),
                        Color(0xFF282B31)
                    ),
                    startY = 0f,
                    endY = h
                )
            )
            drawPath(
                path = panel,
                color = Color.Black.copy(alpha = 0.65f),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Small marker window at the top: dot over a triangle.
            val windowLeft = w * 0.10f
            val windowTop = h * 0.045f
            val windowWidth = w * 0.58f
            val windowHeight = h * 0.078f
            drawRoundRect(
                color = Color(0xFF0B0C0E),
                topLeft = Offset(windowLeft, windowTop),
                size = Size(windowWidth, windowHeight),
                cornerRadius = CornerRadius(2.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
            val markerCenterX = windowLeft + windowWidth * 0.5f
            drawCircle(
                color = Color(0xFF3A3D42),
                radius = w * 0.055f,
                center = Offset(markerCenterX, windowTop + windowHeight * 0.24f)
            )
            val triangle = Path().apply {
                moveTo(markerCenterX - windowWidth * 0.28f, windowTop + windowHeight * 0.82f)
                lineTo(markerCenterX + windowWidth * 0.28f, windowTop + windowHeight * 0.82f)
                lineTo(markerCenterX, windowTop + windowHeight * 0.42f)
                close()
            }
            drawPath(path = triangle, color = Color(0xFF777C82))

            // Diagonal grooves separating the middle section of the panel.
            fun groove(fromY: Float, toY: Float) {
                drawLine(
                    color = Color.Black.copy(alpha = 0.7f),
                    start = Offset(w * 0.02f, h * fromY),
                    end = Offset(w * 0.98f, h * toY),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.13f),
                    start = Offset(w * 0.02f, h * fromY + 2.dp.toPx()),
                    end = Offset(w * 0.98f, h * toY + 2.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            groove(0.27f, 0.185f)
            groove(0.73f, 0.815f)

            // Four oval inspection holes along the right side of the panel.
            listOf(0.335f, 0.41f, 0.59f, 0.665f).forEach { centerYFraction ->
                val holeCenterX = w * 0.68f
                val holeCenterY = h * centerYFraction
                val radiusX = w * 0.27f
                val radiusY = w * 0.23f
                val holeTopLeft = Offset(holeCenterX - radiusX, holeCenterY - radiusY)
                val holeSize = Size(radiusX * 2f, radiusY * 2f)

                // Lower rim light catching the bevel of the hole.
                drawOval(
                    color = Color.White.copy(alpha = 0.12f),
                    topLeft = Offset(holeTopLeft.x, holeTopLeft.y + 1.2.dp.toPx()),
                    size = holeSize
                )
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF050607),
                            Color(0xFF111318),
                            Color(0xFF2A2D33)
                        ),
                        center = Offset(holeCenterX, holeCenterY),
                        radius = radiusX * 1.5f
                    ),
                    topLeft = holeTopLeft,
                    size = holeSize
                )
                // Deep shadow inside the top of the hole.
                drawOval(
                    color = Color.Black.copy(alpha = 0.55f),
                    topLeft = Offset(
                        holeCenterX - radiusX * 0.68f,
                        holeCenterY - radiusY * 0.78f
                    ),
                    size = Size(radiusX * 1.36f, radiusY * 1.05f)
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.22f),
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = holeTopLeft,
                    size = holeSize,
                    style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Centre screw of the head panel.
            drawCassetteScrewAt(
                center = Offset(w * 0.30f, h * 0.5f),
                radius = w * 0.21f,
                rotation = 35f
            )

            // Dust settled on the panel.
            val rnd = Random(517)
            repeat(70) {
                drawCircle(
                    color = Color(0xFF9AA0A3).copy(alpha = 0.03f + rnd.nextFloat() * 0.05f),
                    radius = 0.4.dp.toPx() + rnd.nextFloat() * 0.7.dp.toPx(),
                    center = Offset(rnd.nextFloat() * w, rnd.nextFloat() * h)
                )
            }
        }
    }
}

@Composable
private fun CassetteTape(progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val corner = 5.dp.toPx()

        // Deep recessed bezel around the clear tape window.
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF565E66), Color(0xFF11161C), Color(0xFF262C33)),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            cornerRadius = CornerRadius(corner)
        )
        drawRoundRect(
            color = Color(0xFF05080B),
            topLeft = Offset(w * 0.04f, h * 0.022f),
            size = Size(w * 0.92f, h * 0.956f),
            cornerRadius = CornerRadius(corner * 0.7f)
        )

        val left = w * 0.10f
        val right = w * 0.89f
        val top = h * 0.055f
        val bottom = h * 0.945f
        val innerWidth = right - left
        val innerHeight = bottom - top

        // Smoky glass behind the tape pack.
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF39454B), Color(0xFF8B9593), Color(0xFF39454B)),
                startY = top,
                endY = bottom
            ),
            topLeft = Offset(left, top),
            size = Size(innerWidth, innerHeight),
            cornerRadius = CornerRadius(2.dp.toPx())
        )

        // Tape packs: most of the tape sits on the lower reel at the start and
        // migrates to the upper one as the track plays (and back on rewind).
        val clampedProgress = progress.coerceIn(0f, 1f)
        val upperPack = 0.42f - 0.26f * clampedProgress
        val lowerPack = 0.16f + 0.26f * clampedProgress

        val upperSpool = Path().apply {
            moveTo(left, top)
            lineTo(right, top)
            lineTo(right, top + innerHeight * upperPack)
            quadraticTo(w * 0.5f, top + innerHeight * (upperPack + 0.12f), left, top + innerHeight * upperPack)
            close()
        }
        drawPath(
            path = upperSpool,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF141210), Color(0xFF4A4038), Color(0xFF27211D)),
                startY = top,
                endY = top + innerHeight * (upperPack + 0.12f)
            )
        )

        val lowerSpool = Path().apply {
            moveTo(left, bottom - innerHeight * lowerPack)
            quadraticTo(w * 0.5f, bottom - innerHeight * (lowerPack + 0.12f), right, bottom - innerHeight * lowerPack)
            lineTo(right, bottom)
            lineTo(left, bottom)
            close()
        }
        drawPath(
            path = lowerSpool,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF27211D), Color(0xFF4A4038), Color(0xFF141210)),
                startY = bottom - innerHeight * (lowerPack + 0.12f),
                endY = bottom
            )
        )

        // Fine winding lines on the wound tape.
        for (index in 0..24) {
            val y = top + innerHeight * (0.03f + index * 0.04f)
            val inUpperPack = y < top + innerHeight * (upperPack + 0.05f)
            val inLowerPack = y > bottom - innerHeight * (lowerPack + 0.05f)
            if (inUpperPack || inLowerPack) {
                drawLine(
                    color = Color(0xFFCBBFAE).copy(alpha = if (index % 3 == 0) 0.13f else 0.05f),
                    start = Offset(left + innerWidth * 0.05f, y),
                    end = Offset(right - innerWidth * 0.05f, y),
                    strokeWidth = 0.7.dp.toPx()
                )
            }
        }

        // The exposed strip of tape between the packs: curved at both edges.
        val exposedTopY = top + innerHeight * upperPack
        val exposedBottomY = bottom - innerHeight * lowerPack
        val exposedTape = Path().apply {
            moveTo(left, exposedTopY)
            quadraticTo(w * 0.5f, top + innerHeight * (upperPack + 0.12f), right, exposedTopY)
            lineTo(right, exposedBottomY)
            quadraticTo(w * 0.5f, bottom - innerHeight * (lowerPack + 0.12f), left, exposedBottomY)
            close()
        }
        drawPath(
            path = exposedTape,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF7E8B8C), Color(0xFFC3CCCA), Color(0xFF8A9595)),
                startY = exposedTopY,
                endY = exposedBottomY
            )
        )
        drawPath(
            path = exposedTape,
            color = Color(0xFF18252B).copy(alpha = 0.45f),
            style = Stroke(width = 1.dp.toPx())
        )

        // Narrow guide rail and tiny tape-position marks on the right.
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF101A20), Color(0xFFA6B0AA), Color(0xFF263239))
            ),
            topLeft = Offset(right - w * 0.085f, top),
            size = Size(w * 0.085f, innerHeight)
        )
        for (index in 0..5) {
            val y = top + innerHeight * (0.08f + index * 0.168f)
            drawLine(
                color = Color(0xFFC8BFA8).copy(alpha = 0.75f),
                start = Offset(right - w * 0.078f, y),
                end = Offset(right - w * 0.014f, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Diagonal sheen of the window glass.
        val sheen = Path().apply {
            moveTo(left + innerWidth * 0.08f, bottom)
            lineTo(left + innerWidth * 0.42f, bottom)
            lineTo(left + innerWidth * 0.78f, top)
            lineTo(left + innerWidth * 0.44f, top)
            close()
        }
        drawPath(path = sheen, color = Color.White.copy(alpha = 0.07f))
        val sheenThin = Path().apply {
            moveTo(left + innerWidth * 0.50f, bottom)
            lineTo(left + innerWidth * 0.60f, bottom)
            lineTo(left + innerWidth * 0.94f, top)
            lineTo(left + innerWidth * 0.84f, top)
            close()
        }
        drawPath(path = sheenThin, color = Color.White.copy(alpha = 0.05f))

        // Beveled inner edge, left highlight and corner screws of the window.
        drawRoundRect(
            color = Color(0xFF050A0F),
            topLeft = Offset(left, top),
            size = Size(innerWidth, innerHeight),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = 1.2.dp.toPx())
        )
        drawLine(
            color = Color.White.copy(alpha = 0.18f),
            start = Offset(left + 1.dp.toPx(), top + 2.dp.toPx()),
            end = Offset(left + 1.dp.toPx(), bottom - 2.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
        listOf(
            Offset(w * 0.055f, h * 0.045f),
            Offset(w * 0.945f, h * 0.045f),
            Offset(w * 0.055f, h * 0.955f),
            Offset(w * 0.945f, h * 0.955f)
        ).forEach { screwCenter ->
            drawCircle(color = Color(0xFF596068), radius = 1.4.dp.toPx(), center = screwCenter)
            drawCircle(color = Color(0xFF14171B), radius = 0.7.dp.toPx(), center = screwCenter)
        }
    }
}

@Composable
private fun CassetteReel(isPlaying: Boolean, modifier: Modifier = Modifier) {
    if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "cassette_reel")
        val rotation by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = LinearEasing),
                repeatMode = AnimationRepeatMode.Restart
            ),
            label = "cassette_reel_rotation"
        )
        ReelDrawing(rotation, modifier)
    } else {
        ReelDrawing(0f, modifier)
    }
}

@Composable
private fun ReelDrawing(rotation: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val minDimension = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val wellRadius = minDimension * 0.38f
        val hubRadius = minDimension * 0.24f

        // Recessed reel well: cast shadow, dark bowl and concentric grooves.
        drawCircle(
            color = Color.Black.copy(alpha = 0.55f),
            radius = wellRadius,
            center = Offset(center.x, center.y + 2.dp.toPx())
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF3A3F46), Color(0xFF17191D), Color(0xFF050607)),
                center = center,
                radius = wellRadius * 1.3f
            ),
            radius = wellRadius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.07f),
            radius = wellRadius * 0.88f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.6f),
            radius = wellRadius * 0.82f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )

        // No tape pack around the hub: on the shell the wound tape is hidden
        // behind the plate at the reels, so the tape is only ever drawn
        // inside the centre window (see CassetteTape above).

        // Milky translucent hub, glossy light falling from the top-left.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFFFFF),
                    Color(0xFFEDEEEA),
                    Color(0xFFC9CCC8),
                    Color(0xFF9FA6A4)
                ),
                center = Offset(center.x - hubRadius * 0.28f, center.y - hubRadius * 0.28f),
                radius = hubRadius * 1.45f
            ),
            radius = hubRadius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.45f),
            radius = hubRadius * 0.95f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.18f),
            radius = hubRadius,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )

        // Six soft moulded teeth inside the hub rim — they read as gentle
        // shadows on the real cassette, and carry the rotation when playing.
        rotate(rotation, center) {
            repeat(6) { index ->
                rotate(index * 60f, center) {
                    drawRoundRect(
                        color = Color(0xFFB4B8B4),
                        topLeft = Offset(center.x - hubRadius * 0.09f, center.y - hubRadius * 0.88f),
                        size = Size(hubRadius * 0.18f, hubRadius * 0.15f),
                        cornerRadius = CornerRadius(hubRadius * 0.035f)
                    )
                    drawRoundRect(
                        color = Color(0xFF83877F).copy(alpha = 0.6f),
                        topLeft = Offset(center.x - hubRadius * 0.09f, center.y - hubRadius * 0.88f),
                        size = Size(hubRadius * 0.18f, hubRadius * 0.15f),
                        cornerRadius = CornerRadius(hubRadius * 0.035f),
                        style = Stroke(width = 0.7.dp.toPx())
                    )
                }
            }
        }

        // Centre drive gear: dark toothed hole in the middle of the hub.
        drawCircle(Color(0xFF2A2C2E), hubRadius * 0.21f, center)
        rotate(rotation, center) {
            repeat(6) { index ->
                rotate(index * 60f, center) {
                    drawRoundRect(
                        color = Color(0xFF2A2C2E),
                        topLeft = Offset(center.x - hubRadius * 0.045f, center.y - hubRadius * 0.26f),
                        size = Size(hubRadius * 0.09f, hubRadius * 0.10f),
                        cornerRadius = CornerRadius(hubRadius * 0.02f)
                    )
                }
            }
        }
        drawCircle(Color(0xFF8E9291), hubRadius * 0.075f, center)
        drawCircle(Color.Black.copy(alpha = 0.35f), hubRadius * 0.035f, center)

        // Fixed specular spot on the hub (light source does not rotate).
        drawCircle(
            color = Color.White.copy(alpha = 0.32f),
            radius = hubRadius * 0.26f,
            center = Offset(center.x - hubRadius * 0.36f, center.y - hubRadius * 0.42f)
        )
    }
}

@Composable
private fun CassetteScrew(rotation: Float) {
    Canvas(Modifier.size(15.dp)) {
        drawCassetteScrewAt(
            center = Offset(size.width / 2f, size.height / 2f),
            radius = size.minDimension / 2f - 1.dp.toPx(),
            rotation = rotation
        )
    }
}

private fun DrawScope.drawCassetteScrewAt(center: Offset, radius: Float, rotation: Float) {
    if (radius <= 0f) return

    drawCircle(
        color = Color.Black.copy(alpha = 0.45f),
        radius = radius * 0.96f,
        center = Offset(center.x, center.y + radius * 0.12f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFD9D9D4),
                Color(0xFF92969B),
                Color(0xFF4C4F54),
                Color(0xFF2B2D30)
            ),
            center = Offset(center.x - radius * 0.35f, center.y - radius * 0.35f),
            radius = radius * 1.8f
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = Color.Black.copy(alpha = 0.55f),
        radius = radius,
        center = center,
        style = Stroke(width = 1.dp.toPx())
    )
    drawArc(
        color = Color.White.copy(alpha = 0.35f),
        startAngle = -150f,
        sweepAngle = 80f,
        useCenter = false,
        topLeft = Offset(center.x - radius * 0.78f, center.y - radius * 0.78f),
        size = Size(radius * 1.56f, radius * 1.56f),
        style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
    )

    // Phillips cross, turned by the screw's own angle, with a hairline of
    // light under it so the recess keeps its depth.
    rotate(rotation, center) {
        val crossRadius = radius * 0.52f
        val crossWidth = maxOf(0.8.dp.toPx(), radius * 0.17f)
        drawLine(
            color = Color(0xFF24262A),
            start = Offset(center.x - crossRadius, center.y),
            end = Offset(center.x + crossRadius, center.y),
            strokeWidth = crossWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFF24262A),
            start = Offset(center.x, center.y - crossRadius),
            end = Offset(center.x, center.y + crossRadius),
            strokeWidth = crossWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.18f),
            start = Offset(center.x - crossRadius, center.y + crossWidth * 0.75f),
            end = Offset(center.x + crossRadius, center.y + crossWidth * 0.75f),
            strokeWidth = crossWidth * 0.35f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.18f),
            start = Offset(center.x + crossWidth * 0.75f, center.y - crossRadius),
            end = Offset(center.x + crossWidth * 0.75f, center.y + crossRadius),
            strokeWidth = crossWidth * 0.35f,
            cap = StrokeCap.Round
        )
    }
    drawCircle(Color(0xFF1E2022), radius * 0.10f, center)
}

/** Molded shell texture drawn under the label, mechanism and side panels. */
private fun DrawScope.drawCassetteShellTexture() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF33363D),
                Color(0xFF212329),
                Color(0xFF15161A),
                Color(0xFF23252B)
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )

    // Fine vertical ribs across the whole shell, alternating light and shadow.
    val ribStep = maxOf(1.5.dp.toPx(), size.width / 110f)
    val ribCount = (size.width / ribStep).toInt()
    for (index in 0..ribCount) {
        val x = index * ribStep
        drawLine(
            color = if (index % 2 == 0) {
                Color.White.copy(alpha = 0.045f)
            } else {
                Color.Black.copy(alpha = 0.13f)
            },
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 0.7.dp.toPx()
        )
    }

    // Recessed inner panel carrying the label and mechanism, with a beveled
    // light edge on the top/left and shadow on the bottom/right.
    val insetX = size.width * 0.045f
    val insetY = size.height * 0.028f
    val panelSize = Size(size.width - insetX * 2f, size.height - insetY * 2f)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF1D1F24), Color(0xFF121317), Color(0xFF191B1F)),
            startY = insetY,
            endY = size.height - insetY
        ),
        topLeft = Offset(insetX, insetY),
        size = panelSize,
        cornerRadius = CornerRadius(8.dp.toPx())
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.14f),
        topLeft = Offset(insetX, insetY),
        size = panelSize,
        cornerRadius = CornerRadius(8.dp.toPx()),
        style = Stroke(width = 1.2.dp.toPx())
    )
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.5f),
        topLeft = Offset(insetX + 1.5.dp.toPx(), insetY + 1.5.dp.toPx()),
        size = Size(panelSize.width - 3.dp.toPx(), panelSize.height - 3.dp.toPx()),
        cornerRadius = CornerRadius(7.dp.toPx()),
        style = Stroke(width = 1.dp.toPx())
    )

    // Hairline scratches and settled dust, seeded so the wear is stable.
    val rnd = Random(421)
    repeat(80) {
        val startX = rnd.nextFloat() * size.width
        val startY = rnd.nextFloat() * size.height
        val length = 3.dp.toPx() + rnd.nextFloat() * 14.dp.toPx()
        val scratchAlpha = 0.03f + rnd.nextFloat() * 0.05f
        drawLine(
            color = if (rnd.nextBoolean()) {
                Color.White.copy(alpha = scratchAlpha)
            } else {
                Color.Black.copy(alpha = scratchAlpha)
            },
            start = Offset(startX, startY),
            end = Offset(startX + length * 0.18f, startY + length),
            strokeWidth = 0.6.dp.toPx()
        )
    }
    repeat(220) {
        val dustAlpha = 0.03f + rnd.nextFloat() * 0.06f
        drawCircle(
            color = if (rnd.nextBoolean()) {
                Color(0xFF9AA0A3).copy(alpha = dustAlpha)
            } else {
                Color.Black.copy(alpha = dustAlpha)
            },
            radius = 0.4.dp.toPx() + rnd.nextFloat() * 0.8.dp.toPx(),
            center = Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height)
        )
    }
}

@Composable
private fun CassetteControlPanel(
    isPlaying: Boolean,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.background(CassettePanel)) {
        val compactPanel = maxHeight < 560.dp
        val volumeHeight = if (compactPanel) 76.dp else 112.dp
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(
                modifier = Modifier.padding(top = if (compactPanel) 10.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                CassetteButton("STOP/EJECT", "■  ▲", false, onQueue)
                CassetteButton("FF", "▶▶", false, onSeekForward)
                CassetteButton("REW", "◀◀", false, onSeekBack)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CassetteButton("PREVIOUS", "◀|", false, onPrevious, Modifier.weight(1f), compact = true)
                    CassetteButton("NEXT", "|▶", false, onNext, Modifier.weight(1f), compact = true)
                }
                CassetteButton("PLAY", if (isPlaying) "Ⅱ" else "▶", true, onPlayPause)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CassetteButton(
                        "SHUFFLE", "", isShuffle, onShuffle,
                        Modifier.weight(1f), compact = true, icon = Icons.Default.Shuffle
                    )
                    CassetteButton(
                        "REPEAT", "", repeatMode != RepeatMode.OFF, onRepeat,
                        Modifier.weight(1f), compact = true,
                        icon = if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("VOLUME", color = CassetteBody, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.height(5.dp))
                Column(
                    Modifier.width(32.dp).height(volumeHeight).clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF343541)).border(2.dp, Color(0xFF9998A4), RoundedCornerShape(8.dp))
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    (3..10).forEach { Text("$it", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
                }
            }
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(CassetteOrange)
                    .border(4.dp, Color(0xFFB9B7C0), CircleShape)
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center
            ) {
                Text("●", color = Color(0xFFDA8210), fontSize = 18.sp)
            }
            Text("TALK", color = CassetteBody, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun CassetteButton(
    label: String,
    symbol: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    icon: ImageVector? = null
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            color = CassetteBody,
            fontSize = if (compact) 7.sp else 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = if (compact) 0.sp else 1.sp,
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        val buttonShape = RoundedCornerShape(10.dp)
        val buttonBrush = if (highlighted) {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFE09A),
                    0.18f to Color(0xFFFFC85A),
                    0.66f to Color(0xFFFFB12E),
                    0.68f to Color(0xFFEF8D12),
                    1.0f to Color(0xFFE77D08)
                )
            )
        } else {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFFFFF),
                    0.62f to Color(0xFFF9F9FD),
                    0.66f to Color(0xFFD8D8E0),
                    1.0f to Color(0xFFBFC0CA)
                )
            )
        }
        Box(
            Modifier.fillMaxWidth().height(if (compact) 38.dp else 44.dp)
                .shadow(5.dp, buttonShape, clip = false)
                .clip(buttonShape)
                .background(buttonBrush)
                .border(3.dp, CassetteInk, buttonShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (highlighted) Color(0xFF8C3D00) else CassetteInk,
                    modifier = Modifier.size(21.dp)
                )
            } else {
                Text(
                    symbol,
                    color = if (highlighted) Color(0xFF8C3D00) else CassetteInk,
                    fontSize = if (highlighted) 24.sp else 18.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

private fun cassetteTime(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0L) / 1000L)
    val minutes = seconds / 60L
    return "%02d:%02d".format(minutes, seconds % 60L)
}
