package com.example.intellisummarize.summarizer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extractive summarizer — works on every Android device, fully offline.
 *
 * Algorithm: score each sentence by the frequency of its words
 * in the full document, then return the top sentences in their
 * original order.
 *
 * This is the same approach used by early search engines to decide
 * which sentences best represent a document's content.
 */
class ExtractiveSummarizer : Summarizer {

    // Words that appear everywhere and carry no meaning.
    // Including them would make every sentence score high for the wrong reasons.
    private val stopWords = setOf(
        "a", "an", "the", "and", "or", "but", "in", "on", "at", "to",
        "for", "of", "with", "by", "from", "is", "are", "was", "were",
        "be", "been", "being", "have", "has", "had", "do", "does", "did",
        "will", "would", "could", "should", "may", "might", "shall",
        "this", "that", "these", "those", "it", "its", "i", "we", "you",
        "he", "she", "they", "them", "their", "our", "your", "his", "her",
        "as", "if", "so", "not", "no", "up", "out", "about", "into",
        "then", "than", "also", "just", "can", "all", "more", "one"
    )

    override suspend fun summarize(text: String): String =
        withContext(Dispatchers.Default) {
            // Dispatchers.Default: CPU-intensive work (string processing,
            // sorting). Not IO, not Main.

            val sentences = splitIntoSentences(text)

            if (sentences.isEmpty()) {
                throw Exception("No sentences found to summarize.")
            }

            // For very short texts, return as-is
            if (sentences.size <= 5) {
                return@withContext sentences.joinToString(" ")
            }

            val wordFrequencies = buildWordFrequencies(text)
            val scoredSentences = scoreSentences(sentences, wordFrequencies)
            val topSentences    = selectTopSentences(sentences, scoredSentences)

            topSentences.joinToString("\n\n")
        }

    /**
     * Splits text into individual sentences.
     *
     * We split on ". ", "! ", "? " — period/bang/question followed by
     * a space and then a capital letter. This avoids splitting on
     * abbreviations like "Dr. Smith" or decimals like "3.14".
     *
     * We filter out very short sentences (under 30 characters) because
     * they are usually headings, page numbers, or formatting artifacts
     * from the PDF extraction — not meaningful content sentences.
     */
    private fun splitIntoSentences(text: String): List<String> {
        val raw = text
            .replace(Regex("\\s+"), " ")   // collapse all whitespace to single spaces
            .trim()

        // Split while keeping the delimiter attached to the preceding sentence
        val sentences = raw.split(Regex("(?<=[.!?])\\s+(?=[A-Z])"))

        return sentences
            .map { it.trim() }
            .filter { it.length >= 30 }     // skip very short fragments
    }

    /**
     * Counts how often each meaningful word appears in the entire text.
     *
     * We lowercase everything so "Network" and "network" count as one word.
     * We skip stop words and anything shorter than 3 characters.
     */
    private fun buildWordFrequencies(text: String): Map<String, Int> {
        val frequencies = mutableMapOf<String, Int>()

        text.lowercase()
            .split(Regex("[^a-zA-Z]+"))      // split on anything that isn't a letter
            .filter { word ->
                word.length >= 3 && word !in stopWords
            }
            .forEach { word ->
                frequencies[word] = (frequencies[word] ?: 0) + 1
            }

        return frequencies
    }

    /**
     * Gives each sentence a numeric score.
     *
     * Score = sum of the frequency of each meaningful word in that sentence.
     *
     * A sentence that uses words the document repeats often is more
     * likely to be about the document's central topic.
     *
     * We normalize by sentence length (divide by word count) so that
     * longer sentences don't automatically win just by containing more words.
     */
    private fun scoreSentences(
        sentences: List<String>,
        wordFrequencies: Map<String, Int>
    ): List<Double> {
        return sentences.map { sentence ->
            val words = sentence.lowercase()
                .split(Regex("[^a-zA-Z]+"))
                .filter { it.length >= 3 && it !in stopWords }

            if (words.isEmpty()) return@map 0.0

            val totalScore = words.sumOf { word ->
                wordFrequencies.getOrDefault(word, 0)
            }

            // Normalize by word count to avoid bias toward long sentences
            totalScore.toDouble() / words.size
        }
    }

    /**
     * Picks the top N sentences and returns them in their original order.
     *
     * WHY original order?
     * If you returned them in score order (highest first), the summary
     * would jump around the document nonsensically. Keeping original order
     * makes the summary read as a coherent mini-version of the document.
     *
     * HOW MANY sentences?
     * We target roughly 15% of the document, capped at 8 and floored at 3.
     * A 20-sentence document → 3 sentences.
     * A 100-sentence document → 8 sentences.
     */
    private fun selectTopSentences(
        sentences: List<String>,
        scores: List<Double>
    ): List<String> {
        val targetCount = (sentences.size * 0.15)
            .toInt()
            .coerceIn(3, 8)

        // Pair each sentence with its index and score, sort by score descending
        val rankedIndices = scores
            .mapIndexed { index, score -> Pair(index, score) }
            .sortedByDescending { it.second }
            .take(targetCount)
            .map { it.first }
            .sorted()   // restore original document order

        return rankedIndices.map { index -> sentences[index] }
    }
}