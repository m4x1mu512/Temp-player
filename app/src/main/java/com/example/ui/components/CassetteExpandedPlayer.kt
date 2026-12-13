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
import androidx.compose.foundation.layout.requiredWidth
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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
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
            .background(Color(0xFF080F15))
            .border(3.dp, Color(0xFF050A0F), RoundedCornerShape(22.dp))
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        // Molded shell texture: fine ribs, raised perimeter and beveled shoulders.
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(15.dp))) {
            val ribStep = 3.dp.toPx()
            for (index in 0..(size.width / ribStep).toInt()) {
                val x = index * ribStep
                drawLine(
                    color = if (index % 2 == 0) Color(0xFF46545A).copy(alpha = 0.42f)
                    else Color(0xFF02070B).copy(alpha = 0.72f),
                    start = androidx.compose.ui.geometry.Offset(x, 0f),
                    end = androidx.compose.ui.geometry.Offset(x, size.height),
                    strokeWidth = 1.dp.toPx()
                )
            }
            // Raised horizontal ribs at the top and bottom edges, as on a molded cassette shell.
            for (index in 0..8) {
                val yTop = 3.dp.toPx() + index * 2.dp.toPx()
                val yBottom = size.height - 3.dp.toPx() - index * 2.dp.toPx()
                drawLine(
                    color = Color(0xFF819097).copy(alpha = 0.22f),
                    start = androidx.compose.ui.geometry.Offset(2.dp.toPx(), yTop),
                    end = androidx.compose.ui.geometry.Offset(size.width - 2.dp.toPx(), yTop),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = Color(0xFF02070B).copy(alpha = 0.5f),
                    start = androidx.compose.ui.geometry.Offset(2.dp.toPx(), yBottom),
                    end = androidx.compose.ui.geometry.Offset(size.width - 2.dp.toPx(), yBottom),
                    strokeWidth = 1.dp.toPx()
                )
            }
            drawRoundRect(
                color = Color(0xFF7C8A90).copy(alpha = 0.48f),
                topLeft = androidx.compose.ui.geometry.Offset(1.dp.toPx(), 1.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFF02070B).copy(alpha = 0.8f),
                topLeft = androidx.compose.ui.geometry.Offset(4.dp.toPx(), 4.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(size.width - 8.dp.toPx(), size.height - 8.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(11.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )
        }

        Row(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(15.dp))
                .background(Color(0xFF10212B))
                .border(1.dp, Color(0xFF52616A), RoundedCornerShape(15.dp))
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Cream paper label with the characteristic red edge stripes.
            BoxWithConstraints(
                Modifier.weight(0.82f).fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFF0EBDD))
                    .border(1.dp, Color(0xFFB7B5AA), RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(4.dp).background(Color(0xFFE52C20)))
                Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(4.dp).background(Color(0xFFE52C20)))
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
                Text(
                    "A",
                    color = Color(0xFF17191A),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer { rotationZ = 270f }
                )
            }

            // Dark central cassette mechanism, with recessed reel wells and a glass tape window.
            Column(
                Modifier.weight(1.7f).fillMaxHeight()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF07131B))
                    .border(1.5.dp, Color(0xFF53616A), RoundedCornerShape(5.dp))
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                CassetteReel(isPlaying, Modifier.fillMaxWidth().weight(0.37f))
                CassetteTape(
                    Modifier.weight(0.26f)
                        .fillMaxWidth(0.58f)
                        .aspectRatio(13f / 26f)
                        // Stretch only the window vertically; reel layout and horizontal size stay fixed.
                        .graphicsLayer { scaleY = 1.25f }
                        .align(Alignment.CenterHorizontally)
                )
                CassetteReel(isPlaying, Modifier.fillMaxWidth().weight(0.37f))
            }

            // Branding stays at the top; the inspection-hole group is centered vertically.
            Box(
                Modifier.weight(0.72f).fillMaxHeight()
                    .padding(start = 5.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Column(
                    Modifier.align(Alignment.TopCenter),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("TDK", color = Color(0xFFE1E7E8), fontSize = 11.sp, fontWeight = FontWeight.Black)
                    Text(
                        "NORMAL BIAS 120µs • EQ A90",
                        color = Color(0xFFD8E0E2),
                        fontSize = 5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { rotationZ = 270f }
                    )
                }
                Column(
                    Modifier.align(Alignment.Center),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    repeat(2) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF03080C))
                            .border(1.dp, Color(0xFF52616A), CircleShape))
                    }
                    Box(
                        Modifier.size(24.dp).clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF070D12))
                            .border(2.dp, Color(0xFF77828A), RoundedCornerShape(2.dp))
                    )
                    repeat(2) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF03080C))
                            .border(1.dp, Color(0xFF52616A), CircleShape))
                    }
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
        val w = size.width
        val h = size.height
        val outerRadius = 4.dp.toPx()
        val frameBrush = Brush.linearGradient(
            colors = listOf(Color(0xFF657078), Color(0xFF111C23), Color(0xFF02090F)),
            start = androidx.compose.ui.geometry.Offset.Zero,
            end = androidx.compose.ui.geometry.Offset(w, h)
        )
        // Deep recessed bezel around the clear tape window.
        drawRoundRect(
            brush = frameBrush,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(outerRadius)
        )
        drawRoundRect(
            color = Color(0xFF050A0F),
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.045f, h * 0.025f),
            size = androidx.compose.ui.geometry.Size(w * 0.91f, h * 0.95f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(outerRadius * 0.65f)
        )

        val left = w * 0.105f
        val right = w * 0.895f
        val top = h * 0.055f
        val bottom = h * 0.945f
        val innerWidth = right - left
        val innerHeight = bottom - top

        // Slightly smoky transparent glass, brighter toward the center.
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF26343A), Color(0xFF819094), Color(0xFF26343A)),
                startY = top,
                endY = bottom
            ),
            topLeft = androidx.compose.ui.geometry.Offset(left, top),
            size = androidx.compose.ui.geometry.Size(innerWidth, innerHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
        )

        // Tape wound on the upper and lower hubs, with curved exposed edges.
        val upperSpool = Path().apply {
            moveTo(left, top)
            lineTo(right, top)
            lineTo(right, top + innerHeight * 0.31f)
            quadraticTo(w * 0.5f, top + innerHeight * 0.43f, left, top + innerHeight * 0.31f)
            close()
        }
        drawPath(
            upperSpool,
            Brush.verticalGradient(
                colors = listOf(Color(0xFF17191A), Color(0xFF514943), Color(0xFF292725)),
                startY = top,
                endY = top + innerHeight * 0.43f
            )
        )
        val lowerSpool = Path().apply {
            moveTo(left, bottom - innerHeight * 0.31f)
            quadraticTo(w * 0.5f, bottom - innerHeight * 0.43f, right, bottom - innerHeight * 0.31f)
            lineTo(right, bottom)
            lineTo(left, bottom)
            close()
        }
        drawPath(
            lowerSpool,
            Brush.verticalGradient(
                colors = listOf(Color(0xFF292725), Color(0xFF514943), Color(0xFF17191A)),
                startY = bottom - innerHeight * 0.43f,
                endY = bottom
            )
        )

        // The loose magnetic tape between the reels: a curved, translucent grey-blue strip.
        val exposedTape = Path().apply {
            moveTo(left, top + innerHeight * 0.32f)
            quadraticTo(w * 0.5f, top + innerHeight * 0.43f, right, top + innerHeight * 0.32f)
            lineTo(right, bottom - innerHeight * 0.32f)
            quadraticTo(w * 0.5f, bottom - innerHeight * 0.43f, left, bottom - innerHeight * 0.32f)
            close()
        }
        drawPath(
            exposedTape,
            Brush.verticalGradient(
                colors = listOf(Color(0xFF66777A), Color(0xFFB2BFC0), Color(0xFF718185)),
                startY = top + innerHeight * 0.3f,
                endY = bottom - innerHeight * 0.3f
            )
        )
        drawPath(
            exposedTape,
            color = Color(0xFF18252B).copy(alpha = 0.55f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
        )

        // Fine horizontal texture on the wound tape and soft reflections on the glass.
        for (index in 0..18) {
            val y = top + innerHeight * (0.04f + index * 0.051f)
            drawLine(
                color = Color(0xFFCBD0CB).copy(alpha = if (index % 3 == 0) 0.13f else 0.055f),
                start = androidx.compose.ui.geometry.Offset(left + innerWidth * 0.06f, y),
                end = androidx.compose.ui.geometry.Offset(right - innerWidth * 0.08f, y),
                strokeWidth = 0.7.dp.toPx()
            )
        }

        // Narrow guide rail and tiny tape-position marks on the right, like the reference.
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF101A20), Color(0xFF9BA4A1), Color(0xFF263239))
            ),
            topLeft = androidx.compose.ui.geometry.Offset(right - w * 0.075f, top),
            size = androidx.compose.ui.geometry.Size(w * 0.075f, innerHeight)
        )
        for (index in 0..5) {
            val y = top + innerHeight * (0.08f + index * 0.168f)
            drawLine(
                color = Color(0xFFB6A88D).copy(alpha = 0.75f),
                start = androidx.compose.ui.geometry.Offset(right - w * 0.07f, y),
                end = androidx.compose.ui.geometry.Offset(right - w * 0.012f, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Beveled inner edge and a narrow highlight along the left side.
        drawRoundRect(
            color = Color(0xFF050A0F),
            topLeft = androidx.compose.ui.geometry.Offset(left, top),
            size = androidx.compose.ui.geometry.Size(innerWidth, innerHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
        )
        drawLine(
            color = Color.White.copy(alpha = 0.18f),
            start = androidx.compose.ui.geometry.Offset(left + 1.dp.toPx(), top + 2.dp.toPx()),
            end = androidx.compose.ui.geometry.Offset(left + 1.dp.toPx(), bottom - 2.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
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
        val radius = size.minDimension * 0.29f
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFD8E0E0), Color(0xFF89979A)),
                center = center,
                radius = radius * 1.15f
            ),
            radius = radius,
            center = center
        )
        drawCircle(Color(0xFF071017), radius * 1.08f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
        drawCircle(Color(0xFF64747A), radius, center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        drawCircle(Color(0xFFB6C0C0), radius * 0.82f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
        drawCircle(Color(0xFF101A20), radius * 0.27f, center)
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
