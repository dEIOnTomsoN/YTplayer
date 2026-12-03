package com.privatestream.app.data.remote

import androidx.core.text.HtmlCompat
import com.privatestream.app.domain.model.AudioStreamOption
import com.privatestream.app.domain.model.ChannelItem
import com.privatestream.app.domain.model.StreamDetails
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.domain.model.VideoStreamOption
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import kotlin.math.abs

internal val DEFAULT_TARGET_HEIGHTS = listOf(360, 720, 1080, 1440, 2160)

private const val THUMBNAIL_HEIGHT = 360
private const val AVATAR_HEIGHT = 120

// ------------------------------------------------------------------
// Images
// ------------------------------------------------------------------

/** Picks the image whose height is closest to [preferredHeight] (first one if sizes unknown). */
internal fun List<Image>.pick(preferredHeight: Int): String? {
    if (isEmpty()) return null
    val sized = filter { it.height > 0 }
    val chosen = if (sized.isNotEmpty()) {
        sized.minByOrNull { abs(it.height - preferredHeight) }
    } else {
        first()
    }
    return chosen?.url
}

// ------------------------------------------------------------------
// List items
// ------------------------------------------------------------------

internal fun StreamInfoItem.toVideoItem(
    channelNameFallback: String? = null,
    channelUrlFallback: String? = null,
    channelAvatarFallback: String? = null
): VideoItem = VideoItem(
    url = url,
    title = name,
    thumbnailUrl = thumbnails.pick(THUMBNAIL_HEIGHT),
    durationSeconds = duration.coerceAtLeast(0L),
    channelName = uploaderName?.takeIf { it.isNotBlank() } ?: channelNameFallback.orEmpty(),
    channelUrl = uploaderUrl?.takeIf { it.isNotBlank() } ?: channelUrlFallback,
    channelAvatarUrl = uploaderAvatars.pick(AVATAR_HEIGHT) ?: channelAvatarFallback,
    viewCount = viewCount,
    uploadedText = textualUploadDate?.takeIf { it.isNotBlank() },
    isLive = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM,
    isShort = isShortFormContent
)

internal fun ChannelInfoItem.toChannelItem(): ChannelItem = ChannelItem(
    url = url,
    name = name,
    avatarUrl = thumbnails.pick(AVATAR_HEIGHT),
    subscriberCount = subscriberCount,
    description = description?.takeIf { it.isNotBlank() }
)

// ------------------------------------------------------------------
// Stream details
// ------------------------------------------------------------------

internal fun StreamInfo.toStreamDetails(
    targetHeights: List<Int> = DEFAULT_TARGET_HEIGHTS
): StreamDetails = StreamDetails(
    url = url,
    title = name,
    description = description?.toPlainText().orEmpty(),
    channelName = uploaderName.orEmpty(),
    channelUrl = uploaderUrl?.takeIf { it.isNotBlank() },
    channelAvatarUrl = uploaderAvatars.pick(AVATAR_HEIGHT),
    viewCount = viewCount,
    durationSeconds = duration.coerceAtLeast(0L),
    uploadedText = textualUploadDate?.takeIf { it.isNotBlank() },
    thumbnailUrl = thumbnails.pick(720),
    audio = selectBestAudio(audioStreams),
    videoOptions = selectVideoQualities(videoOnlyStreams, targetHeights),
    muxedOptions = muxedOptions(videoStreams),
    hlsUrl = hlsUrl?.takeIf { it.isNotBlank() },
    dashManifestUrl = dashMpdUrl?.takeIf { it.isNotBlank() },
    isLive = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM,
    related = relatedItems.filterIsInstance<StreamInfoItem>().map { it.toVideoItem() }
)

