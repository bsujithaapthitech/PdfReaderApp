package com.example.intellisummarize.presentation.summary

import com.example.intellisummarize.presentation.insights.InsightType


/**
 * Two separate state hierarchies on one screen:
 *
 * SummaryUiState → the main summary content (unchanged from before)
 * InsightUiState → the result of whichever chip was last tapped
 *
 * WHY keep them separate?
 * The summary is generated once when the screen opens and never changes.
 * The insight result changes every time the user taps a different chip.
 * If they were one big sealed interface, updating the insight would
 * force you to re-emit the entire summary state — wasteful and confusing.
 * Two small state objects are cleaner than one complicated one.
 */

sealed interface SummaryUiState {
    data class Loading(val message: String = "Generating summary…") : SummaryUiState
    data class Success(
        val summary: String,
        val originalWordCount: Int,
        val summaryWordCount: Int,
        val reductionPercent: Int
    ) : SummaryUiState
    data class Error(val message: String, val canRetry: Boolean = true) : SummaryUiState
}

sealed interface InsightUiState {
    /** No chip has been tapped yet — show nothing */
    data object Idle : InsightUiState

    /** Analysis is running on the background thread */
    data object Loading : InsightUiState

    /**
     * Analysis complete.
     * activeType → which chip is currently selected (shown highlighted)
     * result     → the formatted text to display
     */
    data class Result(
        val activeType: InsightType,
        val result: String
    ) : InsightUiState
}