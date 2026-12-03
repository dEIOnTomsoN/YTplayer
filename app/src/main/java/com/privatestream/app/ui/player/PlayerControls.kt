package com.privatestream.app.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privatestream.app.playback.PlaybackConnection
import com.privatestream.app.playback.PlaybackPosition
import com.privatestream.app.playback.PlaybackSnapshot
import com.privatestream.app.ui.util.formatMs
import com.privatestream.app.ui.util.speedLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f)

private data class SeekFeedback(
    val forward: Boolean,
    val seconds: Int,
    val id: Long,
    val visible: Boolean
)

/**
 * Gesture + controls layer drawn over the video:
 *  - double-tap left/right half: seek -10s / +10s with a highlighted-half "ripple" and a running
 *    total (-20s, -30s...) for repeated taps
 *  - single tap: toggle the controls (play/pause, scrubber, gear, fullscreen); auto-hides while playing
 *  - gear: quality (360p/720p/1080p) and speed (1x/1.25x/1.5x/2x)
 */
@Composable
fun PlayerControlsOverlay(
    snapshot: PlaybackSnapshot,
    playback: PlaybackConnection,
    isLoading: Boolean,
    error: String?,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<SeekFeedback?>(null) }

    // Auto-hide controls 3s after they appear while playing.
    LaunchedEffect(controlsVisible, snapshot.isPlaying, showSettings) {
        if (controlsVisible && snapshot.isPlaying && !showSettings) {
            delay(3_000)
            controlsVisible = false
        }
    }
    // Fade the seek feedback out 700ms after the last double-tap.
    LaunchedEffect(feedback?.id) {
        val f = feedback
        if (f != null && f.visible) {
            delay(700)
            feedback = f.copy(visible = false)
        }
    }

    val busy = isLoading || snapshot.isBuffering

    Box(
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { controlsVisible = !controlsVisible },
                onDoubleTap = { offset ->
                    val forward = offset.x > size.width / 2f
                    playback.seekBy(if (forward) 10_000L else -10_000L)
                    val current = feedback
                    val seconds =
                        if (current != null && current.visible && current.forward == forward) current.seconds + 10 else 10
                    feedback = SeekFeedback(forward, seconds, System.nanoTime(), visible = true)
                }
            )
        }
    ) {
        // ---- double-tap seek feedback ----
        val f = feedback
        if (f != null) {
            val alpha by animateFloatAsState(
                targetValue = if (f.visible) 1f else 0f,
                animationSpec = tween(if (f.visible) 80 else 250),
                label = "seekFeedbackAlpha"
            )
            if (alpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(if (f.forward) Alignment.CenterEnd else Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(0.4f)
                        .graphicsLayer { this.alpha = alpha }
                        .background(
                            Color.White.copy(alpha = 0.2f),
                            RoundedCornerShape(
                                topStartPercent = if (f.forward) 50 else 0,
                                bottomStartPercent = if (f.forward) 50 else 0,
                                topEndPercent = if (f.forward) 0 else 50,
                                bottomEndPercent = if (f.forward) 0 else 50
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (f.forward) Icons.Default.FastForward else Icons.Default.FastRewind,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                        Text("${f.seconds} seconds", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // ---- controls ----
        AnimatedVisibility(
            visible = controlsVisible && error == null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                IconButton(
                    onClick = { showSettings = true },
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                ) { Icon(Icons.Default.Settings, contentDescription = "Playback settings", tint = Color.White) }

                if (!busy) {
                    IconButton(
                        onClick = { playback.togglePlayPause() },
                        modifier = Modifier.align(Alignment.Center).size(64.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                snapshot.isEnded -> Icons.Default.Replay
                                snapshot.playWhenReady -> Icons.Default.Pause
                                else -> Icons.Default.PlayArrow
                            },
                            contentDescription = "Play / pause",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                ScrubberRow(
                    playback = playback,
                    isLive = snapshot.isLive,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        if (busy && error == null) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = Color.White)
        }

        if (error != null) {
            Column(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(error, color = Color.White, textAlign = TextAlign.Center)
                Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) { Text("Retry") }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(snapshot, playback, onDismiss = { showSettings = false })
    }
}

@Composable
private fun ScrubberRow(
    playback: PlaybackConnection,
    isLive: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val position by playback.positionFlow(250L)
        .collectAsStateWithLifecycle(initialValue = PlaybackPosition(0L, 0L, 0L))
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    val duration = position.durationMs
    val fraction = dragFraction
        ?: if (duration > 0) (position.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shownMs = if (dragFraction != null) (fraction * duration).toLong() else position.positionMs

    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (isLive) "LIVE" else formatMs(shownMs),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium
        )
        Slider(
            value = fraction,
            onValueChange = { dragFraction = it },
            onValueChangeFinished = {
                dragFraction?.let { playback.seekTo((it * duration).toLong()) }
                dragFraction = null
            },
            enabled = duration > 0 && !isLive,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                disabledThumbColor = Color.White.copy(alpha = 0.3f),
                disabledActiveTrackColor = Color.White.copy(alpha = 0.3f)
            ),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
        )
        Text(
            if (isLive) "" else formatMs(duration),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium
        )
        IconButton(onClick = onToggleFullscreen) {
            Icon(
                if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                contentDescription = "Toggle fullscreen",
                tint = Color.White
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(
    snapshot: PlaybackSnapshot,
    playback: PlaybackConnection,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Playback settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Quality", style = MaterialTheme.typography.labelLarge)
                if (snapshot.quality.options.isEmpty()) {
                    Text("Auto", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        snapshot.quality.options.forEach { option ->
                            FilterChip(
                                selected = option.height == snapshot.quality.selectedHeight,
                                onClick = { scope.launch { playback.setQuality(option.height) } },
                                label = { Text(option.label) }
                            )
                        }
                    }
                }
                Text("Speed", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPEEDS.forEach { speed ->
                        FilterChip(
                            selected = snapshot.speed == speed,
                            onClick = { playback.setSpeed(speed) },
                            label = { Text(speedLabel(speed)) }
                        )
                    }
                }
            }
        }
    )
}
