package com.privatestream.app.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.privatestream.app.data.local.dao.WatchHistoryDao
import com.privatestream.app.domain.model.StreamDetails
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UI-side handle to [PlaybackService]. Everything here must be called from the main thread
 * (ViewModel scopes and Compose already are).
 *
 *  - [controller]  : attach to `PlayerView.player` to draw video.
 *  - [snapshot]    : player chrome state (title, playing, speed, quality options...).
 *  - [positionFlow]: poll for the scrubber.
 */
@Singleton
class PlaybackConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val watchHistoryDao: WatchHistoryDao
) {

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = _controller.asStateFlow()

    private var future: ListenableFuture<MediaController>? = null
    private var videoEnabled = true

    // ------------------------------------------------------------------
    // Connection
    // ------------------------------------------------------------------

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val pending = MediaController.Builder(context, token)
            .setListener(controllerListener)
            .buildAsync()
        future = pending
        pending.addListener(
            {
                try {
                    onConnected(pending.get())
                } catch (e: Exception) {
                    Log.e(TAG, "Could not connect to PlaybackService", e)
                    future = null
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private suspend fun awaitController(): MediaController {
        connect()
        return future!!.await()
    }

    private fun onConnected(c: MediaController) {
        c.addListener(playerListener)
        _controller.value = c
        applyVideoEnabled(c)
        refresh()
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) = refresh()

        override fun onDisconnected(controller: MediaController) {
            _controller.value = null
            future = null
            _snapshot.value = PlaybackSnapshot()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private fun refresh() {
        val c = _controller.value ?: return
        val item = c.currentMediaItem
        val md = c.mediaMetadata
        _snapshot.value = PlaybackSnapshot(
            hasMedia = item != null,
            videoUrl = item?.mediaId?.takeIf { it.isNotEmpty() },
            title = md.title?.toString(),
            channelName = md.artist?.toString(),
            thumbnailUrl = md.artworkUri?.toString(),
            isPlaying = c.isPlaying,
            playWhenReady = c.playWhenReady,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            isEnded = c.playbackState == Player.STATE_ENDED,
            isLive = c.isCurrentMediaItemLive,
            speed = c.playbackParameters.speed,
            quality = PlaybackExtras.parse(c.sessionExtras) ?: QualityState.EMPTY,
            error = c.playerError?.userMessage()
        )
    }

    // ------------------------------------------------------------------
    // Commands
    // ------------------------------------------------------------------

    /**
     * Starts playback of [details]. With [resume] the last saved position is used (unless the
     * video was essentially finished). Returns false if nothing was playable / rejected.
     */
    suspend fun play(
        details: StreamDetails,
        preferredHeight: Int = DEFAULT_HEIGHT,
        resume: Boolean = true
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        val start = if (resume && !details.isLive) resumePositionFor(details.url) else 0L
        val request = PlaybackRequest.from(details, preferredHeight, start, playWhenReady = true)
            ?: return@withContext false

        val c = awaitController()
        val result = c.sendCustomCommand(PlaybackCommands.PLAY_STREAM, request.toBundle()).await()
        result.resultCode == SessionResult.RESULT_SUCCESS
    }

    /** Switches resolution mid-playback; the service keeps the current position. */
    suspend fun setQuality(height: Int): Boolean = withContext(Dispatchers.Main.immediate) {
        val c = _controller.value ?: return@withContext false
        val result = c.sendCustomCommand(
            PlaybackCommands.SET_QUALITY,
            bundleOf(PlaybackCommands.KEY_HEIGHT to height)
        ).await()
        result.resultCode == SessionResult.RESULT_SUCCESS
    }

    fun pause() { _controller.value?.pause() }

    fun resume() { _controller.value?.play() }

    fun togglePlayPause() {
        val c = _controller.value ?: return
        if (c.playWhenReady && c.playbackState != Player.STATE_ENDED) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            c.play()
        }
    }

    fun seekTo(positionMs: Long) { _controller.value?.seekTo(positionMs.coerceAtLeast(0L)) }

    /** Double-tap seek: pass -10_000 / +10_000. */
    fun seekBy(deltaMs: Long) {
        val c = _controller.value ?: return
        val duration = c.duration.takeIf { it != C.TIME_UNSET }
        val target = (c.currentPosition + deltaMs).coerceAtLeast(0L)
        c.seekTo(if (duration != null) target.coerceAtMost(duration) else target)
    }

    fun setSpeed(speed: Float) { _controller.value?.setPlaybackSpeed(speed) }

    /** Mini-player close button: stop and clear, which also removes the notification. */
    fun stop() {
        val c = _controller.value ?: return
        c.stop()
        c.clearMediaItems()
    }

    /**
     * Call with false from Activity.onStop and true from onStart. While the UI isn't visible the
     * video track is disabled, so only audio is downloaded and decoded (saves data and battery).
     */
    fun setVideoEnabled(enabled: Boolean) {
        videoEnabled = enabled
        _controller.value?.let { applyVideoEnabled(it) }
    }

    private fun applyVideoEnabled(c: MediaController) {
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !videoEnabled)
            .build()
    }

    fun positionFlow(intervalMs: Long = 500L): Flow<PlaybackPosition> = flow {
        while (true) {
            _controller.value?.let { c ->
                val duration = c.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                emit(PlaybackPosition(c.currentPosition, duration.coerceAtLeast(0L), c.bufferedPosition))
            }
            delay(intervalMs)
        }
    }

    // ------------------------------------------------------------------

    private suspend fun resumePositionFor(videoUrl: String): Long {
        val entry = watchHistoryDao.getByUrl(videoUrl) ?: return 0L
        val finished = entry.durationMs > 0 && entry.lastPositionMs >= entry.durationMs - 10_000L
        return if (finished || entry.lastPositionMs < 5_000L) 0L else entry.lastPositionMs
    }

    private fun PlaybackException.userMessage(): String = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Network problem. Check your connection."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
            "YouTube rejected the stream. Retrying with fresh links..."
        else -> "Playback error ($errorCodeName)"
    }

    companion object {
        private const val TAG = "PlaybackConnection"
        const val DEFAULT_HEIGHT = 720
    }
}
