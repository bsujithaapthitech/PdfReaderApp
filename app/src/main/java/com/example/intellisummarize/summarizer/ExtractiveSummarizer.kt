package com.example.intellisummarize.summarizer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ExtractiveSummarizer : Summarizer {

    private val stopWords = setOf(
        "a", "an", "the", "and", "or", "but", "in", "on", "at", "to",
        "for", "of", "with", "by", "from", "is", "are", "was", "were",
        "be", "been", "being", "have", "has", "had", "do", "does", "did",
        "will", "would", "could", "should", "may", "might", "shall",
        "this", "that", "these", "those", "it", "its", "i", "we", "you",
        "he", "she", "they", "them", "their", "our", "your", "his", "her",
        "as", "if", "so", "not", "no", "up", "out", "about", "into",
        "then", "than", "also", "just", "can", "all", "more", "one",
        "any", "each", "every", "such", "own", "too", "very", "only",
        "same", "other", "some", "new", "now", "way", "use", "used",
        "using", "make", "made", "like", "get", "got", "see", "say",
        "said", "come", "came", "take", "took", "well", "back", "much",
        "many", "over", "after", "before", "between", "under", "through",
        "during", "without", "within", "along", "following", "across",
        "behind", "beyond", "plus", "except", "since", "until", "upon"
    )

    override suspend fun summarize(text: String, onProgress: (String) -> Unit): String =
        withContext(Dispatchers.Default) {
            onProgress("Analyzing document structure…")

            val totalWords = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val totalWordCount = totalWords.size

            if (totalWordCount < 50) {
                throw Exception("Text too short to explain ($totalWordCount words). Need at least 50 words.")
            }

            // Estimate page count
            val pageRegexCount = Regex("--- Page \\d+ ---").findAll(text).count()
            val estimatedPageCount = if (pageRegexCount > 0) pageRegexCount else {
                (((totalWordCount / 350.0) + 0.5).toInt()).coerceAtLeast(1)
            }

            // Determine target maximum word limit dynamically based on page count
            val maxWords = when {
                estimatedPageCount <= 1 -> 200
                estimatedPageCount <= 5 -> {
                    val p = (estimatedPageCount - 1).toDouble() / 4.0
                    (200 + p * (800 - 200)).toInt()
                }
                estimatedPageCount <= 10 -> {
                    val p = (estimatedPageCount - 5).toDouble() / 5.0
                    (800 + p * (2000 - 800)).toInt()
                }
                estimatedPageCount <= 20 -> {
                    val p = (estimatedPageCount - 10).toDouble() / 10.0
                    (2000 + p * (4000 - 2000)).toInt()
                }
                estimatedPageCount <= 30 -> {
                    val p = (estimatedPageCount - 20).toDouble() / 10.0
                    (4000 + p * (5000 - 4000)).toInt()
                }
                else -> {
                    // Above 30 pages: 10,000 to 21,000 words. Scaled up to 100 pages.
                    val p = (estimatedPageCount - 30).toDouble() / 70.0
                    (10000 + p * (21000 - 10000)).toInt().coerceIn(10000, 21000)
                }
            }

            // 1. Build global word frequencies
            onProgress("Building word frequency index…")
            val globalFrequencies = buildWordFrequencies(text)

            // 2. Extract top keywords (themes)
            onProgress("Identifying key themes and topics…")
            val topKeywords = globalFrequencies.entries
                .sortedByDescending { it.value }
                .take(50)
                .map { it.key }

            // 3. Classify document type
            onProgress("Classifying document type…")
            val docType = classifyDocument(text)
            val docTypeString = when (docType) {
                DocType.LEGAL -> "Legal Document / Contract"
                DocType.RESEARCH -> "Research Paper"
                DocType.TECHNICAL -> "Technical Documentation"
                DocType.BOOK -> "Book / Study Material"
                DocType.MEDICAL -> "Medical Report"
                DocType.FINANCIAL -> "Financial Report"
                DocType.GENERAL -> "General Document"
            }

            // 4. Split into sections
            onProgress("Splitting document into logical sections…")
            val wordsPerSection = when {
                maxWords <= 200 -> totalWordCount
                maxWords <= 800 -> 1000
                maxWords <= 2000 -> 1200
                else -> 1500
            }

            val sections = mutableListOf<String>()
            var i = 0
            while (i < totalWords.size) {
                val end = (i + wordsPerSection).coerceAtMost(totalWords.size)
                sections.add(totalWords.subList(i, end).joinToString(" "))
                i += wordsPerSection
            }
            val totalSections = sections.size

            // 5. For each section, extract top sentences
            onProgress("Extracting key information from $totalSections sections…")
            val maxSectionSentences = when {
                maxWords <= 200 -> 0
                maxWords <= 800 -> 1
                maxWords <= 2000 -> 2
                maxWords <= 5000 -> 5
                else -> 15
            }

            val sectionAnalyses = if (maxSectionSentences > 0) {
                sections.mapIndexed { index, sectionText ->
                    onProgress("Analyzing section ${index + 1} of $totalSections…")
                    analyzeSection(sectionText, globalFrequencies, totalWordCount, maxSectionSentences)
                }
            } else emptyList()

            // 6. Extract all sentences globally for the executive overview
            onProgress("Generating executive overview…")
            val allSentences = splitIntoSentences(text)
            val allScores = scoreSentences(allSentences, globalFrequencies)
            
            val overviewSentenceCount = when {
                maxWords <= 200 -> 3
                maxWords <= 800 -> 6
                maxWords <= 2000 -> 10
                maxWords <= 5000 -> 15
                else -> (allSentences.size * 0.02).toInt().coerceIn(15, 25)
            }
            val overviewSentences = selectTopSentences(allSentences, allScores, overviewSentenceCount)

            // 7. Build comprehensive output
            onProgress("Building comprehensive explanation…")
            val sb = StringBuilder()

            if (maxWords <= 200) {
                // VERY SHORT FORMAT (1 Page -> Max 200 words)
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("WHAT THIS DOCUMENT IS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("Document Type: $docTypeString")
                sb.appendLine("Total Words: ${formatNumber(totalWordCount)}")
                sb.appendLine()
                sb.appendLine("Purpose & Takeaways:")
                overviewSentences.forEach { sentence ->
                    sb.appendLine("• $sentence")
                    sb.appendLine()
                }
            } else if (maxWords <= 800) {
                // SHORT FORMAT (5 Pages -> Max 800 words)
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("WHAT THIS DOCUMENT IS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("Document Type: $docTypeString")
                sb.appendLine("Total Pages (Est.): $estimatedPageCount")
                sb.appendLine("Total Words: ${formatNumber(totalWordCount)}")
                sb.appendLine()
                sb.appendLine("Purpose:")
                sb.appendLine(overviewSentences.take(2).joinToString(" "))
                sb.appendLine()

                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("EXECUTIVE EXPLANATION")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                overviewSentences.forEachIndexed { idx, sentence ->
                    sb.appendLine("${idx + 1}. $sentence")
                    sb.appendLine()
                }

                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("KEY THEMES & TOPICS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("Key themes discussed: ${topKeywords.take(8).joinToString(", ") { it.replaceFirstChar { c -> c.uppercase() } }}.")
                sb.appendLine()
            } else if (maxWords <= 2000) {
                // MEDIUM FORMAT (10 Pages -> Max 2000 words)
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("WHAT THIS DOCUMENT IS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("Document Type: $docTypeString")
                sb.appendLine("Total Pages (Est.): $estimatedPageCount")
                sb.appendLine("Total Words: ${formatNumber(totalWordCount)}")
                sb.appendLine()
                sb.appendLine("Purpose:")
                sb.appendLine(overviewSentences.take(2).joinToString(" "))
                sb.appendLine()

                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("EXECUTIVE EXPLANATION")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                overviewSentences.forEachIndexed { idx, sentence ->
                    sb.appendLine("${idx + 1}. $sentence")
                    sb.appendLine()
                }

                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("KEY THEMES AND TOPICS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                val themesCount = 10
                val topThemes = topKeywords.take(themesCount)
                topThemes.forEachIndexed { idx, keyword ->
                    val freq = globalFrequencies[keyword] ?: 0
                    sb.appendLine("${idx + 1}. ${keyword.replaceFirstChar { it.uppercase() }} — Appears $freq times")
                }
                sb.appendLine()

                // Document type specific sections, but with max 3 items
                appendDocTypeSpecificSections(sb, docType, allSentences, allScores, globalFrequencies, topKeywords, maxItems = 3)

                // Brief section breakdown
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("DETAILED SECTION BREAKDOWN")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sectionAnalyses.forEachIndexed { index, analysis ->
                    sb.appendLine("Section ${index + 1} of $totalSections: Topics related to ${analysis.topTerms.take(3).joinToString(", ")}")
                    analysis.topSentences.forEach { sentence ->
                        sb.appendLine("• $sentence")
                    }
                    sb.appendLine()
                }
            } else {
                // LARGE FORMAT (20-30+ Pages -> Max 4000 to 21000 words)
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("WHAT THIS DOCUMENT IS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("Document Type: $docTypeString")
                sb.appendLine("Total Pages (Est.): $estimatedPageCount")
                sb.appendLine("Total Words: ${formatNumber(totalWordCount)}")
                sb.appendLine("Total Sections Analyzed: $totalSections")
                sb.appendLine("Total Sentences Detected: ${allSentences.size}")
                sb.appendLine()

                sb.appendLine("Purpose:")
                sb.appendLine(overviewSentences.take(2).joinToString(" "))
                sb.appendLine()

                sb.appendLine("Main Objective:")
                if (overviewSentences.size > 2) {
                    sb.appendLine(overviewSentences.subList(2, overviewSentences.size.coerceAtMost(5)).joinToString(" "))
                } else {
                    sb.appendLine("This document presents detailed information, analysis, and discussion on its core subject matter.")
                }
                sb.appendLine()

                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("EXECUTIVE EXPLANATION")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("The following is a high-level explanation of what this document communicates. These are the most significant sentences extracted from the entire document, selected based on their relevance to the document's core themes and topics.")
                sb.appendLine()
                overviewSentences.forEachIndexed { idx, sentence ->
                    sb.appendLine("${idx + 1}. $sentence")
                    sb.appendLine()
                }

                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("KEY THEMES AND TOPICS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("The document revolves around the following key themes, identified by analyzing the frequency and distribution of important terms throughout the text:")
                sb.appendLine()

                val themesCount = if (maxWords <= 5000) 12 else 20
                val topThemes = topKeywords.take(themesCount)
                topThemes.forEachIndexed { idx, keyword ->
                    val freq = globalFrequencies[keyword] ?: 0
                    val percentage = if (totalWordCount > 0) (freq.toDouble() / totalWordCount * 100) else 0.0
                    sb.appendLine("${idx + 1}. ${keyword.replaceFirstChar { it.uppercase() }} — Appears $freq times (${String.format("%.2f", percentage)}% of the document)")
                }
                sb.appendLine()

                sb.appendLine("These keywords indicate that the document primarily focuses on topics related to ${topThemes.take(5).joinToString(", ") { it.replaceFirstChar { c -> c.uppercase() } }}. The recurring use of these terms suggests that they are central to the document's message and purpose.")
                sb.appendLine()

                // Document-type specific sections
                val maxDocTypeItems = if (maxWords <= 5000) 6 else 20
                appendDocTypeSpecificSections(sb, docType, allSentences, allScores, globalFrequencies, topKeywords, maxDocTypeItems)

                // Important Info
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("IMPORTANT INFORMATION EXTRACTED")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("The following points represent the most critical information found in the document. Each point has been selected because it contains high-frequency domain-specific terms that indicate importance:")
                sb.appendLine()

                val importantCount = if (maxWords <= 5000) 15 else (allSentences.size * 0.05).toInt().coerceIn(10, 50)
                val importantSentences = selectTopSentences(allSentences, allScores, importantCount)
                val additionalImportant = importantSentences.filter { it !in overviewSentences }
                additionalImportant.forEachIndexed { idx, sentence ->
                    sb.appendLine("• $sentence")
                    sb.appendLine()
                }

                // Critical Points
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("CRITICAL POINTS — DO NOT MISS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("These are the highest-scored sentences in the entire document. They contain the densest concentration of important terms and represent the absolute core of what this document is trying to communicate:")
                sb.appendLine()

                val criticalCount = if (maxWords <= 5000) 5 else (allSentences.size * 0.01).toInt().coerceIn(5, 15)
                val criticalSentences = allScores
                    .mapIndexed { idx, score -> Pair(idx, score) }
                    .sortedByDescending { it.second }
                    .take(criticalCount)
                    .sortedBy { it.first }
                    .map { allSentences[it.first] }

                criticalSentences.forEachIndexed { idx, sentence ->
                    sb.appendLine("⚠ ${idx + 1}. $sentence")
                    sb.appendLine()
                }

                // Detailed Breakdown
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("DETAILED SECTION-BY-SECTION BREAKDOWN")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("The entire document has been divided into $totalSections logical sections of approximately ${formatNumber(wordsPerSection)} words each. Below is a comprehensive analysis of each section, including the most important sentences and the key topics discussed.")
                sb.appendLine()

                sectionAnalyses.forEachIndexed { index, analysis ->
                    sb.appendLine("───────────────────────────────────────")
                    sb.appendLine("SECTION ${index + 1} OF $totalSections")
                    sb.appendLine("(Words ${formatNumber(index * wordsPerSection + 1)} — ${formatNumber(((index + 1) * wordsPerSection).coerceAtMost(totalWordCount))})")
                    sb.appendLine("───────────────────────────────────────")
                    sb.appendLine()

                    sb.appendLine("Key topics in this section: ${analysis.topTerms.take(6).joinToString(", ") { it.replaceFirstChar { c -> c.uppercase() } }}")
                    sb.appendLine()

                    sb.appendLine("What this section discusses:")
                    sb.appendLine()
                    analysis.topSentences.forEachIndexed { sentIdx, sentence ->
                        sb.appendLine("${sentIdx + 1}. $sentence")
                        sb.appendLine()
                    }

                    sb.appendLine("Section Analysis:")
                    sb.appendLine("This section of the document focuses on ${analysis.topTerms.take(3).joinToString(" and ") { it.replaceFirstChar { c -> c.uppercase() } }}. " +
                        "It contains ${analysis.sentenceCount} sentences and ${formatNumber(analysis.wordCount)} words. " +
                        "The key terms used in this section (${analysis.topTerms.take(5).joinToString(", ")}) suggest that it covers " +
                        "${if (index == 0) "introductory material and foundational concepts" else if (index == totalSections - 1) "concluding remarks and final observations" else "detailed discussion and analysis of the subject matter"}.")
                    sb.appendLine()
                }

                // Takeaways
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("THINGS YOU SHOULD UNDERSTAND")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("After reading this explanation, here are the key takeaways you should understand about this document:")
                sb.appendLine()

                val takeawayCount = if (maxWords <= 5000) 5 else 10
                val takeawayTerms = topKeywords.take(takeawayCount)
                takeawayTerms.forEachIndexed { idx, term ->
                    val freq = globalFrequencies[term] ?: 0
                    sb.appendLine("${idx + 1}. The concept of \"${term.replaceFirstChar { it.uppercase() }}\" is central to this document, appearing $freq times across the text. This indicates that understanding ${term} is essential to grasping the document's core message.")
                    sb.appendLine()
                }

                sb.appendLine("Overall, this is a ${docTypeString.lowercase()} containing ${formatNumber(totalWordCount)} words organized across $totalSections major sections. " +
                    "The document's primary focus is on ${topKeywords.take(3).joinToString(", ") { it.replaceFirstChar { c -> c.uppercase() } }}, " +
                    "and it provides ${if (totalWordCount > 50000) "extensive and thorough" else if (totalWordCount > 10000) "detailed" else "concise"} coverage of these subjects.")
                sb.appendLine()

                // Statistics
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine("DOCUMENT STATISTICS")
                sb.appendLine("═══════════════════════════════════════")
                sb.appendLine()
                sb.appendLine("Total Words:              ${formatNumber(totalWordCount)}")
                sb.appendLine("Total Sentences:          ${formatNumber(allSentences.size)}")
                sb.appendLine("Total Sections Analyzed:  $totalSections")
                sb.appendLine("Unique Meaningful Words:  ${formatNumber(globalFrequencies.size)}")
                sb.appendLine("Average Words/Sentence:   ${if (allSentences.isNotEmpty()) totalWordCount / allSentences.size else 0}")
                sb.appendLine("Document Type:            $docTypeString")
                sb.appendLine()
                sb.appendLine("Top 30 Most Frequent Terms:")
                sb.appendLine()
                topKeywords.take(30).forEachIndexed { idx, keyword ->
                    val freq = globalFrequencies[keyword] ?: 0
                    sb.appendLine("  ${String.format("%2d", idx + 1)}. ${String.format("%-25s", keyword.replaceFirstChar { it.uppercase() })} — $freq occurrences")
                }
                sb.appendLine()
            }

            // ── HARD CAP: Dynamic word cap based on page count ──────
            val result = sb.toString()
            val resultWords = result.split(Regex("\\s+"))
            if (resultWords.size > maxWords) {
                resultWords.take(maxWords).joinToString(" ") +
                    "\n\n[Explanation capped at $maxWords words ($estimatedPageCount Pages)]"
            } else {
                result
            }
        }

    private data class SectionAnalysis(
        val topSentences: List<String>,
        val topTerms: List<String>,
        val wordCount: Int,
        val sentenceCount: Int
    )

    private fun analyzeSection(
        sectionText: String,
        globalFrequencies: Map<String, Int>,
        totalWordCount: Int,
        maxSentences: Int
    ): SectionAnalysis {
        val sentences = splitIntoSentences(sectionText)
        val scores = scoreSentences(sentences, globalFrequencies)
        val wordCount = sectionText.trim().split(Regex("\\s+")).size

        val extractCount = (sentences.size * 0.20).toInt().coerceIn(1, maxSentences)
        val topSentences = selectTopSentences(sentences, scores, extractCount)

        val localFreq = buildWordFrequencies(sectionText)
        val topTerms = localFreq.entries
            .sortedByDescending { it.value }
            .take(10)
            .map { it.key }

        return SectionAnalysis(
            topSentences = topSentences,
            topTerms = topTerms,
            wordCount = wordCount,
            sentenceCount = sentences.size
        )
    }

    private fun appendDocTypeSpecificSections(
        sb: StringBuilder,
        docType: DocType,
        allSentences: List<String>,
        allScores: List<Double>,
        globalFrequencies: Map<String, Int>,
        topKeywords: List<String>,
        maxItems: Int
    ) {
        when (docType) {
            DocType.LEGAL -> {
                appendFilteredSection(sb, "PARTIES INVOLVED", allSentences, listOf("party", "parties", "between", "tenant", "landlord", "employer", "employee", "company", "organization", "corporation", "firm", "agent", "representative"), maxItems)
                appendFilteredSection(sb, "RIGHTS AND ENTITLEMENTS", allSentences, listOf("right", "rights", "entitled", "allow", "permits", "permission", "grant", "authorize", "freedom"), maxItems)
                appendFilteredSection(sb, "RESPONSIBILITIES AND OBLIGATIONS", allSentences, listOf("must", "shall", "obligated", "responsible", "obligation", "duty", "agree", "comply", "required", "requirement"), maxItems)
                appendFilteredSection(sb, "RISKS AND LIABILITIES", allSentences, listOf("risk", "liability", "liable", "indemnify", "indemnification", "damages", "waiver", "negligence", "breach"), maxItems)
                appendFilteredSection(sb, "FINANCIAL OBLIGATIONS", allSentences, listOf("fee", "penalty", "payment", "dollar", "charge", "cost", "price", "rate", "compensation", "salary", "wage", "amount", "sum", "deposit"), maxItems)
                appendFilteredSection(sb, "TERMINATION CONDITIONS", allSentences, listOf("terminate", "termination", "expiration", "cancel", "cancellation", "revoke", "end", "expire", "notice period", "withdrawal"), maxItems)
                appendFilteredSection(sb, "IMPORTANT CLAUSES", allSentences, listOf("clause", "provision", "section", "article", "paragraph", "amendment", "modification", "supplement"), maxItems)
            }
            DocType.RESEARCH -> {
                appendFilteredSection(sb, "RESEARCH GOALS AND OBJECTIVES", allSentences, listOf("goal", "aim", "objective", "hypothesis", "purpose", "investigate", "examine", "explore", "determine", "assess"), maxItems)
                appendFilteredSection(sb, "METHODOLOGY AND APPROACH", allSentences, listOf("method", "methodology", "approach", "experiment", "participants", "dataset", "sample", "survey", "procedure", "protocol", "technique", "instrument"), maxItems)
                appendFilteredSection(sb, "KEY FINDINGS", allSentences, listOf("find", "finding", "found", "discover", "reveal", "show", "demonstrate", "indicate", "suggest", "evidence"), maxItems)
                appendFilteredSection(sb, "RESULTS AND DATA", allSentences, listOf("result", "data", "increase", "decrease", "significant", "performance", "metric", "statistic", "correlation", "regression", "p-value", "confidence"), maxItems)
                appendFilteredSection(sb, "LIMITATIONS", allSentences, listOf("limit", "limitation", "bias", "constraint", "restriction", "challenge", "difficulty", "shortcoming", "weakness", "future work"), maxItems)
                appendFilteredSection(sb, "REAL-WORLD SIGNIFICANCE", allSentences, listOf("significance", "impact", "implication", "application", "practical", "industry", "society", "contribution", "benefit", "advancement"), maxItems)
            }
            DocType.TECHNICAL -> {
                appendFilteredSection(sb, "CORE CONCEPTS AND DEFINITIONS", allSentences, listOf("concept", "define", "definition", "term", "feature", "principle", "fundamental", "basic", "overview"), maxItems)
                appendFilteredSection(sb, "ARCHITECTURE AND DESIGN", allSentences, listOf("architecture", "component", "structure", "design", "module", "system", "layer", "pattern", "framework", "infrastructure"), maxItems)
                appendFilteredSection(sb, "TECHNICAL WORKFLOW AND PROCESSES", allSentences, listOf("workflow", "process", "pipeline", "flow", "step", "sequence", "procedure", "operation", "execution", "implementation"), maxItems)
                appendFilteredSection(sb, "EXAMPLES AND CONFIGURATIONS", allSentences, listOf("example", "sample", "code", "configuration", "tutorial", "snippet", "demonstration", "illustration", "template"), maxItems)
                appendFilteredSection(sb, "PRACTICAL APPLICATIONS", allSentences, listOf("application", "use case", "integrate", "deploy", "production", "real-world", "scenario", "solution"), maxItems)
            }
            DocType.BOOK -> {
                appendFilteredSection(sb, "CORE CONCEPTS AND THEMES", allSentences, listOf("concept", "theme", "idea", "theory", "principle", "foundation", "fundamental", "basis"), maxItems)
                appendFilteredSection(sb, "KEY LESSONS AND TAKEAWAYS", allSentences, listOf("lesson", "takeaway", "learn", "moral", "insight", "wisdom", "conclusion", "understand"), maxItems)
                appendFilteredSection(sb, "EXAMPLES AND ILLUSTRATIONS", allSentences, listOf("example", "illustration", "scenario", "case", "instance", "story", "anecdote", "demonstrate"), maxItems)
                appendFilteredSection(sb, "DEFINITIONS AND FORMULAS", allSentences, listOf("formula", "definition", "define", "equation", "theorem", "proof", "axiom", "postulate", "corollary", "calculate"), maxItems)
                appendFilteredSection(sb, "STUDY NOTES", allSentences, listOf("important", "note", "remember", "key point", "essential", "critical", "significant", "notable", "crucial"), maxItems)
            }
            DocType.MEDICAL -> {
                appendFilteredSection(sb, "DIAGNOSIS AND CONDITIONS", allSentences, listOf("diagnosis", "condition", "disease", "disorder", "symptom", "syndrome", "pathology", "clinical", "patient"), maxItems)
                appendFilteredSection(sb, "TREATMENT AND PROCEDURES", allSentences, listOf("treatment", "therapy", "procedure", "medication", "drug", "dose", "surgery", "intervention", "protocol"), maxItems)
                appendFilteredSection(sb, "RESULTS AND OBSERVATIONS", allSentences, listOf("result", "finding", "observation", "outcome", "prognosis", "recovery", "improvement", "response"), maxItems)
                appendFilteredSection(sb, "RECOMMENDATIONS", allSentences, listOf("recommend", "recommendation", "advise", "suggest", "guideline", "follow-up", "monitor", "prescribe"), maxItems)
            }
            DocType.FINANCIAL -> {
                appendFilteredSection(sb, "FINANCIAL PERFORMANCE", allSentences, listOf("revenue", "profit", "loss", "income", "earnings", "margin", "growth", "decline", "return"), maxItems)
                appendFilteredSection(sb, "ASSETS AND LIABILITIES", allSentences, listOf("asset", "liability", "equity", "debt", "capital", "balance", "net worth", "investment"), maxItems)
                appendFilteredSection(sb, "RISKS AND OUTLOOK", allSentences, listOf("risk", "outlook", "forecast", "projection", "estimate", "uncertainty", "challenge", "opportunity"), maxItems)
                appendFilteredSection(sb, "KEY METRICS", allSentences, listOf("ratio", "metric", "percentage", "rate", "index", "benchmark", "indicator", "measure"), maxItems)
            }
            DocType.GENERAL -> {
                appendFilteredSection(sb, "KEY INFORMATION", allSentences, listOf("important", "key", "significant", "main", "primary", "essential", "central", "core", "fundamental"), maxItems)
                appendFilteredSection(sb, "DETAILED POINTS", allSentences, listOf("detail", "specific", "particular", "point", "aspect", "element", "factor", "consideration"), maxItems)
                appendFilteredSection(sb, "CONCLUSIONS AND OUTCOMES", allSentences, listOf("conclusion", "outcome", "result", "summary", "therefore", "consequently", "thus", "hence", "overall"), maxItems)
            }
        }
    }

    private fun appendFilteredSection(
        sb: StringBuilder,
        title: String,
        allSentences: List<String>,
        keywords: List<String>,
        maxItems: Int
    ) {
        val matching = allSentences.filter { sentence ->
            val lower = sentence.lowercase()
            keywords.any { lower.contains(it) }
        }.distinct().take(maxItems)

        if (matching.isNotEmpty()) {
            sb.appendLine("═══════════════════════════════════════")
            sb.appendLine(title)
            sb.appendLine("═══════════════════════════════════════")
            sb.appendLine()
            sb.appendLine("The following points from the document are related to $title:")
            sb.appendLine()
            matching.forEachIndexed { idx, sentence ->
                sb.appendLine("${idx + 1}. $sentence")
                sb.appendLine()
            }
        }
    }

    private fun splitIntoSentences(text: String): List<String> {
        val raw = text
            .replace(Regex("\\s+"), " ")
            .trim()

        val sentences = raw.split(Regex("(?<=[.!?])\\s+(?=[A-Z])"))

        return sentences
            .map { it.trim() }
            .filter { it.length >= 30 }
    }

    private fun buildWordFrequencies(text: String): Map<String, Int> {
        val frequencies = mutableMapOf<String, Int>()

        text.lowercase()
            .split(Regex("[^a-zA-Z]+"))
            .filter { word ->
                word.length >= 3 && word !in stopWords
            }
            .forEach { word ->
                frequencies[word] = (frequencies[word] ?: 0) + 1
            }

        return frequencies
    }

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

            totalScore.toDouble() / words.size
        }
    }

    private fun selectTopSentences(
        sentences: List<String>,
        scores: List<Double>,
        count: Int
    ): List<String> {
        val rankedIndices = scores
            .mapIndexed { index, score -> Pair(index, score) }
            .sortedByDescending { it.second }
            .take(count)
            .map { it.first }
            .sorted()

        return rankedIndices.map { index -> sentences[index] }
    }

    private enum class DocType {
        LEGAL, RESEARCH, TECHNICAL, BOOK, MEDICAL, FINANCIAL, GENERAL
    }

    private fun classifyDocument(text: String): DocType {
        val lower = text.lowercase()

        data class TypeScore(val type: DocType, val keywords: List<String>)

        val types = listOf(
            TypeScore(DocType.LEGAL, listOf(
                "agreement", "contract", "parties", "hereby", "indemnification",
                "liability", "termination", "tenant", "landlord", "employer",
                "employee", "terms of service", "lease", "clause", "governing law",
                "plaintiff", "defendant", "court", "jurisdiction", "arbitration"
            )),
            TypeScore(DocType.RESEARCH, listOf(
                "abstract", "introduction", "methodology", "methods", "results",
                "discussion", "references", "conclusions", "et al.", "hypothesis",
                "experiment", "data analysis", "dataset", "peer review", "literature review"
            )),
            TypeScore(DocType.TECHNICAL, listOf(
                "architecture", "api", "function", "workflow", "developer",
                "sdk", "installation", "configuration", "database", "endpoint",
                "git", "dependency", "compiler", "runtime", "interface",
                "server", "client", "protocol", "module"
            )),
            TypeScore(DocType.BOOK, listOf(
                "chapter", "exercise", "lesson", "theorem", "proof", "definition",
                "formula", "study guide", "student", "homework", "textbook",
                "curriculum", "syllabus", "lecture", "examination"
            )),
            TypeScore(DocType.MEDICAL, listOf(
                "patient", "diagnosis", "treatment", "clinical", "symptoms",
                "prescription", "medication", "therapy", "prognosis", "pathology",
                "disease", "surgery", "dosage", "medical history"
            )),
            TypeScore(DocType.FINANCIAL, listOf(
                "revenue", "profit", "balance sheet", "income statement", "cash flow",
                "assets", "liabilities", "equity", "dividend", "fiscal",
                "quarterly", "annual report", "shareholder", "investment", "portfolio"
            ))
        )

        val scores = types.map { typeScore ->
            typeScore.type to typeScore.keywords.count { lower.contains(it) }
        }

        val best = scores.maxByOrNull { it.second }
        return if (best != null && best.second > 0) best.first else DocType.GENERAL
    }

    private fun formatNumber(n: Int): String {
        return String.format("%,d", n)
    }
}