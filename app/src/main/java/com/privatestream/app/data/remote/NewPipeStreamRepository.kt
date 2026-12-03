package com.privatestream.app.data.remote

import android.util.Log
import com.privatestream.app.core.Result
import com.privatestream.app.domain.model.ChannelFeed
import com.privatestream.app.domain.model.FeedResult
import com.privatestream.app.domain.model.PagedResult
import com.privatestream.app.domain.model.SearchResult
import com.privatestream.app.domain.model.StreamDetails
import com.privatestream.app.domain.repository.StreamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * YouTube access via NewPipeExtractor. All extraction is blocking network I/O, so every call
 * runs on Dispatchers.IO and is converted to a [Result]. NewPipe.init(...) must already have
 * run (done in PrivateStreamApp.onCreate).
 */
@Singleton
class NewPipeStreamRepository @Inject constructor() : StreamRepository {

    private val youtube get() = ServiceList.YouTube

    // ------------------------------------------------------------------
    // Home feed
    // ------------------------------------------------------------------

    override suspend fun getTrendingFeed(): Result<FeedResult> = io {
        val kioskList = youtube.kioskList
        val available = kioskList.availableKiosks.toList()

        // "Trending" was retired by YouTube in July 2025 but may linger in the extractor,
        // so try it first, then Music (a sensible general-purpose feed), then everything else.
        val order = (
            available.filter { it.equals("Trending", ignoreCase = true) } +
                available.filter { it.contains("music", ignoreCase = true) } +
                available
            ).distinct()

        var lastError: Exception? = null
        for (kioskId in order) {
            try {
                val extractor = kioskList.getExtractorById(kioskId, null)
                extractor.fetchPage()
                val videos = extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .map { it.toVideoItem() }
                if (videos.isNotEmpty()) {
                    return@io FeedResult(
                        sourceId = kioskId,
                        sourceName = runCatching { extractor.name }.getOrDefault(kioskId),
                        videos = videos
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Kiosk '$kioskId' failed", e)
                lastError = e
            }
        }
        throw lastError ?: ContentNotAvailableException("No home feed is available right now.")
    }

    // ------------------------------------------------------------------
    // Search
    // ------------------------------------------------------------------

    override suspend fun searchVideos(
        query: String,
        page: Page?,
        includeChannels: Boolean
    ): Result<PagedResult<SearchResult>> {
        if (query.isBlank()) return Result.Success(PagedResult(emptyList(), null))

        return io {
            val filter = if (includeChannels) {
                YoutubeSearchQueryHandlerFactory.ALL
            } else {
                YoutubeSearchQueryHandlerFactory.VIDEOS
            }
            val handler = youtube.searchQHFactory.fromQuery(query.trim(), listOf(filter), "")
            val extractor = youtube.getSearchExtractor(handler)

            val resultPage = if (page == null) {
                extractor.fetchPage()
                extractor.initialPage
            } else {
                extractor.getPage(page)
            }

            val items = resultPage.items.mapNotNull { item: InfoItem ->
                when (item) {
                    is StreamInfoItem -> SearchResult.Video(item.toVideoItem())
                    is ChannelInfoItem -> SearchResult.Channel(item.toChannelItem())
                    else -> null // playlists etc. are not supported in the UI
                }
            }
            PagedResult(items, if (resultPage.hasNextPage()) resultPage.nextPage else null)
        }
    }

    override suspend fun getSearchSuggestions(query: String): Result<List<String>> {
        if (query.isBlank()) return Result.Success(emptyList())
        return io { youtube.suggestionExtractor.suggestionList(query.trim()) }
    }

    // ------------------------------------------------------------------
    // Stream details
    // ------------------------------------------------------------------

    override suspend fun getStreamDetails(videoUrl: String): Result<StreamDetails> = io {
        val extractor = youtube.getStreamExtractor(videoUrl)
        extractor.fetchPage()
        val info = StreamInfo.getInfo(extractor)

        if (info.errors.isNotEmpty()) {
            Log.w(TAG, "Partial extraction errors for $videoUrl: ${info.errors.map { it.message }}")
        }

        val details = info.toStreamDetails()
        val playable = details.audio != null && details.videoOptions.isNotEmpty() ||
            details.muxedOptions.isNotEmpty() ||
            details.hlsUrl != null

        if (!playable) {
            // Maps to StreamError.ContentUnavailable via ErrorMapping.
            throw ContentNotAvailableException("No playable streams were found for this video.")
        }
        details
    }

    // ------------------------------------------------------------------
    // Channels
    // ------------------------------------------------------------------

    override suspend fun getChannelVideos(channelUrl: String, page: Page?): Result<ChannelFeed> = io {
        val channel = youtube.getChannelExtractor(channelUrl)
        channel.fetchPage()

        val videosTab = channel.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters }
            ?: throw ContentNotAvailableException("This channel has no Videos tab.")

        val tabExtractor = youtube.getChannelTabExtractor(videosTab)
        val resultPage = if (page == null) {
            tabExtractor.fetchPage()
            tabExtractor.initialPage
        } else {
            tabExtractor.getPage(page)
        }

        val name = channel.name
        val avatar = channel.avatars.pick(120)
        val videos = resultPage.items
            .filterIsInstance<StreamInfoItem>()
            .map { it.toVideoItem(name, channelUrl, avatar) }

        ChannelFeed(
            channelUrl = channelUrl,
            name = name,
            avatarUrl = avatar,
            videos = videos,
            nextPage = if (resultPage.hasNextPage()) resultPage.nextPage else null
        )
    }

    // ------------------------------------------------------------------

    private suspend fun <T> io(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.Success(block())
        } catch (e: CancellationException) {
            throw e // never swallow coroutine cancellation
        } catch (e: Exception) {
            Log.w(TAG, "Extraction failed", e)
            Result.Failure(e.toStreamError())
        }
    }

    private companion object {
        const val TAG = "StreamRepository"
    }
}
