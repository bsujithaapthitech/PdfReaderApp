package com.example.intellisummarize.presentation.textextractor

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.intellisummarize.data.worker.OcrWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * ViewModel for the Text Extractor screen.
 * Refactored to delegate OCR processing to WorkManager for robustness,
 * handling large documents (up to 500+ pages) in the background.
 */
class TextExtractorViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<TextExtractorUiState>(TextExtractorUiState.Idle)
    val uiState: StateFlow<TextExtractorUiState> = _uiState.asStateFlow()

    private var ocrWorkId: UUID? = null

    /**
     * Copies the PDF Uri to local cache and enqueues OcrWorker via WorkManager.
     */
    fun extractText(uri: Uri, context: Context, forceOcr: Boolean = false) {
        viewModelScope.launch {
            _uiState.value = TextExtractorUiState.Loading(message = "Preparing PDF document…")

            try {
                // Copy PDF to app local cache to allow background WorkManager access
                val cacheFile = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "temp_ocr_${System.currentTimeMillis()}.pdf")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    file
                }

                if (!cacheFile.exists() || cacheFile.length() == 0L) {
                    throw Exception("Failed to copy PDF file to local cache.")
                }

                // Create a unique OneTimeWorkRequest
                val workRequest = OneTimeWorkRequestBuilder<OcrWorker>()
                    .setInputData(workDataOf("pdf_path" to cacheFile.absolutePath))
                    .addTag("ocr_job")
                    .build()

                ocrWorkId = workRequest.id

                val workManager = WorkManager.getInstance(context.applicationContext)
                
                // Enqueue unique work to avoid parallel OCR tasks running on the same app
                workManager.enqueueUniqueWork(
                    "ocr_single_job",
                    ExistingWorkPolicy.REPLACE,
                    workRequest
                )

                // Observe WorkInfo to map to TextExtractorUiState in real-time
                workManager.getWorkInfoByIdFlow(workRequest.id).collect { workInfo ->
                    if (workInfo != null) {
                        when (workInfo.state) {
                            WorkInfo.State.ENQUEUED -> {
                                _uiState.value = TextExtractorUiState.Loading(
                                    message = "Waiting for background processing to start…"
                                )
                            }
                            WorkInfo.State.RUNNING -> {
                                val progress = workInfo.progress.getInt("progress", 0)
                                val total = workInfo.progress.getInt("total", 0)
                                val percentage = workInfo.progress.getInt("percentage", 0)
                                val eta = workInfo.progress.getString("eta") ?: "Calculating…"
                                val elapsed = workInfo.progress.getString("elapsed") ?: "0s"

                                _uiState.value = TextExtractorUiState.Loading(
                                    message = "Running OCR on page $progress of $total…",
                                    currentPage = progress,
                                    totalPages = total,
                                    percentage = percentage,
                                    eta = eta,
                                    elapsed = elapsed
                                )
                            }
                            WorkInfo.State.SUCCEEDED -> {
                                val resultPath = workInfo.outputData.getString("result_path")
                                val totalPages = workInfo.outputData.getInt("total_pages", 0)
                                val duration = workInfo.outputData.getLong("ocr_duration_ms", 0)
                                val avgTime = workInfo.outputData.getLong("avg_page_ocr_time_ms", 0)
                                val successCount = workInfo.outputData.getInt("success_pages_count", totalPages)
                                val failedCount = workInfo.outputData.getInt("failed_pages_count", 0)

                                if (resultPath != null) {
                                    val resultFile = File(resultPath)
                                    if (resultFile.exists()) {
                                        val text = withContext(Dispatchers.IO) {
                                            resultFile.readText()
                                        }

                                        // Clean up result text file from cache
                                        resultFile.delete()

                                        val wordCount = text.trim()
                                            .split(Regex("\\s+"))
                                            .filter { it.isNotBlank() }
                                            .size

                                        _uiState.value = TextExtractorUiState.Success(
                                            extractedText = text,
                                            wordCount = wordCount,
                                            pageCount = totalPages,
                                            totalPagesProcessed = totalPages,
                                            ocrDurationMs = duration,
                                            avgPageOcrTimeMs = avgTime,
                                            successPagesCount = successCount,
                                            failedPagesCount = failedCount
                                        )
                                    } else {
                                        _uiState.value = TextExtractorUiState.Error("Extraction succeeded but result file could not be read.")
                                    }
                                } else {
                                    _uiState.value = TextExtractorUiState.Error("Extraction completed but returned no output path.")
                                }
                            }
                            WorkInfo.State.FAILED -> {
                                val errorMsg = workInfo.outputData.getString("error") ?: "OCR processing failed."
                                _uiState.value = TextExtractorUiState.Error(errorMsg)
                            }
                            WorkInfo.State.CANCELLED -> {
                                _uiState.value = TextExtractorUiState.Error("OCR extraction was cancelled by user.", canRetry = true)
                            }
                            else -> {}
                        }
                    }
                }

            } catch (e: Exception) {
                _uiState.value = TextExtractorUiState.Error(
                    message = e.message ?: "Failed to initialize OCR processing.",
                    canRetry = true
                )
            }
        }
    }

    /**
     * Cancels the active background OCR processing job.
     */
    fun cancelExtraction(context: Context) {
        ocrWorkId?.let { uuid ->
            WorkManager.getInstance(context.applicationContext).cancelWorkById(uuid)
        }
    }
}