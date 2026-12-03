package com.privatestream.app.playback

import android.os.Bundle
import com.privatestream.app.domain.model.StreamDetails

/** One selectable resolution. [isMuxed] = the URL already contains audio. */
data class QualityVariant(
    val height: Int,
    val label: String,
    val url: String,
    val isMuxed: Boolean
)

/**
 * Everything the service needs to (re)build a media source, including every quality variant so
 * it can switch resolution without asking the UI or re-extracting.
 */
data class PlaybackRequest(
    /** Canonical watch URL; used as MediaItem id and watch-history key. */
    val videoUrl: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val audioUrl: String?,
    val hlsUrl: String?,
    val variants: List<QualityVariant>,
    val selectedHeight: Int,
    val startPositionMs: Long,
    val playWhenReady: Boolean,
    val isLive: Boolean
) {
    fun variantFor(height: Int): QualityVariant? = variants.firstOrNull { it.height == height }

    fun toBundle(): Bundle = Bundle().apply {
        putString(K_VIDEO_URL, videoUrl)
        putString(K_TITLE, title)
        putString(K_CHANNEL, channelName)
        putString(K_THUMB, thumbnailUrl)
        putLong(K_DURATION, durationMs)
        putString(K_AUDIO, audioUrl)
        putString(K_HLS, hlsUrl)
        putIntArray(K_V_HEIGHTS, variants.map { it.height }.toIntArray())
        putStringArray(K_V_LABELS, variants.map { it.label }.toTypedArray())
        putStringArray(K_V_URLS, variants.map { it.url }.toTypedArray())
        putBooleanArray(K_V_MUXED, variants.map { it.isMuxed }.toBooleanArray())
        putInt(K_SELECTED, selectedHeight)
        putLong(K_START, startPositionMs)
        putBoolean(K_PLAY, playWhenReady)
        putBoolean(K_LIVE, isLive)
    }

    companion object {
        private const val K_VIDEO_URL = "videoUrl"
        private const val K_TITLE = "title"
        private const val K_CHANNEL = "channel"
        private const val K_THUMB = "thumb"
        private const val K_DURATION = "duration"
        private const val K_AUDIO = "audio"
        private const val K_HLS = "hls"
        private const val K_V_HEIGHTS = "vHeights"
        private const val K_V_LABELS = "vLabels"
        private const val K_V_URLS = "vUrls"
        private const val K_V_MUXED = "vMuxed"
        private const val K_SELECTED = "selected"
        private const val K_START = "start"
        private const val K_PLAY = "play"
        private const val K_LIVE = "live"

        fun fromBundle(b: Bundle): PlaybackRequest? {
            val videoUrl = b.getString(K_VIDEO_URL) ?: return null
            val heights = b.getIntArray(K_V_HEIGHTS) ?: IntArray(0)
            val labels = b.getStringArray(K_V_LABELS) ?: emptyArray<String>()
            val urls = b.getStringArray(K_V_URLS) ?: emptyArray<String>()
            val muxed = b.getBooleanArray(K_V_MUXED) ?: BooleanArray(0)
            if (heights.size != labels.size || heights.size != urls.size || heights.size != muxed.size) {
                return null
            }
            val variants = heights.indices.map {
                QualityVariant(heights[it], labels[it], urls[it], muxed[it])
            }
            return PlaybackRequest(
                videoUrl = videoUrl,
                title = b.getString(K_TITLE).orEmpty(),
                channelName = b.getString(K_CHANNEL).orEmpty(),
                thumbnailUrl = b.getString(K_THUMB),
                durationMs = b.getLong(K_DURATION),
                audioUrl = b.getString(K_AUDIO),
                hlsUrl = b.getString(K_HLS),
                variants = variants,
                selectedHeight = b.getInt(K_SELECTED),
                startPositionMs = b.getLong(K_START),
                playWhenReady = b.getBoolean(K_PLAY, true),
                isLive = b.getBoolean(K_LIVE)
            ).takeIf { it.variants.isNotEmpty() || it.hlsUrl != null }
        }

        /**
         * Builds a request from extracted details. Adaptive (video-only + audio) variants are
         * preferred; muxed streams are used only when no adaptive pair exists. Live streams, or
         * videos with nothing else, use the HLS manifest. Returns null if nothing is playable.
         *
         * [preferredHeight]: the highest variant <= it is chosen (else the lowest available).
         */
        fun from(
            details: StreamDetails,
            preferredHeight: Int,
            startPositionMs: Long,
            playWhenReady: Boolean
        ): PlaybackRequest? {
            val adaptive = details.audio != null && details.videoOptions.isNotEmpty()
            val variants = (if (adaptive) details.videoOptions else details.muxedOptions)
                .map { QualityVariant(it.height, it.label, it.url, isMuxed = !it.isVideoOnly) }
                .distinctBy { it.height }
                .sortedBy { it.height }

            val useHls = details.hlsUrl != null && (details.isLive || variants.isEmpty())
            if (variants.isEmpty() && !useHls) return null

            val finalVariants = if (useHls) emptyList() else variants
            val heights = finalVariants.map { it.height }
            val selected = heights.filter { it <= preferredHeight }.maxOrNull()
                ?: heights.minOrNull() ?: 0

            return PlaybackRequest(
                videoUrl = details.url,
                title = details.title,
                channelName = details.channelName,
                thumbnailUrl = details.thumbnailUrl,
                durationMs = details.durationSeconds * 1000L,
                audioUrl = details.audio?.url,
                hlsUrl = if (useHls) details.hlsUrl else null,
                variants = finalVariants,
                selectedHeight = selected,
                startPositionMs = if (details.isLive) 0L else startPositionMs,
                playWhenReady = playWhenReady,
                isLive = details.isLive
            )
        }
    }
}

/** Published by the service as MediaSession extras so every controller sees the same state. */
internal object PlaybackExtras {
    private const val K_URL = "x_videoUrl"
    private const val K_SELECTED = "x_selected"
    private const val K_HEIGHTS = "x_heights"
    private const val K_LABELS = "x_labels"

    fun build(request: PlaybackRequest, selectedHeight: Int): Bundle = Bundle().apply {
        putString(K_URL, request.videoUrl)
        putInt(K_SELECTED, selectedHeight)
        putIntArray(K_HEIGHTS, request.variants.map { it.height }.toIntArray())
        putStringArray(K_LABELS, request.variants.map { it.label }.toTypedArray())
    }

    fun parse(extras: Bundle): QualityState? {
        val heights = extras.getIntArray(K_HEIGHTS) ?: return null
        val labels = extras.getStringArray(K_LABELS) ?: return null
        if (heights.size != labels.size) return null
        return QualityState(
            options = heights.indices.map { QualityOption(heights[it], labels[it]) },
            selectedHeight = extras.getInt(K_SELECTED, 0)
        )
    }
}
