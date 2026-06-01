package com.example.intellisummarize.presentation.summary


import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.intellisummarize.presentation.insights.InsightType
import com.example.intellisummarize.presentation.insights.OfflineInsightEngine

import com.example.intellisummarize.summarizer.SummarizerProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SummaryViewModel : ViewModel() {

    // ── Summary state (unchanged) ──────────────────────────────────────
    private val _uiState = MutableStateFlow<SummaryUiState>(SummaryUiState.Loading())
    val uiState: StateFlow<SummaryUiState> = _uiState.asStateFlow()

    // ── Insight state (new) ────────────────────────────────────────────
    private val _insightState = MutableStateFlow<InsightUiState>(InsightUiState.Idle)
    val insightState: StateFlow<InsightUiState> = _insightState.asStateFlow()

    // ── Summary generation (refactored for GenAI Explanation) ──────────
    fun summarize(context: Context, extractedText: String) {
        val wordCount = countWords(extractedText)
        if (wordCount < 50) {
            _uiState.value = SummaryUiState.Error(
                message  = "Text too short to explain ($wordCount words). Need at least 50 words.",
                canRetry = false
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = SummaryUiState.Loading(message = "Initializing AI explanation…")
            try {
                val summarizer = SummarizerProvider.get(context)
                val summary = summarizer.summarize(extractedText) { message ->
                    _uiState.value = SummaryUiState.Loading(message = message)
                }
                val summaryWords = countWords(summary)
                val reduction    = if (wordCount > 0)
                    ((1.0 - summaryWords.toDouble() / wordCount) * 100)
                        .toInt().coerceIn(0, 99)
                else 0

                _uiState.value = SummaryUiState.Success(
                    summary           = summary,
                    originalWordCount = wordCount,
                    summaryWordCount  = summaryWords,
                    reductionPercent  = reduction
                )
            } catch (e: Exception) {
                _uiState.value = SummaryUiState.Error(
                    e.message ?: "Failed to generate AI explanation."
                )
            }
        }
    }

    /**
     * Called when the user taps an insight chip.
     *
     * Dispatchers.Default: CPU work (string analysis, regex, sorting).
     * Not IO (no files), not Main (not UI).
     *
     * The ViewModel doesn't know HOW the analysis works —
     * it just calls OfflineInsightEngine.analyze() and emits the result.
     */
    fun loadInsight(type: InsightType, extractedText: String) {
        viewModelScope.launch {
            _insightState.value = InsightUiState.Loading

            val result = withContext(Dispatchers.Default) {
                try {
                    OfflineInsightEngine.analyze(type, extractedText)
                } catch (e: Exception) {
                    "Analysis failed: ${e.message}"
                }
            }

            _insightState.value = InsightUiState.Result(
                activeType = type,
                result     = result
            )
        }
    }

    /** Resets insight panel — called when user wants to dismiss result */
    fun clearInsight() {
        _insightState.value = InsightUiState.Idle
    }

    private fun countWords(text: String) =
        text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
}
/*

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.intellisummarize.summarizer.SummarizerProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel for the Summary screen.
 *
 * Deliberately short — all summarization logic is in the Summarizer.
 * The ViewModel's job is only:
 *   1. Call the summarizer.
 *   2. Emit the correct state.
 *   3. Calculate the stats (word counts, reduction %).
 *
 * Notice it never imports ExtractiveSummarizer directly.
 * It only knows about the Summarizer interface and SummarizerProvider.
 * This is the payoff of the architecture — the ViewModel is clean
 * no matter how complex the summarizer becomes.
 */
class SummaryViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<SummaryUiState>(
        SummaryUiState.Loading()
    )
    val uiState: StateFlow<SummaryUiState> = _uiState.asStateFlow()

    fun summarize(extractedText: String) {
        // Guard: text too short to meaningfully summarize
        val wordCount = countWords(extractedText)
        if (wordCount < 50) {
            _uiState.value = SummaryUiState.Error(
                message  = "The extracted text is too short to summarize ($wordCount words).\n\nTry a longer document.",
                canRetry = false
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = SummaryUiState.Loading()

            try {
                val summarizer = SummarizerProvider.get()
                val summary    = summarizer.summarize(extractedText)

                val summaryWords    = countWords(summary)
                val reductionPercent = if (wordCount > 0) {
                    ((1.0 - summaryWords.toDouble() / wordCount) * 100).toInt()
                        .coerceIn(0, 99)
                } else 0

                _uiState.value = SummaryUiState.Success(
                    summary           = summary,
                    originalWordCount = wordCount,
                    summaryWordCount  = summaryWords,
                    reductionPercent  = reductionPercent
                )

            } catch (e: Exception) {
                _uiState.value = SummaryUiState.Error(
                    message  = e.message ?: "Summarization failed. Please try again.",
                    canRetry = true
                )
            }
        }
    }

    private fun countWords(text: String): Int =
        text.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .size
}

 */