package com.example.intellisummarize.presentation.pdfViewer


import android.graphics.Bitmap

/**
 * States for the PDF Reader screen.
 * Identical pattern to Phase 2's PdfViewerUiState — you already
 * understand this. Same three states: loading, viewing, error.
 */
sealed interface PdfReaderUiState {

    data object Loading : PdfReaderUiState

    data class Viewing(
        val bitmap: Bitmap,
        val currentPage: Int,       // 0-based index
        val totalPages: Int,
        val canGoPrevious: Boolean,
        val canGoNext: Boolean
    ) : PdfReaderUiState

    data class Error(val message: String) : PdfReaderUiState
}