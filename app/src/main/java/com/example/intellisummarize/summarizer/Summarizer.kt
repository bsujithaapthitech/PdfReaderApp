package com.example.intellisummarize.summarizer


/**
 * The contract every summarizer must fulfill.
 *
 * WHY an interface?
 * The ViewModel calls summarize() without knowing or caring whether
 * a rule-based algorithm or an AI model is running underneath.
 * This is called "programming to an interface" — one of the most
 * useful habits you can build as a developer.
 *
 * suspend: summarization may take time (especially AI models).
 * Making it suspend means the ViewModel can call it inside a coroutine
 * and it will never block the main thread.
 *
 * Returns a String: the finished summary text.
 * Throws an Exception if something goes wrong — the ViewModel catches it.
 */
interface Summarizer {
    suspend fun summarize(text: String, onProgress: (String) -> Unit = {}): String
}