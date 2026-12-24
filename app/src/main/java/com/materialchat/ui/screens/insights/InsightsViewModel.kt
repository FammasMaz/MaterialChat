package com.materialchat.ui.screens.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.materialchat.di.IoDispatcher
import com.materialchat.domain.model.InsightsTimeRange
import com.materialchat.domain.usecase.GetConversationInsightsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Loads the Insights page and reloads it when another time range is chosen. */
@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val getConversationInsightsUseCase: GetConversationInsightsUseCase,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow<InsightsUiState>(InsightsUiState.Loading)
    val uiState: StateFlow<InsightsUiState> = _uiState.asStateFlow()

    private val _selectedTimeRange = MutableStateFlow(InsightsTimeRange.ALL_TIME)
    val selectedTimeRange: StateFlow<InsightsTimeRange> = _selectedTimeRange.asStateFlow()

    private var loading: Job? = null

    init {
        loadInsights()
    }

    fun selectTimeRange(timeRange: InsightsTimeRange) {
        _selectedTimeRange.value = timeRange
        loadInsights()
    }

    /** The numbers on screen stay until the new ones are there, so the graphs can move to them. */
    private fun loadInsights() {
        val range = _selectedTimeRange.value
        loading?.cancel()
        loading = viewModelScope.launch(ioDispatcher) {
            _uiState.value = try {
                InsightsUiState.Success(getConversationInsightsUseCase(range))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                InsightsUiState.Error("Something went wrong while reading your chats")
            }
        }
    }
}
