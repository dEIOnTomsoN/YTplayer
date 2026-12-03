package com.privatestream.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.privatestream.app.MainActivity
import com.privatestream.app.core.Result
import com.privatestream.app.data.local.dao.WatchHistoryDao
import com.privatestream.app.data.local.entity.WatchHistoryEntity
import com.privatestream.app.domain.repository.StreamRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * Hosts the singleton ExoPlayer + MediaSession. Because the player lives in a foreground
 * MediaSessionService, audio keeps playing when the app is backgrounded or the screen is
 * locked, with notification / lock-screen controls supplied automatically by Media3.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var watchHistoryDao: WatchHistoryDao
    @Inject lateinit var streamRepository: StreamRepository

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var dataSourceFactory: DataSource.Factory
    private lateinit var progressiveFactory: ProgressiveMediaSource.Factory
    private lateinit var defaultFactory: DefaultMediaSourceFactory

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var progressJob: Job? = null

    private var currentRequest: PlaybackRequest? = null
    private var selectedHeight = 0

    // Expired-URL (403/410) recovery bookkeeping
    private var recoveryAttempts = 0
    private var lastRecoveryAt = 0L

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    override fun onCreate() {
        super.onCreate() // Hilt injects the @Inject fields here

        dataSourceFactory = createStreamDataSourceFactory()
        progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
        defaultFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(defaultFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_NETWORK)  // keep CPU + Wi-Fi alive while screen is off
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()

        player.addListener(playerListener)

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setSessionActivity(openAppIntent())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** Keep playing if the user swipes the app away mid-playback; otherwise shut down. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = mediaSession?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 ||
            p.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        progressJob?.cancel()
        flushProgressBlocking()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        mainScope.cancel()
        ioScope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Session commands
    // ------------------------------------------------------------------

    private inner class SessionCallback : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(PlaybackCommands.PLAY_STREAM)
                .add(PlaybackCommands.SET_QUALITY)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val code = when (customCommand.customAction) {
                PlaybackCommands.ACTION_PLAY_STREAM -> {
                    val request = PlaybackRequest.fromBundle(args)
                    if (request == null) {
                        SessionResult.RESULT_ERROR_BAD_VALUE
                    } else {
                        startRequest(request)
                        SessionResult.RESULT_SUCCESS
                    }
                }
                PlaybackCommands.ACTION_SET_QUALITY -> {
                    val ok = switchQuality(args.getInt(PlaybackCommands.KEY_HEIGHT, -1))
                    if (ok) SessionResult.RESULT_SUCCESS else SessionResult.RESULT_ERROR_BAD_VALUE
                }
                else -> SessionResult.RESULT_ERROR_NOT_SUPPORTED
            }
            return Futures.immediateFuture(SessionResult(code))
        }
    }

    // ------------------------------------------------------------------
    // Loading & quality switching
    // ------------------------------------------------------------------

    private fun startRequest(request: PlaybackRequest) {
        // Re-opening the video that's already loaded (e.g. tapping the mini-player): don't restart.
        val sameVideo = player.currentMediaItem?.mediaId == request.videoUrl &&
            (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
        if (sameVideo) {
            if (currentRequest == null) currentRequest = request
            player.playWhenReady = request.playWhenReady
            return
        }

        saveProgress() // flush the previous video before replacing it
        currentRequest = request
        selectedHeight = request.selectedHeight
        recoveryAttempts = 0

        loadVariant(request, request.selectedHeight, request.startPositionMs, request.playWhenReady)
        publishExtras()
        recordHistoryStart(request)
    }

    /**
     * Resolution switch that keeps the playback position: capture [Player.getCurrentPosition],
     * swap in a new MergingMediaSource for the new video URL (same audio URL), and seek to the
     * captured position as part of setMediaSource. Speed and play/pause state are preserved.
     */
    private fun switchQuality(height: Int): Boolean {
        val request = currentRequest ?: return false
        val variant = request.variantFor(height) ?: return false
        if (height == selectedHeight) return true

        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        selectedHeight = height
        loadVariant(request, height, position, wasPlaying)
        publishExtras()
        return true
    }

    private fun loadVariant(
        request: PlaybackRequest,
        height: Int,
        positionMs: Long,
        playWhenReady: Boolean
    ) {
        val variant = request.variantFor(height)
        val source = buildMediaSource(request, variant) ?: return

        if (request.isLive) {
            player.setMediaSource(source, /* resetPosition = */ true) // jump to live edge
        } else {
            player.setMediaSource(source, positionMs.coerceAtLeast(0L))
        }
        player.playWhenReady = playWhenReady
        player.prepare()
    }

    private fun buildMediaSource(request: PlaybackRequest, variant: QualityVariant?): MediaSource? {
        val metadata = MediaMetadata.Builder()
            .setTitle(request.title)
            .setDisplayTitle(request.title)
            .setArtist(request.channelName)
            .setArtworkUri(request.thumbnailUrl?.let { Uri.parse(it) })
            .build()

        // HLS manifest (live streams, or videos with no progressive streams)
        if (variant == null) {
            val hls = request.hlsUrl ?: return null
            val item = MediaItem.Builder()
                .setUri(hls)
                .setMediaId(request.videoUrl)
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .setMediaMetadata(metadata)
                .build()
            return defaultFactory.createMediaSource(item)
        }

        // The video source carries the metadata: MergingMediaSource reports its first child's
        // MediaItem, which is what the notification and lock screen display.
        val videoItem = MediaItem.Builder()
            .setUri(variant.url)
            .setMediaId(request.videoUrl)
            .setMediaMetadata(metadata)
            .build()
        val video = progressiveFactory.createMediaSource(videoItem)

        val audioUrl = request.audioUrl
        if (variant.isMuxed || audioUrl == null) return video

        val audio = progressiveFactory.createMediaSource(MediaItem.fromUri(audioUrl))
        return MergingMediaSource(video, audio)
    }

    private fun publishExtras() {
        val request = currentRequest ?: return
        mediaSession?.setSessionExtras(PlaybackExtras.build(request, selectedHeight))
    }

    // ------------------------------------------------------------------
    // Player events: progress saving + expired-URL recovery
    // ------------------------------------------------------------------

    private val playerListener = object : Player.Listener {

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startProgressLoop()
            } else {
                progressJob?.cancel()
                saveProgress()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) saveProgress()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Mini-player "close" clears the playlist: forget the request so nothing stale lingers.
            if (timeline.isEmpty) {
                currentRequest = null
                mediaSession?.setSessionExtras(Bundle.EMPTY)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Player error: ${error.errorCodeName}", error)
            recoverFromExpiredUrl(error)
        }
    }

    /**
     * googlevideo URLs expire / get rejected (HTTP 403/410). Re-extract fresh URLs for the same
     * video and resume at the same position and quality. Limited to 2 attempts per minute so a
     * genuinely blocked video can't loop forever.
     */
    private fun recoverFromExpiredUrl(error: PlaybackException) {
        val request = currentRequest ?: return

        val httpCode = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
            ?.responseCode
        if (httpCode != 403 && httpCode != 410) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastRecoveryAt > 60_000L) recoveryAttempts = 0
        if (recoveryAttempts >= 2) return
        recoveryAttempts++
        lastRecoveryAt = now

        val position = player.currentPosition
        val height = selectedHeight

        mainScope.launch {
            when (val result = streamRepository.getStreamDetails(request.videoUrl)) {
                is Result.Success -> {
                    // The user may have moved on to another video while we were extracting.
                    if (currentRequest?.videoUrl != request.videoUrl) return@launch
                    val fresh = PlaybackRequest.from(
                        details = result.data,
                        preferredHeight = height,
                        startPositionMs = position,
                        playWhenReady = true
                    ) ?: return@launch
                    currentRequest = fresh
                    selectedHeight = fresh.selectedHeight
                    loadVariant(fresh, fresh.selectedHeight, position, playWhenReady = true)
                    publishExtras()
                }
                is Result.Failure ->
                    Log.w(TAG, "Re-extraction after HTTP $httpCode failed: ${result.error.message}")
            }
        }
    }

    // ------------------------------------------------------------------
    // Watch history
    // ------------------------------------------------------------------

    private fun recordHistoryStart(request: PlaybackRequest) {
        if (request.isLive) return
        ioScope.launch {
            watchHistoryDao.upsert(
                WatchHistoryEntity(
                    videoUrl = request.videoUrl,
                    title = request.title,
                    thumbnailUrl = request.thumbnailUrl,
                    channelName = request.channelName,
                    lastPositionMs = request.startPositionMs,
                    durationMs = request.durationMs,
                    watchedAt = System.currentTimeMillis()
                )
            )
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = mainScope.launch {
            while (isActive) {
                delay(PROGRESS_INTERVAL_MS)
                saveProgress()
            }
        }
    }

    /** Must be called on the main thread (reads the player). */
    private fun saveProgress() {
        val snapshot = progressSnapshot() ?: return
        ioScope.launch {
            watchHistoryDao.updateProgress(
                videoUrl = snapshot.url,
                positionMs = snapshot.positionMs,
                durationMs = snapshot.durationMs,
                watchedAt = System.currentTimeMillis()
            )
        }
    }

    private fun flushProgressBlocking() {
        val snapshot = progressSnapshot() ?: return
        runBlocking(Dispatchers.IO) {
            watchHistoryDao.updateProgress(
                snapshot.url, snapshot.positionMs, snapshot.durationMs, System.currentTimeMillis()
            )
        }
    }

    private data class ProgressSnapshot(val url: String, val positionMs: Long, val durationMs: Long)

    private fun progressSnapshot(): ProgressSnapshot? {
        val request = currentRequest ?: return null
        if (request.isLive || player.playbackState == Player.STATE_IDLE) return null
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: request.durationMs
        val position = if (player.playbackState == Player.STATE_ENDED) duration else player.currentPosition
        return ProgressSnapshot(request.videoUrl, position, duration)
    }

    // ------------------------------------------------------------------

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private companion object {
        const val TAG = "PlaybackService"
        const val PROGRESS_INTERVAL_MS = 10_000L
    }
}
