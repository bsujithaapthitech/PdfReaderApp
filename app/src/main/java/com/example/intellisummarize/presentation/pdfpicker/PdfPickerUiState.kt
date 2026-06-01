package com.example.intellisummarize.presentation.pdfpicker


import com.example.intellisummarize.model.PdfFile

/**
 * Every possible state the PDF Picker screen can be in.
 *
 * Idle     → app just opened, nothing selected yet
 * Selected → user picked a PDF successfully
 * Error    → something went wrong
 *
 * sealed interface means only these three states exist.
 * The compiler forces you to handle all three in your when() block.
 * You can never end up in an undefined mix of states.
 */
sealed interface PdfPickerUiState {
    data object Idle : PdfPickerUiState
    data class Selected(val pdfFile: PdfFile) : PdfPickerUiState
    data class Error(val message: String) : PdfPickerUiState
}