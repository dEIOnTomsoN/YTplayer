package com.privatestream.app.domain.model

import org.schabi.newpipe.extractor.Page

/** Counts use -1 when YouTube didn't provide a value. */
data class VideoItem(
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val channelName: String,
    val channelUrl: String?,
    val channelAvatarUrl: String?,
    val viewCount: Long,
    /** Localised relative text from YouTube, e.g. "3 days ago". */
    val uploadedText: String?,
    val isLive: Boolean,
    val isShort: Boolean
)

data class ChannelItem(
    val url: String,
    val name: String,
    val avatarUrl: String?,
    val subscriberCount: Long,
    val description: String?
)

sealed interface SearchResult {
    data class Video(val video: VideoItem) : SearchResult
    data class Channel(val channel: ChannelItem) : SearchResult
}

/** One page of results plus the opaque token for the next page (null = last page). */
data class PagedResult<out T>(val items: List<T>, val nextPage: Page?)

/** Which kiosk actually produced the home feed (YouTube retired its general Trending page). */
data class FeedResult(
    val sourceId: String,
    val sourceName: String,
    val videos: List<VideoItem>
)

data class ChannelFeed(
    val channelUrl: String,
    val name: String,
    val avatarUrl: String?,
    val videos: List<VideoItem>,
    val nextPage: Page?
)

data class AudioStreamOption(
    val url: String,
    val bitrateKbps: Int,
    val mimeType: String?,
    val extension: String?
)

data class VideoStreamOption(
    val url: String,
    val height: Int,
    val fps: Int,
    /** e.g. "720p" or "1080p60". */
    val label: String,
    val mimeType: String?,
    val extension: String?,
    /** true = needs a separate audio stream (merge); false = muxed, plays on its own. */
    val isVideoOnly: Boolean
)

data class StreamDetails(
    val url: String,
    val title: String,
    val description: String,
    val channelName: String,
    val channelUrl: String?,
    val channelAvatarUrl: String?,
    val viewCount: Long,
    val durationSeconds: Long,
    val uploadedText: String?,
    val thumbnailUrl: String?,
    /** Highest-bitrate audio-only stream (original language track preferred). */
    val audio: AudioStreamOption?,
    /** Adaptive video-only streams for the 360p / 720p / 1080p / 1440p / 2160p (4K) tiers, ascending by height. */
    val videoOptions: List<VideoStreamOption>,
    /** Muxed (audio+video) progressive streams: fallback when no adaptive pair is usable. */
    val muxedOptions: List<VideoStreamOption>,
    val hlsUrl: String?,
    val dashManifestUrl: String?,
    val isLive: Boolean,
    val related: List<VideoItem>
)
