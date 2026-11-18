package com.northstream.tv.ui.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.core.userMessageOrNull
import com.northstream.tv.data.PlaylistRepository
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface BrowseUiState {
    data object Loading : BrowseUiState
    data class Error(val message: UserMessage) : BrowseUiState
    data class Ready(
        val sourceName: String,
        val categories: List<Category>,
        val channels: List<Channel>,
        val totalChannels: Int,
        val selectedCategory: String?,
        val query: String,
    ) : BrowseUiState
}

/** Loads a playlist and keeps category/search filters in one immutable UI state. */
class BrowseViewModel(
    private val repository: PlaylistRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<BrowseUiState>(BrowseUiState.Loading)
    val state: StateFlow<BrowseUiState> = _state.asStateFlow()

    private var source: PlaylistSource? = null
    private var playlist: Playlist? = null
    private var selectedCategory: String? = null
    private var query: String = ""

    fun load(source: PlaylistSource) {
        if (this.source?.id == source.id && playlist != null) return
        this.source = source
        _state.value = BrowseUiState.Loading

        viewModelScope.launch {
            try {
                playlist = repository.loadPlaylist(source)
                selectedCategory = null
                query = ""
                publish()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = BrowseUiState.Error(
                    error.userMessageOrNull() ?: UserMessage(R.string.error_load_playlist),
                )
            }
        }
    }

    fun retry() {
        val current = source ?: return
        playlist = null
        load(current)
    }

    fun selectCategory(categoryName: String?) {
        selectedCategory = categoryName
        publish()
    }

    fun search(text: String) {
        query = text
        publish()
    }

    private fun publish() {
        val playlist = playlist ?: return
        val visibleChannels = playlist.channels.filter { channel ->
            val matchesCategory = selectedCategory == null || channel.groupTitle == selectedCategory
            val matchesQuery = query.isBlank() || channel.name.contains(query.trim(), ignoreCase = true)
            matchesCategory && matchesQuery
        }

        _state.value = BrowseUiState.Ready(
            sourceName = source?.name.orEmpty(),
            categories = playlist.categories,
            channels = visibleChannels,
            totalChannels = playlist.channels.size,
            selectedCategory = selectedCategory,
            query = query,
        )
    }
}

class BrowseViewModelFactory(
    private val repository: PlaylistRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = BrowseViewModel(repository) as T
}
