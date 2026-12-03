package com.privatestream.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privatestream.app.core.Result
import com.privatestream.app.core.getOrNull
import com.privatestream.app.data.local.SearchHistoryStore
import com.privatestream.app.data.repository.LibraryRepository
import com.privatestream.app.domain.model.ChannelItem
import com.privatestream.app.domain.model.SearchResult
import com.privatestream.app.domain.repository.StreamRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    /** true while the user is typing (shows history/suggestions instead of results). */
    val isEditing: Boolean = true,
    val submitted: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val results: List<SearchResult> = emptyList(),
    val nextPage: Page? = null,
    val error: String? = null
)

fun SearchResult.stableKey(): String = when (this) {
    is SearchResult.Video -> "v:" + video.url
    is SearchResult.Channel -> "c:" + channel.url
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: StreamRepository,
    private val historyStore: SearchHistoryStore,
    private val library: LibraryRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    val history: StateFlow<List<String>> = historyStore.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val subscribedUrls: StateFlow<Set<String>> = library.observeSubscriptions()
        .map { channels -> channels.map { it.channelUrl }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** Instant suggestions: debounced, cancelled as soon as the query changes. */
    val suggestions: StateFlow<List<String>> = _state
        .map { it.query.trim() }
        .distinctUntilChanged()
        .debounce(250)
        .flatMapLatest { q ->
            if (q.length < 2) flowOf(emptyList())
            else flow { emit(repository.getSearchSuggestions(q).getOrNull() ?: emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query, isEditing = true) }
    }

    fun submit(query: String = _state.value.query) {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        viewModelScope.launch { historyStore.add(q) }
        _state.update {
            it.copy(
                query = q, isEditing = false, submitted = q, isLoading = true,
                isLoadingMore = false, results = emptyList(), nextPage = null, error = null
            )
        }
        searchJob = viewModelScope.launch {
            when (val r = repository.searchVideos(q)) {
                is Result.Success -> _state.update {
                    it.copy(
                        isLoading = false,
                        results = r.data.items.distinctBy { item -> item.stableKey() },
                        nextPage = r.data.nextPage
                    )
                }
                is Result.Failure -> _state.update { it.copy(isLoading = false, error = r.error.message) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        val page = s.nextPage ?: return
        val q = s.submitted ?: return
        if (s.isLoading || s.isLoadingMore) return

        _state.update { it.copy(isLoadingMore = true) }
        searchJob = viewModelScope.launch {
            when (val r = repository.searchVideos(q, page)) {
                is Result.Success -> _state.update {
                    it.copy(
                        isLoadingMore = false,
                        results = (it.results + r.data.items).distinctBy { item -> item.stableKey() },
                        nextPage = r.data.nextPage
                    )
                }
                // Keep what we have; stop paging so we don't hammer a failing endpoint.
                is Result.Failure -> _state.update { it.copy(isLoadingMore = false, nextPage = null) }
            }
        }
    }

    fun toggleSubscribe(channel: ChannelItem) {
        viewModelScope.launch {
            if (channel.url in subscribedUrls.value) library.unsubscribe(channel.url)
            else library.subscribe(channel.url, channel.name, channel.avatarUrl)
        }
    }

    fun removeHistory(query: String) { viewModelScope.launch { historyStore.remove(query) } }
    fun clearHistory() { viewModelScope.launch { historyStore.clear() } }
}
