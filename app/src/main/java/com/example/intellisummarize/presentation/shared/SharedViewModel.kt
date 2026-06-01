package com.example.intellisummarize.presentation.shared


import android.net.Uri
import androidx.lifecycle.ViewModel
import com.example.intellisummarize.model.PdfFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds data that needs to cross screen boundaries.
 *
 * selectedPdf   → set by Picker, read by Reader + Extractor
 * extractedText → set by Extractor, read by Summary
 *
 * Scoped to the Activity (not individual screens) so it survives
 * navigation between destinations.
 *
 * No business logic lives here — just storage and retrieval.
 */
class SharedViewModel : ViewModel() {

    private val _selectedPdf = MutableStateFlow<PdfFile?>(null)
    val selectedPdf: StateFlow<PdfFile?> = _selectedPdf.asStateFlow()

    private val _extractedText = MutableStateFlow("")
    val extractedText: StateFlow<String> = _extractedText.asStateFlow()

    fun setSelectedPdf(pdfFile: PdfFile) {
        _selectedPdf.value = pdfFile
    }

    fun setExtractedText(text: String) {
        _extractedText.value = text
    }
}