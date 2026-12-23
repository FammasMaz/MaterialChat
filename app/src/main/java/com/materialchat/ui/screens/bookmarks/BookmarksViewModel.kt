package com.materialchat.ui.screens.bookmarks

import androidx.lifecycle.ViewModel
import com.materialchat.ui.theme.CopyRules
import androidx.lifecycle.viewModelScope
import com.materialchat.di.IoDispatcher
import com.materialchat.domain.model.Bookmark
import com.materialchat.domain.model.BookmarkCategory
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.usecase.ManageBookmarksUseCase
import com.materialchat.domain.usecase.SearchBookmarksUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Bookmarks / Knowledge Base screen.
 *
 * Loads bookmarks joined with their associated message and conversation data,
 * supports category/tag filtering, search, and bookmark management.
 */
@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val searchBookmarksUseCase: SearchBookmarksUseCase,
    private val manageBookmarksUseCase: ManageBookmarksUseCase,
    private val conversationRepository: ConversationRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow<BookmarksUiState>(BookmarksUiState.Loading)
    val uiState: StateFlow<BookmarksUiState> = _uiState.asStateFlow()

    /** Failures of best-effort actions (delete, update) that the list state cannot carry. */
    private val _events = MutableSharedFlow<BookmarksEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<BookmarksEvent> = _events.asSharedFlow()

    private var listJob: Job? = null

    init {
        loadBookmarks()
    }

    private fun loadBookmarks() = show(searchBookmarksUseCase::observeAllBookmarks, failure = "load bookmarks")

    /**
     * Shows [source] and follows its changes, joined with message and conversation data. It replaces
     * the list shown before, which would otherwise keep writing its own bookmarks over this one.
     */
    private fun show(source: () -> Flow<List<Bookmark>>, failure: String) {
        listJob?.cancel()
        listJob = viewModelScope.launch(ioDispatcher) {
            try {
                source().collectLatest { bookmarks ->
                    val bookmarkItems = buildBookmarkItems(bookmarks)
                    val allTags = searchBookmarksUseCase.getAllTags()
                    _uiState.update { state ->
                        (state as? BookmarksUiState.Success ?: BookmarksUiState.Success())
                            .copy(bookmarks = bookmarkItems, allTags = allTags)
                    }
                }
            } catch (e: CancellationException) {
                throw e // Another list took over, nothing failed.
            } catch (_: Exception) {
                _uiState.value = BookmarksUiState.Error(message = CopyRules.failureLine(failure))
            }
        }
    }

    /**
     * Applies a category filter. Reloads bookmarks filtered by the selected category.
     * Passing null clears the category filter.
     */
    fun selectCategory(category: BookmarkCategory?) {
        val currentState = _uiState.value
        if (currentState !is BookmarksUiState.Success) return

        _uiState.value = currentState.copy(
            selectedCategory = category,
            selectedTag = null // Clear tag filter when changing category
        )
        show(
            source = {
                if (category != null) searchBookmarksUseCase.observeByCategory(category)
                else searchBookmarksUseCase.observeAllBookmarks()
            },
            failure = "filter bookmarks"
        )
    }

    /**
     * Applies a tag filter. Reloads bookmarks containing the selected tag.
     * Passing null clears the tag filter.
     */
    fun selectTag(tag: String?) {
        val currentState = _uiState.value
        if (currentState !is BookmarksUiState.Success) return

        _uiState.value = currentState.copy(
            selectedTag = tag,
            selectedCategory = null // Clear category filter when selecting a tag
        )
        show(
            source = {
                if (tag != null) searchBookmarksUseCase.observeByTag(tag)
                else searchBookmarksUseCase.observeAllBookmarks()
            },
            failure = "filter bookmarks"
        )
    }

    /**
     * Updates the search query for client-side filtering.
     */
    fun updateSearchQuery(query: String) {
        val currentState = _uiState.value
        if (currentState is BookmarksUiState.Success) {
            _uiState.value = currentState.copy(searchQuery = query)
        }
    }

    /**
     * Deletes a bookmark.
     */
    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch(ioDispatcher) {
            try {
                manageBookmarksUseCase.removeBookmark(bookmarkId)
            } catch (_: Exception) {
                // The list keeps showing the bookmark; tell the user instead of failing silently.
                _events.emit(BookmarksEvent.ShowSnackbar(CopyRules.failureLine("delete bookmark")))
            }
        }
    }

    /**
     * Updates a bookmark's category, tags, or note.
     */
    fun updateBookmark(bookmark: Bookmark) {
        viewModelScope.launch(ioDispatcher) {
            try {
                manageBookmarksUseCase.updateBookmark(bookmark)
            } catch (_: Exception) {
                _events.emit(BookmarksEvent.ShowSnackbar(CopyRules.failureLine("update bookmark")))
            }
        }
    }

    /**
     * Retries loading bookmarks after an error.
     */
    fun retry() {
        _uiState.value = BookmarksUiState.Loading
        loadBookmarks()
    }

    /**
     * Builds [BookmarkWithMessage] items by joining bookmarks with their message
     * and conversation data from the repository.
     */
    private suspend fun buildBookmarkItems(bookmarks: List<Bookmark>): List<BookmarkWithMessage> {
        return bookmarks.mapNotNull { bookmark ->
            try {
                val conversation = conversationRepository.getConversation(bookmark.conversationId)
                val messages = conversationRepository.getMessages(bookmark.conversationId)
                val message = messages.find { it.id == bookmark.messageId }

                if (message != null && conversation != null) {
                    BookmarkWithMessage(
                        bookmark = bookmark,
                        messageContent = message.content,
                        messageRole = message.role.name,
                        modelName = message.modelName,
                        conversationTitle = conversation.title,
                        conversationId = conversation.id
                    )
                } else {
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
}
