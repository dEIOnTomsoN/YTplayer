package com.privatestream.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privatestream.app.core.Result
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.domain.repository.StreamRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val sourceName: String? = null,
    val videos: List<VideoItem> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: StreamRepository
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init { load(refreshing = false) }

    fun refresh() = load(refreshing = true)
    fun retry() = load(refreshing = false)

    private fun load(refreshing: Boolean) {
        viewModelScope.launch {
            _state.update {
                it.copy(isLoading = !refreshing && it.videos.isEmpty(), isRefreshing = refreshing, error = null)
            }
            when (val result = repository.getTrendingFeed()) {
                is Result.Success -> _state.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        sourceName = result.data.sourceName,
                        videos = result.data.videos.filterNot { v -> v.isShort }.distinctBy { v -> v.url }
                    )
                }
                is Result.Failure -> _state.update {
                    it.copy(isLoading = false, isRefreshing = false, error = result.error.message)
                }
            }
        }
    }
}
