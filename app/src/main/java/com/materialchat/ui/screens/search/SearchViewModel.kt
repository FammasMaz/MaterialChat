package com.materialchat.ui.screens.search

import android.text.format.DateUtils
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.materialchat.domain.model.MessageMatch
import com.materialchat.domain.model.SearchResult
import com.materialchat.domain.usecase.SearchConversationsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the search functionality.
 *
 * Handles search query input, debouncing, and result transformation for the UI.
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchConversationsUseCase: SearchConversationsUseCase
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        observeSearchQuery()
    }

    /**
     * Observes search query changes with debouncing to avoid excessive searches.
     */
    @OptIn(FlowPreview::class)
    private fun observeSearchQuery() {
        _searchQuery
            // No distinctUntilChanged: typing a letter and deleting it again shows the spinner, so
            // the same query has to run again to take it away.
            .debounce(DEBOUNCE_MS)
            .onEach { query ->
                if (query.length < MIN_QUERY_LENGTH) {
                    _uiState.value = SearchUiState.Idle
                } else {
                    performSearch(query)
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Updates the search query.
     */
    fun onQueryChange(query: String) {
        _searchQuery.value = query
        if (query.length >= MIN_QUERY_LENGTH) {
            _uiState.value = SearchUiState.Loading
        } else {
            searchJob?.cancel()
        }
    }

    /**
     * Clears the search query and resets state.
     */
    fun clearSearch() {
        _searchQuery.value = ""
        _uiState.value = SearchUiState.Idle
        searchJob?.cancel()
    }

    /**
     * Re-runs the current query after [SearchUiState.Error] (the error card's "Try again").
     * Shows [SearchUiState.Loading] synchronously so the card leaves at once; a query that
     * became too short meanwhile returns to idle.
     */
    fun retry() {
        val query = _searchQuery.value
        if (query.length < MIN_QUERY_LENGTH) {
            _uiState.value = SearchUiState.Idle
        } else {
            _uiState.value = SearchUiState.Loading
            performSearch(query)
        }
    }

    /**
     * Performs the search operation.
     */
    private fun performSearch(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.value = SearchUiState.Loading

            try {
                val results = searchConversationsUseCase(query, MAX_RESULTS)

                _uiState.value = if (results.isEmpty()) {
                    SearchUiState.Empty(query)
                } else {
                    SearchUiState.Results(
                        query = query,
                        results = results.map { it.toUiItem(query) },
                        totalResults = results.size
                    )
                }
            } catch (e: CancellationException) {
                throw e // Search was closed or replaced, it did not fail.
            } catch (e: Exception) {
                // Fixed copy: exception text never reaches the search sheet (W5 ruling).
                _uiState.value = SearchUiState.Error(message = SEARCH_UNAVAILABLE)
            }
        }
    }

    /**
     * Converts a domain SearchResult to a UI item.
     */
    private fun SearchResult.toUiItem(query: String): SearchResultUiItem {
        return SearchResultUiItem(
            id = conversation.id,
            conversationId = conversation.id,
            title = conversation.title,
            icon = conversation.icon,
            matchType = matchType,
            matchingMessages = matchingMessages.map { it.toSnippet(query) },
            timestamp = formatRelativeTime(conversation.updatedAt),
            modelName = conversation.modelName
        )
    }

    /**
     * Converts a MessageMatch to a UI snippet.
     */
    private fun MessageMatch.toSnippet(query: String): MessageSnippet {
        return MessageSnippet(
            id = message.id,
            role = message.role.name.lowercase().replaceFirstChar { it.uppercase() },
            snippet = contextSnippet,
            searchQuery = query
        )
    }

    /**
     * Formats a timestamp to a human-readable relative time string.
     */
    private fun formatRelativeTime(timestamp: Long): String {
        val now = System.currentTimeMillis()
        return DateUtils.getRelativeTimeSpanString(
            timestamp,
            now,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE
        ).toString()
    }

    companion object {
        private const val DEBOUNCE_MS = 300L
        private const val MIN_QUERY_LENGTH = 2
        private const val MAX_RESULTS = 10

        /** Body of the search error card (`ErrorContent`, W6 audit #10); the headline is fixed in the screen. */
        const val SEARCH_UNAVAILABLE = "Something went wrong while searching your chats"
    }
}