internal fun Description.toPlainText(): String = when (type) {
    Description.HTML ->
        HtmlCompat.fromHtml(content, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
    else -> content.trim()
}

// ------------------------------------------------------------------
// Stream selection
// ------------------------------------------------------------------

/**
 * Highest-bitrate progressive audio stream. If the video has several language tracks, the
 * original track wins; M4A breaks ties (widest device support).
 */
internal fun selectBestAudio(streams: List<AudioStream>): AudioStreamOption? {
    val progressive = streams.filter {
        it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
    }
    if (progressive.isEmpty()) return null

    val preferred = progressive
        .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
        .ifEmpty { progressive }

    val best = preferred.maxWithOrNull(
        compareBy<AudioStream> { it.averageBitrate }
            .thenBy { it.format == MediaFormat.M4A }
    ) ?: return null

    return AudioStreamOption(
        url = best.content,
        bitrateKbps = best.averageBitrate.coerceAtLeast(0),
        mimeType = best.format?.mimeType,
        extension = best.format?.suffix
    )
}

private data class Candidate(val stream: VideoStream, val height: Int, val fps: Int)

private val RESOLUTION_REGEX = Regex("""^(\d+)p(\d+)?""")

private fun VideoStream.toCandidate(): Candidate {
    val match = RESOLUTION_REGEX.find(getResolution().orEmpty())
    val parsedHeight = match?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val parsedFps = match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 30
    val resolvedHeight = if (parsedHeight > 0) parsedHeight else height.coerceAtLeast(0)
    val resolvedFps = if (match?.groupValues?.getOrNull(2) != null) parsedFps else fps.takeIf { it > 0 } ?: 30
    return Candidate(this, resolvedHeight, resolvedFps)
}

private fun label(height: Int, fps: Int): String {
    val res = if (fps > 30) "${height}p$fps" else "${height}p"
    return if (height >= 2160) "4K ($res)" else res
}

private fun Candidate.toOption() = VideoStreamOption(
    url = stream.content,
    height = height,
    fps = fps,
    label = label(height, fps),
    mimeType = stream.format?.mimeType,
    extension = stream.format?.suffix,
    isVideoOnly = stream.isVideoOnly()
)

/** Hardware-friendly codec ranking: AVC (up to 1080p) > VP9 (universal 1440p/4K) > AV1. */
private fun VideoStream.codecRank(): Int {
    val c = codec.orEmpty().lowercase()
    return when {
        c.startsWith("avc") || c.startsWith("h264") -> 3
        c.startsWith("vp9") || c.startsWith("vp09") || format == MediaFormat.WEBM -> 2
        c.startsWith("av01") || c.startsWith("av1") -> 1
        format == MediaFormat.MPEG_4 -> 2
        else -> 0
    }
}

/**
 * For each target height (default 360/720/1080/1440/2160) picks one adaptive video-only stream:
 * an exact height match if there is one, otherwise the closest lower height. Within a height,
 * hardware-friendly codecs (AVC, then VP9 for 2K/4K, then AV1) beat software-heavy ones,
 * then higher fps wins. Result is de-duplicated by actual height and sorted ascending.
 */
internal fun selectVideoQualities(
    streams: List<VideoStream>,
    targetHeights: List<Int> = DEFAULT_TARGET_HEIGHTS
): List<VideoStreamOption> {
    val usable = streams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        .map { it.toCandidate() }
        .filter { it.height > 0 }

    val order = compareByDescending<Candidate> { it.stream.codecRank() }
        .thenByDescending { it.fps }

    val chosen = LinkedHashMap<Int, Candidate>()
    for (target in targetHeights) {
        val exact = usable.filter { it.height == target }
        val pool = exact.ifEmpty {
            val closestBelow = usable.filter { it.height < target }.maxOfOrNull { it.height }
            if (closestBelow == null) emptyList() else usable.filter { it.height == closestBelow }
        }
        val pick = pool.sortedWith(order).firstOrNull() ?: continue
        chosen.putIfAbsent(pick.height, pick)
    }
    return chosen.values.sortedBy { it.height }.map { it.toOption() }
}

/** Muxed progressive streams (video + audio in one URL), typically only up to 360p/720p. */
internal fun muxedOptions(streams: List<VideoStream>): List<VideoStreamOption> =
    streams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        .map { it.toCandidate() }
        .filter { it.height > 0 }
        .sortedWith(compareBy<Candidate> { it.height }.thenByDescending { it.stream.format == MediaFormat.MPEG_4 })
        .map { it.toOption() }
