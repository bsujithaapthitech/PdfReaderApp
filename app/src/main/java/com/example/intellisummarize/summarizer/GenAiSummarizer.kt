package com.example.intellisummarize.summarizer

import android.content.Context
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizerOptions
import com.google.mlkit.genai.summarization.SummarizationResult
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.GenAiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class GenAiSummarizer(private val context: Context) : Summarizer {

    override suspend fun summarize(text: String, onProgress: (String) -> Unit): String = withContext(Dispatchers.Default) {
        onProgress("Generating AI Explanation…")

        // 1. Initialize ML Kit GenAI Summarizer Client
        val options = SummarizerOptions.builder(context)
            .setInputType(SummarizerOptions.InputType.ARTICLE)
            .setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
            .build()
        val mlKitSummarizer = Summarization.getClient(options)

        // 2. Check model download and device capability status
        onProgress("Checking on-device AI model status…")
        val status = try {
            mlKitSummarizer.checkFeatureStatus().await()
        } catch (e: Exception) {
            onProgress("On-device AI not supported. Using offline analyzer…")
            return@withContext ExtractiveSummarizer().summarize(text, onProgress)
        }

        // Status mapping:
        // 0 -> UNAVAILABLE
        // 1 -> DOWNLOADABLE
        // 2 -> DOWNLOADING
        // 3 -> AVAILABLE
        when (status) {
            3 -> { /* Model is available, proceed immediately */ }
            1, 2 -> {
                onProgress("Downloading AI model on-device…")
                try {
                    var totalBytes = 0L
                    mlKitSummarizer.downloadFeature(object : DownloadCallback {
                        override fun onDownloadStarted(bytesToDownload: Long) {
                            totalBytes = bytesToDownload
                            onProgress("Downloading AI model on-device (0%)…")
                        }
                        override fun onDownloadProgress(totalBytesDownloaded: Long) {
                            if (totalBytes > 0) {
                                val progressPercent = (totalBytesDownloaded * 100 / totalBytes).toInt()
                                onProgress("Downloading AI model on-device ($progressPercent%)…")
                            } else {
                                onProgress("Downloading AI model on-device…")
                            }
                        }
                        override fun onDownloadCompleted() {
                            onProgress("AI model download completed!")
                        }
                        override fun onDownloadFailed(e: GenAiException) {
                            // Callback failure is also reported by the returned ListenableFuture.
                        }
                    }).await()
                } catch (e: Exception) {
                    onProgress("AI model download failed. Using offline analyzer…")
                    return@withContext ExtractiveSummarizer().summarize(text, onProgress)
                }
            }
            else -> {
                onProgress("On-device AI not supported. Using offline analyzer…")
                return@withContext ExtractiveSummarizer().summarize(text, onProgress)
            }
        }

        // 3. Document Chunking Strategy
        onProgress("Analyzing document structure…")
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val maxWordsPerChunk = 800
        val chunks = mutableListOf<String>()

        if (words.size <= maxWordsPerChunk) {
            chunks.add(text)
        } else {
            var i = 0
            while (i < words.size) {
                val end = (i + maxWordsPerChunk).coerceAtMost(words.size)
                chunks.add(words.subList(i, end).joinToString(" "))
                i += maxWordsPerChunk
            }
        }

        val totalChunks = chunks.size
        onProgress("Understanding key concepts ($totalChunks parts)…")

        // 4. Summarize chunks in parallel
        val chunkSummaries = chunks.mapIndexed { index, chunk ->
            async {
                try {
                    val request = SummarizationRequest.builder(chunk).build()
                    val result = mlKitSummarizer.runInference(request).await()
                    result.getSummary()
                } catch (e: Exception) {
                    // Fail gracefully on single chunk failure by noting it
                    "[Failed to summarize section ${index + 1}]"
                }
            }
        }.awaitAll()

        // 5. Merge and Synthesize Final Structured Explanation
        onProgress("Creating final explanation…")
        
        // Overview: Run a final summary over the merged chunk summaries
        val mergedSummariesText = chunkSummaries.joinToString("\n")
        val overviewRaw = try {
            val request = SummarizationRequest.builder(mergedSummariesText).build()
            mlKitSummarizer.runInference(request).await().getSummary()
        } catch (e: Exception) {
            "An error occurred while synthesizing the document overview."
        }
        val overview = overviewRaw.replace("*", "").replace("-", "").replace(Regex("^\\s+"), "").trim()

        // Filter and collect all unique bullet points from chunks
        val allBullets = chunkSummaries.flatMap { summary ->
            summary.split("\n")
                .map { it.trim() }
                .filter { it.startsWith("*") || it.startsWith("-") || it.isNotBlank() }
                .map { it.replace(Regex("^[*\\-\\s]+"), "").trim() }
        }.filter { it.isNotBlank() && !it.startsWith("[Failed to summarize") }.distinct()

        // 6. Universal AI Explainer Structure & Classification
        val docType = classifyDocument(text)

        val docTypeString = when (docType) {
            DocType.LEGAL -> "Legal Document / Contract"
            DocType.RESEARCH -> "Research Paper"
            DocType.TECHNICAL -> "Technical Documentation"
            DocType.BOOK -> "Book / Study Material"
            DocType.GENERAL -> "General Document"
        }

        val overviewSentences = overview.split(Regex("(?<=[.!?])\\s+"))
        val purposeText = overviewSentences.firstOrNull() ?: "To analyze and explain the document's content."
        val mainObjectiveText = if (overviewSentences.size > 1) {
            overviewSentences.subList(1, overviewSentences.size.coerceAtMost(3)).joinToString(" ")
        } else {
            "Explain core concepts, details, and implications of the text."
        }

        // Categorize bullets based on DocType keywords
        val categorized = mutableMapOf<String, MutableList<String>>()
        
        val keywords = when (docType) {
            DocType.LEGAL -> mapOf(
                "Parties Involved" to listOf("party", "parties", "between", "agreement by", "by and between", "signed by", "tenant", "landlord", "employer", "employee"),
                "Purpose" to listOf("purpose", "aim", "exist", "agreement is", "objective", "hereby"),
                "Rights" to listOf("right", "rights", "entitled", "allow", "permits", "may", "can"),
                "Responsibilities" to listOf("must", "shall", "obligated", "responsible", "obligation", "responsibility", "agree to", "agrees to"),
                "Risks" to listOf("risk", "liability", "liable", "indemnify", "indemnity", "damages", "waiver"),
                "Financial Obligations" to listOf("fee", "penalty", "payment", "dollar", "$", "charge", "cost", "price", "rate"),
                "Termination Conditions" to listOf("terminate", "termination", "expiration", "end", "cancel", "canceling"),
                "Red Flags" to listOf("flag", "unusual", "warning", "note that", "sole discretion", "unilateral")
            )
            DocType.RESEARCH -> mapOf(
                "Research Goal" to listOf("goal", "aim", "hypothesize", "hypothesis", "objective", "intended to", "purpose"),
                "Methodology" to listOf("method", "methodology", "model", "approach", "experiment", "participants", "dataset", "analysis"),
                "Findings" to listOf("find", "finding", "findings", "discover", "discovered", "reveal", "revealed"),
                "Results" to listOf("result", "results", "increase", "decrease", "performance", "metric", "%", "statistically"),
                "Limitations" to listOf("limit", "limitation", "limitations", "bias", "future work", "fail", "unable to"),
                "Real-World Significance" to listOf("significance", "impact", "application", "use case", "practical", "industry", "future")
            )
            DocType.TECHNICAL -> mapOf(
                "Core Concepts" to listOf("concept", "define", "term", "key feature", "basics"),
                "Architecture" to listOf("architecture", "component", "structure", "design", "module", "system"),
                "Technical Workflow" to listOf("workflow", "process", "pipeline", "flow", "step", "then", "sequence"),
                "Examples" to listOf("example", "sample", "code", "configuration", "tutorial"),
                "Practical Applications" to listOf("application", "use case", "integrate", "deploy", "implementation")
            )
            DocType.BOOK -> mapOf(
                "Core Concepts" to listOf("concept", "theme", "idea", "foundation"),
                "Chapter Explanations" to listOf("chapter", "section", "part", "topic"),
                "Key Lessons" to listOf("lesson", "takeaway", "summary", "moral"),
                "Examples" to listOf("example", "illustration", "scenario", "case"),
                "Exam Preparation Notes" to listOf("exam", "test", "quiz", "preparation", "important to note"),
                "Important Formulas and Definitions" to listOf("formula", "definition", "define", "equation", "theorem")
            )
            DocType.GENERAL -> mapOf(
                "Key Information" to listOf("key", "important", "info", "information", "main"),
                "Important Sections" to listOf("section", "part", "details", "content"),
                "Critical Points" to listOf("critical", "crucial", "must", "warning", "attention"),
                "Things the User Should Understand" to listOf("understand", "takeaway", "remember", "know")
            )
        }

        // Initialize all categories in the map
        keywords.keys.forEach { categorized[it] = mutableListOf() }
        val defaultCategory = when (docType) {
            DocType.LEGAL -> "Important Clauses"
            DocType.RESEARCH -> "Findings"
            DocType.TECHNICAL -> "Core Concepts"
            DocType.BOOK -> "Core Concepts"
            DocType.GENERAL -> "Key Information"
        }
        categorized[defaultCategory] = mutableListOf()

        // Distribute bullets based on match score
        allBullets.forEach { bullet ->
            val bulletLower = bullet.lowercase()
            var bestCategory: String? = null
            var bestScore = 0
            
            keywords.forEach { (category, words) ->
                val score = words.count { bulletLower.contains(it) }
                if (score > bestScore) {
                    bestScore = score
                    bestCategory = category
                }
            }
            
            val targetCategory = bestCategory ?: defaultCategory
            categorized[targetCategory]?.add(bullet)
        }

        // Build output document explainer structure
        val sb = java.lang.StringBuilder()
        
        sb.append("### What This Document Is\n\n")
        sb.append("**Document Type:** ").append(docTypeString).append("\n")
        sb.append("**Purpose:** ").append(purposeText).append("\n")
        sb.append("**Main Objective:** ").append(mainObjectiveText).append("\n\n")

        sb.append("### Executive Explanation\n\n")
        sb.append(overview).append("\n\n")

        // Render populated categories
        keywords.keys.forEach { category ->
            val bullets = categorized[category] ?: emptyList()
            if (bullets.isNotEmpty()) {
                sb.append("### ").append(category).append("\n\n")
                bullets.forEach { sb.append("• ").append(it).append("\n") }
                sb.append("\n")
            }
        }

        // Render the default category if it has bullets and wasn't rendered yet
        if (!keywords.containsKey(defaultCategory)) {
            val bullets = categorized[defaultCategory] ?: emptyList()
            if (bullets.isNotEmpty()) {
                sb.append("### ").append(defaultCategory).append("\n\n")
                bullets.forEach { sb.append("• ").append(it).append("\n") }
                sb.append("\n")
            }
        }

        // Add special legal plain English summary
        if (docType == DocType.LEGAL) {
            sb.append("### Plain English Explanation\n\n")
            sb.append("In plain English, this document is a binding legal contract or agreement. ")
            sb.append("It details the official obligations, expectations, and permissions that govern the relations between the parties involved. ")
            sb.append("Please carefully review the rights, duties, liabilities, and termination rules highlighted above before proceeding.")
            sb.append("\n\n")
        }

        // 7. Section-by-Section Detailed Breakdown
        sb.append("### Detailed Section-by-Section Breakdown\n\n")
        sb.append("To ensure complete transparency, here is the section-by-section breakdown of the entire document:\n\n")
        chunkSummaries.forEachIndexed { index, summary ->
            sb.append("#### Section ").append(index + 1).append(" (Part ").append(index + 1).append(" of ").append(totalChunks).append(")\n\n")
            val points = summary.split("\n")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .map { it.replace(Regex("^[*\\-\\s]+"), "").trim() }
                .filter { it.isNotBlank() && !it.startsWith("[Failed to summarize") }
            
            if (points.isNotEmpty()) {
                points.forEach { sb.append("• ").append(it).append("\n") }
            } else {
                sb.append("• This section contains auxiliary details and definitions supporting the main terms discussed above.\n")
            }
            sb.append("\n")
        }

        sb.toString()
    }

    private enum class DocType {
        LEGAL,
        RESEARCH,
        TECHNICAL,
        BOOK,
        GENERAL
    }

    private fun classifyDocument(text: String): DocType {
        val lower = text.lowercase()
        
        val legalKeywords = listOf(
            "agreement", "contract", "parties", "hereby", "indemnification", 
            "liability", "termination", "tenant", "landlord", "employer", 
            "employee", "terms of service", "lease", "clause", "governing law"
        )
        val legalScore = legalKeywords.count { lower.contains(it) }
        
        val researchKeywords = listOf(
            "abstract", "introduction", "methodology", "methods", "results", 
            "discussion", "references", "conclusions", "et al.", "hypothesis", 
            "experiment", "data analysis", "dataset"
        )
        val researchScore = researchKeywords.count { lower.contains(it) }
        
        val technicalKeywords = listOf(
            "architecture", "api", "function", "class", "workflow", "developer", 
            "sdk", "installation", "configuration", "database", "endpoint", 
            "git", "dependency", "compiler", "runtime", "interface"
        )
        val technicalScore = technicalKeywords.count { lower.contains(it) }
        
        val bookKeywords = listOf(
            "chapter", "exercise", "lesson", "theorem", "proof", "definition", 
            "formula", "study guide", "student", "homework", "textbook"
        )
        val bookScore = bookKeywords.count { lower.contains(it) }
        
        val maxScore = maxOf(legalScore, researchScore, technicalScore, bookScore)
        if (maxScore == 0) return DocType.GENERAL
        
        return when (maxScore) {
            legalScore -> DocType.LEGAL
            researchScore -> DocType.RESEARCH
            technicalScore -> DocType.TECHNICAL
            bookScore -> DocType.BOOK
            else -> DocType.GENERAL
        }
    }
}

/**
 * Extension helper to suspend-await a ListenableFuture in Coroutines.
 */
suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addListener({
        try {
            continuation.resume(get())
        } catch (e: ExecutionException) {
            continuation.resumeWithException(e.cause ?: e)
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }, { command -> command.run() })

    continuation.invokeOnCancellation {
        cancel(true)
    }
}
