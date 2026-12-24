package com.materialchat.ui.screens.insights

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.materialchat.domain.model.InsightsTimeRange
import com.materialchat.ui.components.ExpressiveFilterChip
import com.materialchat.ui.components.LoadErrorContent
import com.materialchat.ui.components.isShortScreen
import com.materialchat.ui.components.sideInsetsPadding
import com.materialchat.ui.screens.insights.components.InsightsCards
import com.materialchat.ui.screens.insights.components.InsightsTopBar
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes

/** How you use the app and how fast your models are, as graphs for a chosen time range. */
@Composable
fun InsightsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InsightsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedTimeRange by viewModel.selectedTimeRange.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            InsightsTopBar(onNavigateBack = onNavigateBack)
        },
        modifier = modifier
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .sideInsetsPadding(),
            shape = ExpressiveShapes.ScreenContainer,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            InsightsPage(uiState, selectedTimeRange, viewModel::selectTimeRange)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightsPage(
    uiState: InsightsUiState,
    selectedRange: InsightsTimeRange,
    onRangeSelected: (InsightsTimeRange) -> Unit
) {
    // Sideways the range chips would take a third of the page, so there they scroll away.
    val chipsScroll = isShortScreen()
    Column(Modifier.fillMaxSize()) {
        if (!chipsScroll) TimeRangeChips(selectedRange, onRangeSelected)
        when (uiState) {
            is InsightsUiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                LoadingIndicator(
                    modifier = Modifier.size(ExpressiveSizes.IndicatorHero),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            is InsightsUiState.Error -> LoadErrorContent(
                title = "Insights could not be loaded",
                message = uiState.message,
                onRetry = { onRangeSelected(selectedRange) }
            )

            is InsightsUiState.Success -> Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                if (chipsScroll) TimeRangeChips(selectedRange, onRangeSelected)
                if (uiState.data.messages == 0) {
                    Text(
                        text = if (uiState.data.timeRange == InsightsTimeRange.ALL_TIME) {
                            "Nothing here yet. Your chats will show up as graphs."
                        } else {
                            "No messages in the last ${uiState.data.timeRange.label}."
                        },
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 64.dp).align(Alignment.CenterHorizontally),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                } else {
                    InsightsCards(uiState.data, Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun TimeRangeChips(selectedRange: InsightsTimeRange, onRangeSelected: (InsightsTimeRange) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        InsightsTimeRange.entries.forEach { range ->
            ExpressiveFilterChip(
                selected = selectedRange == range,
                onClick = { onRangeSelected(range) },
                label = { Text(range.label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}
