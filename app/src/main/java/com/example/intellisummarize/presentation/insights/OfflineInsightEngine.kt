package com.example.intellisummarize.presentation.insights


/**
 * All 6 offline analysis functions in one place.
 *
 * WHY a plain object (not a class, not a ViewModel)?
 * These are pure functions — they take text in, return text out.
 * They have no state, no Android dependencies, no lifecycle.
 * A Kotlin object (singleton) is the simplest correct choice.
 *
 * WHY is the logic here instead of in the ViewModel?
 * ViewModels manage UI state. They should not contain 200 lines of
 * regex patterns and text analysis. Keeping analysis here means:
 *   - The ViewModel stays short and readable.
 *   - You can test this logic without an Android device.
 *   - Adding a 7th insight type means adding one function here only.
 */
object OfflineInsightEngine {

    /**
     * Main entry point. The ViewModel calls this with an InsightType
     * and the full extracted text. Returns a formatted String result.
     */
    fun analyze(type: InsightType, text: String): String {
        if (text.isBlank()) return "No text available to analyze."

        return when (type) {
            InsightType.ABOUT               -> getAbout(text)
            InsightType.KEY_POINTS          -> getKeyPoints(text)
            InsightType.BULLET_SUMMARY      -> getBulletSummary(text)
            InsightType.IMPORTANT_DATES     -> getImportantDates(text)
            InsightType.IMPORTANT_NUMBERS   -> getImportantNumbers(text)
            InsightType.DOCUMENT_STATISTICS -> getDocumentStatistics(text)
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // INSIGHT 1 — What is this about?
    //
    // Strategy: take the first 3 meaningful sentences.
    // Documents almost always introduce their topic in the opening
    // paragraph. This is called the "inverted pyramid" structure in
    // journalism — most important information comes first.
    // ─────────────────────────────────────────────────────────────────
    private fun getAbout(text: String): String {
        val sentences = splitSentences(text)
            .filter { it.length > 40 }   // skip very short lines/headings
            .take(3)

        return if (sentences.isEmpty()) {
            "Could not determine document topic."
        } else {
            "This document appears to be about:\n\n" +
                    sentences.joinToString("\n\n")
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // INSIGHT 2 — Key Points
    //
    // Strategy: score every sentence by word frequency (same idea as
    // the ExtractiveSummarizer from Phase 4A), then return the top 5
    // in their original document order.
    // ─────────────────────────────────────────────────────────────────
    private fun getKeyPoints(text: String): String {
        val sentences = splitSentences(text).filter { it.length > 40 }

        if (sentences.size <= 5) {
            return "Key points:\n\n" +
                    sentences.joinToString("\n\n") { "• $it" }
        }

        val frequencies = buildFrequencyMap(text)
        val scored = sentences.mapIndexed { index, sentence ->
            val score = sentence.lowercase()
                .split(Regex("[^a-zA-Z]+"))
                .filter { it.length > 3 && it !in STOP_WORDS }
                .sumOf { frequencies.getOrDefault(it, 0) }
            Pair(index, score.toDouble() / sentence.split(" ").size.coerceAtLeast(1))
        }

        val topIndices = scored
            .sortedByDescending { it.second }
            .take(5)
            .map { it.first }
            .sorted()   // restore original order

        val points = topIndices.map { sentences[it] }

        return if (points.isEmpty()) {
            "Could not extract key points."
        } else {
            "Key points from this document:\n\n" +
                    points.joinToString("\n\n") { "• $it" }
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // INSIGHT 3 — 5 Bullet Summary
    //
    // Strategy: divide the document into 5 equal sections, take the
    // highest-scoring sentence from each section.
    // This gives coverage across the whole document — beginning,
    // middle, and end — instead of clustering in one part.
    // ─────────────────────────────────────────────────────────────────
    private fun getBulletSummary(text: String): String {
        val sentences = splitSentences(text).filter { it.length > 40 }

        if (sentences.size < 5) {
            return "Summary:\n\n" +
                    sentences.joinToString("\n\n") { "• $it" }
        }

        val frequencies = buildFrequencyMap(text)
        val chunkSize   = sentences.size / 5

        val bullets = (0 until 5).mapNotNull { chunkIndex ->
            val start = chunkIndex * chunkSize
            val end   = if (chunkIndex == 4) sentences.size
            else start + chunkSize

            sentences.subList(start, end)
                .maxByOrNull { sentence ->
                    sentence.lowercase()
                        .split(Regex("[^a-zA-Z]+"))
                        .filter { it.length > 3 && it !in STOP_WORDS }
                        .sumOf { frequencies.getOrDefault(it, 0) }
                }
        }

        return if (bullets.isEmpty()) {
            "Could not generate bullet summary."
        } else {
            "5-point summary:\n\n" +
                    bullets.joinToString("\n\n") { "• $it" }
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // INSIGHT 4 — Important Dates
    //
    // Strategy: regex patterns covering common date formats.
    // We collect them all, deduplicate, and return sorted.
    //
    // Patterns covered:
    //   January 5, 2024        (Month Day, Year)
    //   Jan 5, 2024            (abbreviated month)
    //   5 January 2024         (Day Month Year)
    //   2024-01-05             (ISO 8601)
    //   01/05/2024             (MM/DD/YYYY)
    //   01/05/24               (MM/DD/YY)
    // ─────────────────────────────────────────────────────────────────
    private fun getImportantDates(text: String): String {
        val patterns = listOf(
            // January 5, 2024 or Jan 5, 2024
            Regex(
                """(?:January|February|March|April|May|June|July|August|""" +
                        """September|October|November|December|""" +
                        """Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Oct|Nov|Dec)""" +
                        """\s+\d{1,2},?\s+\d{2,4}""",
                RegexOption.IGNORE_CASE
            ),
            // 5 January 2024
            Regex(
                """\d{1,2}\s+(?:January|February|March|April|May|June|July|""" +
                        """August|September|October|November|December)""" +
                        """\s+\d{2,4}""",
                RegexOption.IGNORE_CASE
            ),
            // 2024-01-05 (ISO)
            Regex("""\b\d{4}-\d{2}-\d{2}\b"""),
            // 01/05/2024 or 01/05/24
            Regex("""\b\d{1,2}/\d{1,2}/\d{2,4}\b"""),
            // Standalone years in context: "in 2023" or "year 2024"
            Regex("""\b(?:in|year|since|from|until|by)\s+(\d{4})\b""",
                RegexOption.IGNORE_CASE)
        )

        val found = patterns
            .flatMap { pattern -> pattern.findAll(text).map { it.value.trim() } }
            .map { it.replace(Regex("\\s+"), " ") }
            .distinct()
            .filter { it.length >= 4 }
            .sorted()

        return if (found.isEmpty()) {
            "No dates found in this document."
        } else {
            "Dates found in this document (${found.size}):\n\n" +
                    found.joinToString("\n") { "• $it" }
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // INSIGHT 5 — Important Numbers
    //
    // Strategy: find percentages, currency values, and large numbers.
    // Numbers in documents usually represent important data points —
    // statistics, prices, measurements, scores.
    //
    // We capture the surrounding context (up to 6 words) so the user
    // knows what each number refers to.
    // ─────────────────────────────────────────────────────────────────
    private fun getImportantNumbers(text: String): String {
        val results = mutableListOf<String>()

        // Percentages: 42%, 3.14%, 100 percent
        val percentPattern = Regex(
            """\b\d+(?:\.\d+)?\s*(?:%|percent)\b""",
            RegexOption.IGNORE_CASE
        )
        percentPattern.findAll(text).forEach { match ->
            val context = extractContext(text, match.range, wordsBefore = 5)
            results.add("${match.value.trim()} — $context")
        }

        // Currency: $42, $1,234.56, USD 500, €200, £300
        val currencyPattern = Regex(
            """(?:[$€£¥₹])\s*\d+(?:[,.\d]*)?|\b\d+(?:[,.]\d+)?\s*(?:USD|EUR|GBP|INR)\b""",
            RegexOption.IGNORE_CASE
        )
        currencyPattern.findAll(text).forEach { match ->
            val context = extractContext(text, match.range, wordsBefore = 4)
            results.add("${match.value.trim()} — $context")
        }

        // Large standalone numbers (1,000+) that aren't part of dates
        val largeNumberPattern = Regex("""\b\d{1,3}(?:,\d{3})+(?:\.\d+)?\b""")
        largeNumberPattern.findAll(text).forEach { match ->
            val context = extractContext(text, match.range, wordsBefore = 4)
            results.add("${match.value.trim()} — $context")
        }

        val deduplicated = results.distinct().take(15)

        return if (deduplicated.isEmpty()) {
            "No significant numbers found in this document."
        } else {
            "Important numbers found (${deduplicated.size}):\n\n" +
                    deduplicated.joinToString("\n\n") { "• $it" }
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // INSIGHT 6 — Document Statistics
    //
    // Pure counting — no regex magic needed. Fast and accurate.
    // Reading time uses the standard 200 words-per-minute average.
    // ─────────────────────────────────────────────────────────────────
    private fun getDocumentStatistics(text: String): String {
        val words = text.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        val wordCount      = words.size
        val charCount      = text.length
        val charNoSpaces   = text.replace(Regex("\\s"), "").length
        val paragraphs     = text.split(Regex("\\n\\s*\\n"))
            .filter { it.isNotBlank() }
            .size
        val sentences      = splitSentences(text).size
        val avgWordsPerSentence = if (sentences > 0) wordCount / sentences else 0
        val readingMinutes = wordCount / 200   // 200 wpm average reading speed
        val readingSeconds = (wordCount % 200) * 60 / 200

        val uniqueWords = words
            .map { it.lowercase().replace(Regex("[^a-zA-Z]"), "") }
            .filter { it.length > 2 }
            .toSet()
            .size

        val readingTime = when {
            readingMinutes == 0 -> "Less than 1 minute"
            readingMinutes == 1 -> "About 1 minute"
            else                -> "About $readingMinutes minutes"
        }

        return """
Document Statistics
───────────────────
Words:               $wordCount
Characters (total):  $charCount
Characters (no spaces): $charNoSpaces
Unique words:        $uniqueWords
Sentences:           $sentences
Paragraphs:          $paragraphs
Avg words/sentence:  $avgWordsPerSentence
Estimated reading time: $readingTime
        """.trimIndent()
    }

    // ─────────────────────────────────────────────────────────────────
    // PRIVATE HELPERS
    // ─────────────────────────────────────────────────────────────────

    /**
     * Splits text into sentences by looking for ". ", "! ", "? "
     * followed by a capital letter. Ignores very short fragments.
     */
    private fun splitSentences(text: String): List<String> {
        return text
            .replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?])\\s+(?=[A-Z])"))
            .map { it.trim() }
            .filter { it.length > 20 }
    }

    /**
     * Builds a word frequency map, ignoring stop words and short words.
     * Used by getKeyPoints() and getBulletSummary() for sentence scoring.
     */
    private fun buildFrequencyMap(text: String): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        text.lowercase()
            .split(Regex("[^a-zA-Z]+"))
            .filter { it.length > 3 && it !in STOP_WORDS }
            .forEach { map[it] = (map[it] ?: 0) + 1 }
        return map
    }

    /**
     * Extracts a few words of surrounding context for a regex match.
     * Used by getImportantNumbers() so results read like:
     *   "$1,200 — total budget allocated for"
     * instead of just "$1,200" with no context.
     */
    private fun extractContext(
        text: String,
        range: IntRange,
        wordsBefore: Int
    ): String {
        val before = text.substring(0, range.first)
            .split(Regex("\\s+"))
            .takeLast(wordsBefore)
            .joinToString(" ")
            .trim()

        val after = text.substring(range.last + 1)
            .split(Regex("\\s+"))
            .drop(1)
            .take(3)
            .joinToString(" ")
            .trim()

        return buildString {
            if (before.isNotBlank()) append("…$before ")
            if (after.isNotBlank()) append(after)
        }.trim().ifBlank { "in document" }
    }

    private val STOP_WORDS = setOf(
        "a", "an", "the", "and", "or", "but", "in", "on", "at", "to",
        "for", "of", "with", "by", "from", "is", "are", "was", "were",
        "be", "been", "have", "has", "had", "this", "that", "these",
        "those", "it", "its", "we", "you", "he", "she", "they", "them",
        "will", "would", "could", "should", "not", "also", "just", "can",
        "all", "more", "one", "than", "then", "into", "about", "their"
    )
}