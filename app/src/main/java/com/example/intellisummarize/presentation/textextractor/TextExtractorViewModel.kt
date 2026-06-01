package com.example.intellisummarize.presentation.textextractor


import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel for the Text Extractor screen.
 *
 * Its single responsibility: take a Uri, extract all text from that PDF,
 * and expose the result as a UiState.
 *
 * WHY Dispatchers.IO?
 * Reading a file from storage is I/O (Input/Output) work. Android designates
 * Dispatchers.IO for exactly this — a thread pool sized for blocking operations.
 * Dispatchers.Main is for UI work only. Mixing them causes frozen UIs.
 *
 * WHY use() on the InputStream and PDDocument?
 * use() is Kotlin's way of saying "close this automatically when done,
 * even if an exception is thrown." It is equivalent to Java's try-with-resources.
 * Without it, if an exception is thrown mid-extraction, the file stays open.
 */
class TextExtractorViewModel : ViewModel() {

    private val _uiState = MutableStateFlow<TextExtractorUiState>(TextExtractorUiState.Idle)
    val uiState: StateFlow<TextExtractorUiState> = _uiState.asStateFlow()

    fun extractText(uri: Uri, context: Context) {
        viewModelScope.launch {
            _uiState.value = TextExtractorUiState.Loading()

            try {
                val result = withContext(Dispatchers.IO) {
                    extractTextFromPdf(uri, context)
                }

                // extractTextFromPdf returns a Pair(text, pageCount)
                val (text, pageCount) = result

                if (text.isBlank()) {
                    // This happens when the PDF is made of scanned images.
                    // PdfBox can only extract text that is actually encoded
                    // as text in the PDF — not text that exists as pixels.
                    _uiState.value = TextExtractorUiState.Error(
                        message  = "No text found in this PDF.\n\n" +
                                "This usually means the PDF contains scanned images " +
                                "rather than real text. Try a PDF with selectable text.",
                        canRetry = false
                    )
                } else {
                    val wordCount = text.trim()
                        .split(Regex("\\s+"))
                        .filter { it.isNotBlank() }
                        .size

                    _uiState.value = TextExtractorUiState.Success(
                        extractedText = text.trim(),
                        wordCount     = wordCount,
                        pageCount     = pageCount
                    )
                }

            } catch (e: Exception) {
                _uiState.value = TextExtractorUiState.Error(
                    message  = e.message ?: "Failed to extract text from PDF.",
                    canRetry = true
                )
            }
        }
    }

    /**
     * The actual extraction logic — runs on Dispatchers.IO.
     *
     * HOW THIS WORKS STEP BY STEP:
     *
     * 1. ContentResolver opens a stream to the file at the given Uri.
     *    This works even for files on cloud storage (Google Drive, etc.)
     *    because SAF abstracts the actual storage location.
     *
     * 2. PDDocument.load() reads the PDF's binary structure into memory.
     *    It understands the PDF format spec and can navigate pages,
     *    fonts, and character encodings.
     *
     * 3. PDFTextStripper walks through each page and converts the
     *    internal character codes into Unicode strings using the PDF's
     *    embedded font information.
     *
     * 4. We set startPage and endPage to process the whole document.
     *    Note: PdfBox pages are 1-indexed (page 1 = first page).
     *
     * 5. getText() returns the full extracted text with newlines
     *    between pages.
     *
     * Returns a Pair: the extracted text String + total page count.
     */
    private fun extractTextFromPdf(uri: Uri, context: Context): Pair<String, Int> {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw Exception("Could not open file. Try selecting the PDF again.")

        inputStream.use { stream ->
            val document = PDDocument.load(stream)

            document.use { doc ->
                val pageCount = doc.numberOfPages

                if (pageCount == 0) {
                    throw Exception("This PDF has no pages.")
                }

                val stripper = PDFTextStripper().apply {
                    startPage = 1            // PdfBox pages are 1-indexed
                    endPage   = pageCount    // extract all pages
                    sortByPosition = true    // preserves reading order
                }

                val text = stripper.getText(doc)
                return Pair(text, pageCount)
            }
        }
    }
}