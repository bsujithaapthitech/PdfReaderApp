package com.example.intellisummarize.presentation.textextractor


/**
 * Every state the Text Extractor screen can be in.
 *
 * Idle      → screen just appeared, extraction hasn't started yet
 *             (this is only visible for a fraction of a second before
 *              LaunchedEffect fires — but we need it as a starting value)
 *
 * Loading   → extraction is running on the background thread
 *
 * Success   → extraction finished, text is ready to display
 *             extractedText is the full text from all pages joined together
 *             wordCount is derived from the text — shown in the UI so the
 *             user knows how much content the AI will receive
 *
 * Error     → something went wrong
 *             canRetry tells the screen whether to show a Retry button
 */
sealed interface TextExtractorUiState {

    data object Idle : TextExtractorUiState

    data class Loading(
        val message: String = "Extracting text from PDF…"
    ) : TextExtractorUiState

    data class Success(
        val extractedText: String,
        val wordCount: Int,
        val pageCount: Int
    ) : TextExtractorUiState

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : TextExtractorUiState
}