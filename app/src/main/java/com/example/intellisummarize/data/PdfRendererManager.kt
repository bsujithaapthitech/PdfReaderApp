package com.example.intellisummarize.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * PdfRendererManager — owns the entire lifecycle of Android's PdfRenderer.
 *
 * WHY THIS CLASS EXISTS:
 * PdfRenderer is a low-level Android API with three dangerous properties:
 *   1. It holds a file descriptor (OS resource — must be closed or you leak fds).
 *   2. Only ONE page can be open at a time (enforced with IllegalStateException).
 *   3. It is not thread-safe (must run on a single background thread).
 *
 * Putting this complexity in the ViewModel would violate Single Responsibility
 * and make the ViewModel untestable. A dedicated manager class:
 *   - Encapsulates all PdfRenderer rules.
 *   - Gives us a clean open()/close()/renderPage() API.
 *   - Makes the ViewModel unaware of file descriptors.
 *
 * WHY NOT A REPOSITORY INTERFACE?
 * A Repository interface (with an impl) is valuable when you have multiple data
 * sources (network + cache + disk). Here we have exactly one source: PdfRenderer.
 * Adding an interface now would be premature abstraction. We can extract one
 * in Phase 4 if we add caching or a second PDF engine.
 *
 * THREADING:
 * All PdfRenderer calls are wrapped in withContext(Dispatchers.IO).
 * IO dispatcher uses a thread pool sized for blocking operations.
 * This keeps the main thread free for UI rendering.
 */
class PdfRendererManager {

    // Both are nullable because the manager starts in a "closed" state.
    // We open them in open() and null them out in close().
    private var pdfRenderer: PdfRenderer? = null
    private var currentPage: PdfRenderer.Page? = null

    /** Total number of pages in the currently open document. 0 if none open. */
    val pageCount: Int get() = pdfRenderer?.pageCount ?: 0

    /**
     * Opens a PDF from a content Uri.
     *
     * WHY ParcelFileDescriptor?
     * Uri.openFileDescriptor() asks Android's ContentResolver to open
     * the file through the Storage Access Framework. The result is a
     * ParcelFileDescriptor (pfd) — a handle to the file that works
     * across process boundaries. PdfRenderer requires this type.
     *
     * "r" = open in read-only mode (we never write to PDFs).
     *
     * Returns Result<Unit> so the ViewModel can handle errors without try/catch.
     */
    suspend fun open(uri: Uri, context: Context): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                // Close any previously open document first
                close()

                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalStateException("ContentResolver returned null for Uri: $uri")

                val renderer = PdfRenderer(pfd)

                if (renderer.pageCount == 0) {
                    renderer.close()
                    pfd.close()
                    throw IllegalArgumentException("PDF has no pages.")
                }

                pdfRenderer = renderer
            }
        }

    /**
     * Renders a single page into a Bitmap and returns it.
     *
     * WHY do we calculate width/height from the page's dimensions?
     * PdfRenderer.Page gives us the page size in points (1/72 inch).
     * We multiply by a scale factor to get a pixel size that looks sharp
     * on screen. Scale 2.0 = 144 DPI, good for most phone screens.
     * Scale 3.0 gives retina-quality but uses more memory.
     *
     * WHY Bitmap.Config.ARGB_8888?
     * Highest quality, 4 bytes per pixel. PDFs may have transparent elements.
     * We fill the background with white first — PDF pages are conceptually
     * white paper, not transparent.
     *
     * WHY close currentPage before opening the next?
     * PdfRenderer enforces one-page-at-a-time. If we forget to close,
     * the next openPage() throws IllegalStateException. We guard this here
     * so the ViewModel never has to think about it.
     */
    suspend fun renderPage(pageIndex: Int, scaleFactor: Float = 2f): Result<Bitmap> =
        withContext(Dispatchers.IO) {
            runCatching {
                val renderer = pdfRenderer
                    ?: throw IllegalStateException("PdfRenderer is not open. Call open() first.")

                require(pageIndex in 0 until renderer.pageCount) {
                    "Page index $pageIndex out of bounds (pageCount=${renderer.pageCount})"
                }

                // Close any previously open page — critical for PdfRenderer's contract
                currentPage?.close()
                currentPage = null

                val page = renderer.openPage(pageIndex)
                currentPage = page

                // Calculate pixel dimensions at the given scale
                val width  = (page.width  * scaleFactor).toInt()
                val height = (page.height * scaleFactor).toInt()

                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

                // Fill with white (PDF pages are "white paper" by convention)
                bitmap.eraseColor(Color.WHITE)

                // RENDER_MODE_FOR_DISPLAY: optimized for screen rendering (vs printing).
                // null clip rect = render the full page.
                // null transform = use default scaling to fit the bitmap.
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                bitmap // returned as Result.success(bitmap)
            }
        }

    /**
     * Releases all resources.
     *
     * CALL ORDER MATTERS:
     * 1. Close the current page first (releases the page lock).
     * 2. Close the renderer (releases the file descriptor).
     * Reversing this order is undefined behavior on some devices.
     *
     * Safe to call multiple times (guards with null checks).
     */
    fun close() {
        currentPage?.close()
        currentPage = null
        pdfRenderer?.close()
        pdfRenderer = null
    }
}