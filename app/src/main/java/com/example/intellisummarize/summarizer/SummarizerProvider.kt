package com.example.intellisummarize.summarizer

import android.content.Context

object SummarizerProvider {

    /**
     * Returns the GenAI on-device Summarizer client.
     */
    fun get(context: Context): Summarizer {
        return GenAiSummarizer(context)
    }
}