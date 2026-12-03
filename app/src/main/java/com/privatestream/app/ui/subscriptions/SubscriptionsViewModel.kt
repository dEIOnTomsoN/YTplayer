package com.privatestream.app.ui.subscriptions

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privatestream.app.core.Result
import com.privatestream.app.data.local.entity.SubscribedChannelEntity
import com.privatestream.app.data.repository.LibraryRepository
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.domain.repository.StreamRepository
import com.privatestream.app.ui.util.relativeAgeMinutes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

/** A feed video tagged with the subscribed channel it came from (for the channel filter). */
data class FeedEntry(val video: VideoItem, val channelUrl: String)

data class SubscriptionsUiState(
    val channels: List<SubscribedChannelEntity> = emptyList(),
    val selectedChannelUrl: String? = null,
    val isLoading: Boolean = false,
    val feed: List<FeedEntry> = emptyList(),
    val error: String? = null,
    val message: String? = null
) {
    val visibleFeed: List<FeedEntry>
        get() = if (selectedChannelUrl == null) feed else feed.filter { it.channelUrl == selectedChannelUrl }
}

@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    private val repository: StreamRepository,
    private val library: LibraryRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SubscriptionsUiState())
    val state: StateFlow<SubscriptionsUiState> = _state.asStateFlow()

    private var feedJob: Job? = null
    private var loadedUrls: Set<String>? = null
    private var latestChannels: List<SubscribedChannelEntity> = emptyList()

    init {
        viewModelScope.launch {
            library.observeSubscriptions().collect { channels ->
                latestChannels = channels
                _state.update { s ->
                    s.copy(
                        channels = channels,
                        selectedChannelUrl = s.selectedChannelUrl?.takeIf { sel -> channels.any { it.channelUrl == sel } }
                    )
                }
                // Reload the feed only when the SET of channels changes (avatar back-fills must not retrigger).
                val urls = channels.map { it.channelUrl }.toSet()
                if (urls != loadedUrls) {
                    loadedUrls = urls
                    reload(channels)
                }
            }
        }
    }

    fun refresh() = reload(latestChannels)

    fun selectChannel(url: String) {
        _state.update { it.copy(selectedChannelUrl = if (it.selectedChannelUrl == url) null else url) }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            val message = library.importSubscriptions(uri)
            _state.update { it.copy(message = message) }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun reload(channels: List<SubscribedChannelEntity>) {
        feedJob?.cancel()
        feedJob = viewModelScope.launch { loadFeed(channels) }
    }

    private suspend fun loadFeed(channels: List<SubscribedChannelEntity>) {
        if (channels.isEmpty()) {
            _state.update { it.copy(feed = emptyList(), isLoading = false, error = null) }
            return
        }
        _state.update { it.copy(isLoading = true, error = null) }

        // Fetch several channels in parallel, but politely (max 4 in flight).
        val gate = Semaphore(MAX_PARALLEL)
        val results = coroutineScope {
            channels.take(MAX_CHANNELS).map { channel ->
                async { gate.withPermit { channel to repository.getChannelVideos(channel.channelUrl) } }
            }.awaitAll()
        }

        val perChannel = mutableListOf<List<FeedEntry>>()
        var failures = 0
        for ((channel, result) in results) {
            when (result) {
                is Result.Success -> {
                    val avatar = result.data.avatarUrl
                    if (channel.avatarUrl == null && avatar != null) {
                        library.updateChannelAvatar(channel.channelUrl, avatar) // back-fill (Takeout has none)
                    }
                    perChannel += result.data.videos
                        .filterNot { it.isShort }
                        .take(PER_CHANNEL)
                        .map { FeedEntry(it, channel.channelUrl) }
                }
                is Result.Failure -> failures++
            }
        }

        val merged = merge(perChannel)
        _state.update {
            it.copy(
                isLoading = false,
                feed = merged,
                error = if (merged.isEmpty() && failures > 0) "Couldn't load videos from your subscriptions. Pull down to retry." else null
            )
        }
    }

    /**
     * Round-robin interleave (each channel list is newest-first), then, when most items carry an
     * English "N days ago" string, a stable sort by that age so the feed is roughly chronological.
     */
    private fun merge(lists: List<List<FeedEntry>>): List<FeedEntry> {
        val interleaved = ArrayList<FeedEntry>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) for (list in lists) list.getOrNull(i)?.let { interleaved.add(it) }

        val distinct = interleaved.distinctBy { it.video.url }
        val parsed = distinct.count { relativeAgeMinutes(it.video.uploadedText) != null }
        return if (distinct.isNotEmpty() && parsed * 2 >= distinct.size) {
            distinct.sortedBy { relativeAgeMinutes(it.video.uploadedText) ?: Long.MAX_VALUE }
        } else distinct
    }

    private companion object {
        const val MAX_CHANNELS = 40
        const val PER_CHANNEL = 5
        const val MAX_PARALLEL = 4
    }
}
