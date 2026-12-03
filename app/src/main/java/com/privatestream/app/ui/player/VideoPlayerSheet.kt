package com.privatestream.app.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import com.privatestream.app.R
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.playback.PlaybackConnection
import com.privatestream.app.playback.PlaybackPosition
import com.privatestream.app.ui.components.AsyncThumbnail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Height of the docked mini-player bar. AppRoot reserves this much space under the feeds. */
val MiniPlayerHeight = 64.dp
private val MiniVideoWidth = 114.dp // 16:9 at MiniPlayerHeight

private fun lerpInt(a: Int, b: Int, fraction: Float): Int = (a + (b - a) * fraction).roundToInt()

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Draggable player: [expansion] 1f = full-screen sheet, 0f = mini-player docked directly above
 * the bottom navigation bar. One continuous value drives everything (sheet position/height,
 * video size, fading of details vs mini controls), so dragging, fling-settling and the
 * open/close animations are all the same code path. Per-frame values are read in layout /
 * graphicsLayer lambdas, so dragging doesn't recompose the screen.
 *
 * Fullscreen: when the sheet is expanded and the window is landscape (the fullscreen button
 * requests SCREEN_ORIENTATION_SENSOR_LANDSCAPE), the video fills the screen and system bars hide.
 */
@Composable
fun VideoPlayerSheet(
    expansion: Animatable<Float, AnimationVector1D>,
    bottomBarHeightPx: Int,
    state: PlayerUiState,
    playback: PlaybackConnection,
    onClose: () -> Unit,
    onOpenRelated: (VideoItem) -> Unit,
    onToggleSubscribe: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snapshot by playback.snapshot.collectAsStateWithLifecycle()
    val controller by playback.controller.collectAsStateWithLifecycle()
    val activity = LocalContext.current.findActivity()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val miniH = with(density) { MiniPlayerHeight.roundToPx() }
        val miniVideoW = with(density) { MiniVideoWidth.roundToPx() }
        val statusTop = WindowInsets.statusBars.getTop(density)

        // Sheet top edge travels from collapsedTop (mini bar above the nav bar) to 0.
        val collapsedTop = (maxH - bottomBarHeightPx - miniH).coerceAtLeast(0)
        val dragRange = collapsedTop.toFloat().coerceAtLeast(1f)

        val expandedNow by remember { derivedStateOf { expansion.value > 0.5f } }
        val showMini by remember { derivedStateOf { expansion.value < 0.35f } }
        val showFullUi by remember { derivedStateOf { expansion.value > 0.95f } }
        val fullscreen = maxW > maxH && expandedNow

        val settle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        val expand: () -> Unit = { scope.launch { expansion.animateTo(1f, settle) } }
        val collapse: () -> Unit = { scope.launch { expansion.animateTo(0f, settle) } }

        // ---------- fullscreen / orientation / system bars ----------
        val onToggleFullscreen: () -> Unit = {
            val act = activity
            if (act != null) {
                if (fullscreen) {
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    scope.launch {
                        delay(1_500) // let the rotation finish, then hand control back to the sensor
                        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                } else {
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }
        }
        DisposableEffect(fullscreen) {
            val window = activity?.window
            val controllerCompat = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
            if (controllerCompat != null) {
                if (fullscreen) {
                    controllerCompat.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controllerCompat.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controllerCompat.show(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose { controllerCompat?.show(WindowInsetsCompat.Type.systemBars()) }
        }
        DisposableEffect(Unit) {
            onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }

        BackHandler(enabled = expandedNow) {
            if (fullscreen) onToggleFullscreen() else collapse()
        }

        // ---------- drag: swipe down to dock, swipe up to expand ----------
        val dragState = rememberDraggableState { delta ->
            scope.launch {
                expansion.snapTo((expansion.value - delta / dragRange).coerceIn(0f, 1f))
            }
        }
        val onDragStopped: suspend CoroutineScope.(Float) -> Unit = { velocity ->
            val target = when {
                velocity > 900f -> 0f       // fling down
                velocity < -900f -> 1f      // fling up
                expansion.value > 0.5f -> 1f
                else -> 0f
            }
            expansion.animateTo(target, settle, initialVelocity = -velocity / dragRange)
        }
        val noRipple = remember { MutableInteractionSource() }

        // ---------- sheet container: height and Y follow `expansion` ----------
        Box(
            modifier = Modifier.layout { measurable, c ->
                val e = expansion.value
                val h = lerpInt(miniH, maxH, e)
                val y = lerpInt(collapsedTop, 0, e)
                val placeable = measurable.measure(Constraints.fixed(c.maxWidth, h))
                layout(c.maxWidth, c.maxHeight) { placeable.place(0, y) }
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clipToBounds()
            ) {
                // ---- expanded details (fade in; clipped away while collapsed) ----
                Box(
                    modifier = Modifier
                        .layout { measurable, c ->
                            val e = expansion.value
                            val videoH = (c.maxWidth * 9f / 16f).roundToInt()
                            val contentH = (maxH - statusTop - videoH).coerceAtLeast(0)
                            val videoBottom = (statusTop * e).roundToInt() + lerpInt(miniH, videoH, e)
                            val placeable = measurable.measure(Constraints.fixed(c.maxWidth, contentH))
                            layout(c.maxWidth, videoBottom + contentH) { placeable.place(0, videoBottom) }
                        }
                        .graphicsLayer { alpha = ((expansion.value - 0.5f) * 2f).coerceIn(0f, 1f) }
                ) {
                    if (!fullscreen) {
                        PlayerDetails(
                            state = state,
                            onToggleSubscribe = onToggleSubscribe,
                            onToggleWatchLater = onToggleWatchLater,
                            onToggleFavorite = onToggleFavorite,
                            onOpenRelated = onOpenRelated,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // ---- video: morphs between the 114x64 mini thumbnail and the full 16:9 player ----
                Box(
                    modifier = Modifier
                        .layout { measurable, c ->
                            val e = expansion.value
                            val w: Int
                            val h: Int
                            val y: Int
                            if (fullscreen) {
                                w = c.maxWidth; h = c.maxHeight; y = 0
                            } else {
                                w = lerpInt(miniVideoW, c.maxWidth, e)
                                h = lerpInt(miniH, (c.maxWidth * 9f / 16f).roundToInt(), e)
                                y = (statusTop * e).roundToInt()
                            }
                            val placeable = measurable.measure(Constraints.fixed(w, h))
                            layout(c.maxWidth, h + y) { placeable.place(0, y) }
                        }
                        .background(Color.Black)
                        .draggable(
                            state = dragState,
                            orientation = Orientation.Vertical,
                            enabled = !fullscreen,
                            onDragStopped = onDragStopped
                        )
                        .clickable(
                            interactionSource = noRipple,
                            indication = null,
                            enabled = !expandedNow
                        ) { expand() }
                ) {
                    // Thumbnail shows until the first video frame renders (PlayerView shutter is transparent).
                    AsyncThumbnail(
                        url = state.video?.thumbnailUrl ?: state.details?.thumbnailUrl,
                        modifier = Modifier.fillMaxSize()
                    )
                    AndroidView(
                        factory = { ctx ->
                            LayoutInflater.from(ctx).inflate(R.layout.player_view_texture, null, false) as PlayerView
                        },
                        update = { it.player = controller },
                        onRelease = { it.player = null },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (showFullUi) {
                        PlayerControlsOverlay(
                            snapshot = snapshot,
                            playback = playback,
                            isLoading = state.isLoading,
                            error = state.error ?: snapshot.error,
                            isFullscreen = fullscreen,
                            onToggleFullscreen = onToggleFullscreen,
                            onRetry = onRetry,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // ---- mini-player controls: title, play/pause, close ----
                if (showMini) {
                    Row(
                        modifier = Modifier
                            .layout { measurable, c ->
                                val width = (c.maxWidth - miniVideoW).coerceAtLeast(0)
                                val placeable = measurable.measure(Constraints.fixed(width, miniH))
                                layout(c.maxWidth, miniH) { placeable.place(miniVideoW, 0) }
                            }
                            .graphicsLayer { alpha = (1f - expansion.value / 0.35f).coerceIn(0f, 1f) }
                            .draggable(
                                state = dragState,
                                orientation = Orientation.Vertical,
                                onDragStopped = onDragStopped
                            )
                            .clickable(interactionSource = noRipple, indication = null) { expand() }
                            .padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = snapshot.title ?: state.video?.title.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = snapshot.channelName ?: state.video?.channelName.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { playback.togglePlayPause() }) {
                            Icon(
                                if (snapshot.playWhenReady && !snapshot.isEnded) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play / pause"
                            )
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Default.Close, contentDescription = "Close player")
                        }
                    }

                    MiniProgress(playback, Modifier.align(Alignment.BottomStart))
                }
            }
        }
    }
}

/** Thin progress line along the bottom edge of the docked mini-player. */
@Composable
private fun MiniProgress(playback: PlaybackConnection, modifier: Modifier = Modifier) {
    val position by playback.positionFlow(1_000L)
        .collectAsStateWithLifecycle(initialValue = PlaybackPosition(0L, 0L, 0L))
    val fraction = if (position.durationMs > 0) {
        (position.positionMs.toFloat() / position.durationMs).coerceIn(0f, 1f)
    } else 0f
    LinearProgressIndicator(
        progress = { fraction },
        modifier = modifier.fillMaxWidth().height(2.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = Color.Transparent
    )
}
