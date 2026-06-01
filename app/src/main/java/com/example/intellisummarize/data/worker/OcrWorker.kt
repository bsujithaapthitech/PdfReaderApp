package com.example.intellisummarize.data.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class OcrWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val NOTIFICATION_ID = 4041
        private const val CHANNEL_ID = "pdf_ocr_channel"
        private const val CHANNEL_NAME = "PDF OCR Processing"
    }

    private val notificationManager =
        applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun getForegroundInfo(): ForegroundInfo {
        createNotificationChannel()
        val notification = buildProgressNotification(
            progress = 0,
            total = 0,
            percentage = 0,
            eta = "Calculating…",
            elapsed = "0s"
        )
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        return ForegroundInfo(NOTIFICATION_ID, notification, serviceType)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val pdfPath = inputData.getString("pdf_path")
            ?: return@withContext Result.failure(workDataOf("error" to "Missing PDF path input"))

        val pdfFile = File(pdfPath)
        if (!pdfFile.exists()) {
            return@withContext Result.failure(workDataOf("error" to "PDF file does not exist"))
        }

        // Initialize notification immediately
        setForeground(getForegroundInfo())

        val startTime = System.currentTimeMillis()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        val pfd = try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (e: Exception) {
            return@withContext Result.failure(workDataOf("error" to "Failed to open PDF file descriptor: ${e.message}"))
        }

        pfd.use { fd ->
            val renderer = try {
                PdfRenderer(fd)
            } catch (e: Exception) {
                return@withContext Result.failure(workDataOf("error" to "Failed to parse PDF document: ${e.message}"))
            }

            val pageCount = renderer.pageCount
            if (pageCount == 0) {
                renderer.close()
                return@withContext Result.failure(workDataOf("error" to "PDF has 0 pages"))
            }

            // Calculate adaptive concurrency limits based on cores and memory
            val cores = Runtime.getRuntime().availableProcessors()
            val maxMemory = Runtime.getRuntime().maxMemory()
            val concurrencyLimit = when {
                cores >= 8 && maxMemory > 512 * 1024 * 1024 -> 4
                cores >= 4 && maxMemory > 256 * 1024 * 1024 -> 3
                else -> 2
            }

            val ocrSemaphore = Semaphore(concurrencyLimit)
            val rendererMutex = Mutex()
            val completedPages = AtomicInteger(0)
            val successPages = AtomicInteger(0)
            val failedPages = AtomicInteger(0)

            // Dynamic progress mutex
            val progressMutex = Mutex()

            // Unique prefix for this worker's temp files
            val tempFilePrefix = "page_ocr_${startTime}_"
            val tempFiles = mutableListOf<File>()

            // Launch tasks for every page
            val jobs = (0 until pageCount).map { i ->
                async {
                    ocrSemaphore.withPermit {
                        // Ensure worker isn't cancelled mid-execution
                        if (isStopped) return@async

                        // Step 1: Render page to Bitmap (synchronized due to thread safety limits of PdfRenderer)
                        var bitmap: Bitmap? = null
                        if (!isStopped) {
                            bitmap = rendererMutex.withLock {
                                val page = renderer.openPage(i)
                                try {
                                    // Downscale intelligently before OCR to save memory (target ~1000px width)
                                    val scale = 1000f / page.width.coerceAtLeast(1)
                                    val targetWidth = if (scale < 1f) (page.width * scale).toInt() else page.width
                                    val targetHeight = if (scale < 1f) (page.height * scale).toInt() else page.height

                                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                                    val canvas = Canvas(bmp)
                                    canvas.drawColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    bmp
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    null
                                } finally {
                                    page.close()
                                }
                            }
                        }

                        val currentBitmap = bitmap
                        if (currentBitmap == null) {
                            failedPages.incrementAndGet()
                            return@async
                        }

                        // Step 2: Run OCR on the Bitmap
                        var pageText = ""
                        var isSuccess = false
                        try {
                            val image = InputImage.fromBitmap(currentBitmap, 0)
                            val result = recognizer.process(image).await()
                            pageText = result.text
                            isSuccess = true
                        } catch (e: Exception) {
                            e.printStackTrace()
                            pageText = "[Failed to recognize text on page ${i + 1}]"
                        } finally {
                            currentBitmap.recycle() // Free memory immediately
                        }

                        if (isSuccess) {
                            successPages.incrementAndGet()
                        } else {
                            failedPages.incrementAndGet()
                        }

                        // Step 3: Stream and write text immediately to a temporary file
                        val pageTempFile = File(applicationContext.cacheDir, "$tempFilePrefix$i.txt")
                        try {
                            pageTempFile.writeText(pageText)
                            synchronized(tempFiles) {
                                tempFiles.add(pageTempFile)
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }

                        // Step 4: Calculate Stats & Update Progress
                        val completed = completedPages.incrementAndGet()
                        val percentage = (completed * 100) / pageCount
                        val elapsedMs = System.currentTimeMillis() - startTime
                        val avgPageTimeMs = elapsedMs / completed
                        val remainingPages = pageCount - completed
                        val etaMs = remainingPages * avgPageTimeMs

                        val elapsedStr = formatDuration(elapsedMs)
                        val etaStr = if (completed == pageCount) "0s" else formatDuration(etaMs)

                        // Update WorkManager progress state
                        setProgress(
                            workDataOf(
                                "progress" to completed,
                                "total" to pageCount,
                                "percentage" to percentage,
                                "eta" to etaStr,
                                "elapsed" to elapsedStr
                            )
                        )

                        // Update Foreground notification
                        if (!isStopped) {
                            val notification = buildProgressNotification(
                                progress = completed,
                                total = pageCount,
                                percentage = percentage,
                                eta = etaStr,
                                elapsed = elapsedStr
                            )
                            notificationManager.notify(NOTIFICATION_ID, notification)
                        }
                    }
                }
            }

            // Wait for all pages to finish
            jobs.awaitAll()
            renderer.close()

            if (isStopped) {
                // Cleanup temp files if cancelled
                cleanupTempFiles(tempFilePrefix)
                pdfFile.delete() // Delete source cache file
                return@withContext Result.failure(workDataOf("error" to "OCR job cancelled by user"))
            }

            // Step 5: Merge all temporary page files sequentially to maintain correct page order
            val finalOutputFile = File(applicationContext.cacheDir, "ocr_result_${startTime}.txt")
            try {
                finalOutputFile.bufferedWriter().use { writer ->
                    for (i in 0 until pageCount) {
                        val pageFile = File(applicationContext.cacheDir, "$tempFilePrefix$i.txt")
                        if (pageFile.exists()) {
                            val text = pageFile.readText()
                            writer.write("--- Page ${i + 1} ---\n")
                            writer.write(text)
                            writer.write("\n\n")
                        } else {
                            writer.write("--- Page ${i + 1} ---\n")
                            writer.write("[Page content missing or failed to save]\n\n")
                        }
                    }
                }
            } catch (e: Exception) {
                cleanupTempFiles(tempFilePrefix)
                pdfFile.delete()
                return@withContext Result.failure(workDataOf("error" to "Failed to compile final output: ${e.message}"))
            }

            // Cleanup temporary files
            cleanupTempFiles(tempFilePrefix)
            pdfFile.delete() // Delete source cache file

            val totalDurationMs = System.currentTimeMillis() - startTime
            val finalSuccessPages = successPages.get()
            val finalFailedPages = failedPages.get()
            val avgOcrTimeMs = if (finalSuccessPages > 0) totalDurationMs / finalSuccessPages else 0

            Result.success(
                workDataOf(
                    "result_path" to finalOutputFile.absolutePath,
                    "total_pages" to pageCount,
                    "ocr_duration_ms" to totalDurationMs,
                    "avg_page_ocr_time_ms" to avgOcrTimeMs,
                    "success_pages_count" to finalSuccessPages,
                    "failed_pages_count" to finalFailedPages
                )
            )
        }
    }

    private fun cleanupTempFiles(prefix: String) {
        val cacheDir = applicationContext.cacheDir
        cacheDir.listFiles()?.forEach { file ->
            if (file.name.startsWith(prefix)) {
                file.delete()
            }
        }
    }

    private fun formatDuration(durationMs: Long): String {
        val totalSecs = durationMs / 1000
        val mins = totalSecs / 60
        val secs = totalSecs % 60
        return if (mins > 0) {
            "${mins}m ${secs}s"
        } else {
            "${secs}s"
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress for current PDF text extraction"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildProgressNotification(
        progress: Int,
        total: Int,
        percentage: Int,
        eta: String,
        elapsed: String
    ): Notification {
        val progressText = if (total > 0) {
            "Page $progress of $total | $percentage% Complete | ETA: $eta"
        } else {
            "Initializing OCR processing…"
        }

        return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Processing PDF")
            .setContentText(progressText)
            .setSmallIcon(android.R.drawable.ic_menu_save)
            .setOngoing(true)
            .setProgress(total, progress, total == 0)
            .setOnlyAlertOnce(true)
            .build()
    }
}
