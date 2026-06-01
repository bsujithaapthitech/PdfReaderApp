package com.example.intellisummarize.presentation.pdfViewer


import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel for the PDF Reader.
 *
 * You have seen this pattern before in Phase 2 of the PDF Reader project.
 * The rules are the same:
 *   - PdfRenderer is owned here, not in the Screen.
 *   - One page open at a time — close before opening the next.
 *   - Always close in onCleared() or you leak a file descriptor.
 *   - All PdfRenderer calls on Dispatchers.IO — never the main thread.
 */
class PdfReaderViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<PdfReaderUiState>(PdfReaderUiState.Loading)
    val uiState: StateFlow<PdfReaderUiState> = _uiState.asStateFlow()

    private var pdfRenderer: PdfRenderer? = null
    private var currentPageIndex = 0

    fun loadPdf(uri: Uri, context: Context) {
        viewModelScope.launch {
            _uiState.value = PdfReaderUiState.Loading
            try {
                withContext(Dispatchers.IO) {
                    val fd = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: throw Exception("Cannot open PDF file.")
                    val renderer = PdfRenderer(fd)
                    if (renderer.pageCount == 0) throw Exception("PDF has no pages.")
                    pdfRenderer = renderer
                }
                currentPageIndex = 0
                renderCurrentPage()
            } catch (e: Exception) {
                _uiState.value = PdfReaderUiState.Error(
                    e.message ?: "Failed to open PDF."
                )
            }
        }
    }

    fun nextPage() {
        val renderer = pdfRenderer ?: return
        if (currentPageIndex < renderer.pageCount - 1) {
            currentPageIndex++
            viewModelScope.launch { renderCurrentPage() }
        }
    }

    fun previousPage() {
        if (currentPageIndex > 0) {
            currentPageIndex--
            viewModelScope.launch { renderCurrentPage() }
        }
    }

    private suspend fun renderCurrentPage() {
        val renderer = pdfRenderer ?: return
        _uiState.value = PdfReaderUiState.Loading

        val bitmap = withContext(Dispatchers.IO) {
            val page   = renderer.openPage(currentPageIndex)
            val width  = (page.width  * 2f).toInt()
            val height = (page.height * 2f).toInt()
            val bmp    = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()    // MUST close before opening another page
            bmp
        }

        _uiState.value = PdfReaderUiState.Viewing(
            bitmap        = bitmap,
            currentPage   = currentPageIndex,
            totalPages    = renderer.pageCount,
            canGoPrevious = currentPageIndex > 0,
            canGoNext     = currentPageIndex < renderer.pageCount - 1
        )
    }

    override fun onCleared() {
        super.onCleared()
        pdfRenderer?.close()    // releases the file descriptor
        pdfRenderer = null
    }
}