package com.example.intellisummarize.summarizer


/**
 * Decides which Summarizer implementation to use.
 *
 * WHY this exists as a separate object?
 * The decision of "which summarizer" belongs in one place.
 * SummaryViewModel calls SummarizerProvider.get() and trusts it
 * to return the best available option.
 *
 * Adding Gemini Nano later means changing ONLY this file.
 * The ViewModel, the screen, and the interface never change.
 *
 * HOW TO ADD GEMINI NANO LATER:
 * Replace the body of get() with:
 *
 *   return if (GeminiNanoSummarizer.isAvailable(context)) {
 *       GeminiNanoSummarizer()
 *   } else {
 *       ExtractiveSummarizer()
 *   }
 *
 * That one change gives you on-device AI on capable devices
 * with automatic fallback on everything else.
 * The rest of the app never needs to know this happened.
 */
object SummarizerProvider {

    /**
     * Returns the best available Summarizer for this device.
     * Currently always returns ExtractiveSummarizer.
     */
    fun get(): Summarizer {
        return ExtractiveSummarizer()
    }
}