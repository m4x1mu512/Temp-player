package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Track
import kotlinx.coroutines.flow.StateFlow

private val CassetteBody = Color(0xFF30313D)
private val CassettePanel = Color(0xFFE4E3F0)
private val CassetteOrange = Color(0xFFFFA51F)
private val CassetteInk = Color(0xFF171821)
private val CassetteWhite = Color(0xFFF7F5F0)

@Composable
internal fun CassetteExpandedPlayer(
    track: Track,
    isPlaying: Boolean,
    duration: Long,
    positionFlow: StateFlow<Long>,
    onCollapse: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                        isPlaying, onPlayPause, onPrevious, onNext, onSeekBack,
                        onSeekForward, onCollapse, Modifier.width(132.dp).fillMaxHeight()
                    )
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    CassetteMainDeck(
                        track, isPlaying, timeText, totalText, current, total,
                        onSeek, onCollapse, Modifier.weight(1f).fillMaxHeight()
                    )
                    CassetteControlPanel(
                        isPlaying, onPlayPause, onPrevious, onNext, onSeekBack,
                        onSeekForward, onCollapse, Modifier.width(112.dp).fillMaxHeight()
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
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "FOLDMAN",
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
                    Modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp),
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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = cassetteMaxHeight)
                    .aspectRatio(33f / 52f)
            )

            Column(
                Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$timeText / $totalText", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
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
                    value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                    onValueChange = { onSeek(it.toLong()) },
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

@Composable
private fun CassetteWindow(track: Track, isPlaying: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF171923))
            .border(3.dp, Color(0xFF11131D), RoundedCornerShape(22.dp))
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(15.dp))
                .background(Color(0xFFF0EFF0))
                .border(1.dp, Color(0xFFD4D2D6), RoundedCornerShape(15.dp))
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The handwritten cassette label runs vertically along the left edge.
            BoxWithConstraints(
                Modifier.weight(0.82f).fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                val cassetteLabel = "${track.artist} — ${track.title}"
                val labelFontSize = (
                    maxHeight.value * 0.86f /
                        (cassetteLabel.length.coerceAtLeast(1) * 0.52f)
                    ).coerceIn(5.5f, 12f).sp
                Text(
                    text = cassetteLabel,
                    color = Color(0xFF17171B),
                    fontSize = labelFontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(maxHeight).graphicsLayer { rotationZ = 270f }
                )
                Text(
                    "A",
                    color = Color(0xFF17171B),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            // Transparent cassette window with two reels and the exposed magnetic tape.
            Column(
                Modifier.weight(1.7f).fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFFD0CDD2))
                    .border(1.5.dp, Color(0xFF77747D), RoundedCornerShape(7.dp))
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                CassetteReel(isPlaying, Modifier.fillMaxWidth().weight(0.36f))
                CassetteTape(Modifier.fillMaxWidth().weight(0.28f))
                CassetteReel(isPlaying, Modifier.fillMaxWidth().weight(0.36f))
            }

            // Small inspection holes and the square tape-protection window on the right.
            Column(
                Modifier.weight(0.72f).fillMaxHeight().padding(start = 9.dp, top = 18.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                repeat(2) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF15151A)))
                }
                Box(
                    Modifier.size(25.dp).clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF24232A))
                        .border(2.dp, Color(0xFFB7B4BC), RoundedCornerShape(2.dp))
                )
                repeat(2) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF15151A)))
                }
            }
        }

        // Four recessed metal screws in the cassette shell.
        Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CassetteScrew()
                CassetteScrew()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CassetteScrew()
                CassetteScrew()
            }
        }
    }
}

@Composable
private fun CassetteTape(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val tapeBrush = Brush.verticalGradient(
            colors = listOf(Color(0xFF211D20), Color(0xFF40383A), Color(0xFF211D20))
        )
        drawRect(tapeBrush)
        val curvedTop = Path().apply {
            moveTo(0f, size.height * 0.28f)
            quadraticTo(size.width * 0.5f, -size.height * 0.08f, size.width, size.height * 0.28f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(curvedTop, tapeBrush)
        // Fine white tape-length marks printed along the left side.
        val tickCount = 11
        for (index in 0 until tickCount) {
            val y = size.height * (0.32f + index * 0.062f)
            val tickWidth = if (index % 5 == 0) size.width * 0.25f else size.width * 0.13f
            drawLine(
                color = Color(0xFFE9E6E7),
                start = androidx.compose.ui.geometry.Offset(size.width * 0.035f, y),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.035f + tickWidth, y),
                strokeWidth = if (index % 5 == 0) 2.dp.toPx() else 1.4.dp.toPx()
            )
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
                repeatMode = RepeatMode.Restart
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
    Canvas(modifier = modifier.aspectRatio(1f)) {
        val radius = size.minDimension * 0.43f
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        drawCircle(Color(0xFFF8F7F2), radius, center)
        drawCircle(Color(0xFF8F8D97), radius, center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        drawCircle(Color(0xFF17161C), radius * 0.34f, center)
        rotate(rotation, center) {
            repeat(6) { index ->
                rotate(index * 60f, center) {
                    drawRoundRect(
                        color = Color(0xFF17161C),
                        topLeft = androidx.compose.ui.geometry.Offset(center.x - radius * 0.13f, center.y - radius * 0.53f),
                        size = androidx.compose.ui.geometry.Size(radius * 0.26f, radius * 0.25f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius * 0.035f)
                    )
                }
            }
        }
        drawCircle(Color(0xFFAAA7B0), radius * 0.09f, center)
    }
}

@Composable
private fun CassetteScrew() {
    Canvas(Modifier.size(9.dp)) {
        drawCircle(Color(0xFF888791))
        drawLine(Color(0xFF44434B), androidx.compose.ui.geometry.Offset(size.width * .25f, size.height * .25f), androidx.compose.ui.geometry.Offset(size.width * .75f, size.height * .75f), 1.2.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
private fun CassetteControlPanel(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onCollapse: () -> Unit,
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
                CassetteButton("STOP/EJECT", "■  ▲", false, onCollapse)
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
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("PHONES", color = CassetteBody, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.height(5.dp))
                Box(Modifier.size(16.dp).clip(CircleShape).background(CassetteBody).border(3.dp, Color(0xFFAAA9B4), CircleShape))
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
    compact: Boolean = false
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
            Text(
                symbol,
                color = if (highlighted) Color(0xFF8C3D00) else CassetteInk,
                fontSize = if (highlighted) 24.sp else 18.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

private fun cassetteTime(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0L) / 1000L)
    val minutes = seconds / 60L
    return "%02d:%02d".format(minutes, seconds % 60L)
}
