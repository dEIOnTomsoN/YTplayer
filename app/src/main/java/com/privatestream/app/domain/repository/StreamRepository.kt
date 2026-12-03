package com.privatestream.app.domain.repository

import com.privatestream.app.core.Result
import com.privatestream.app.domain.model.ChannelFeed
import com.privatestream.app.domain.model.FeedResult
import com.privatestream.app.domain.model.PagedResult
import com.privatestream.app.domain.model.SearchResult
import com.privatestream.app.domain.model.StreamDetails
import org.schabi.newpipe.extractor.Page

interface StreamRepository {

    /**
     * Home feed. YouTube removed its general Trending page in July 2025, so this tries the
     * "Trending" kiosk first and then falls back to the other category kiosks (Music, Gaming,
     * Live...) until one returns videos.
     */
    suspend fun getTrendingFeed(): Result<FeedResult>

    /** Pass [page] = null for the first page, then the previous result's nextPage. */
    suspend fun searchVideos(
        query: String,
        page: Page? = null,
        includeChannels: Boolean = true
    ): Result<PagedResult<SearchResult>>

    suspend fun getSearchSuggestions(query: String): Result<List<String>>

    suspend fun getStreamDetails(videoUrl: String): Result<StreamDetails>

    /** Uploads of a channel (its "Videos" tab). */
    suspend fun getChannelVideos(channelUrl: String, page: Page? = null): Result<ChannelFeed>
}
