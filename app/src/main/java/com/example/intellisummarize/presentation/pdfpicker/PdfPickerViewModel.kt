package com.example.intellisummarize.presentation.pdfpicker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import com.example.intellisummarize.model.PdfFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The ViewModel for the PDF Picker screen.
 *
 * It does two things:
 *   1. Holds the UI state in a StateFlow.
 *   2. Processes the Uri from SAF into a PdfFile model.
 *
 * It knows nothing about Compose or the Screen.
 * It survives screen rotation because ViewModel outlives the Activity.
 */
class PdfPickerViewModel : ViewModel() {

    // _uiState is private — only this ViewModel can change it
    private val _uiState = MutableStateFlow<PdfPickerUiState>(PdfPickerUiState.Idle)

    // uiState is public and read-only — the Screen observes this
    val uiState: StateFlow<PdfPickerUiState> = _uiState.asStateFlow()

    /**
     * Called by the Screen when the user picks (or cancels) the file picker.
     *
     * uri is null if the user pressed Back without selecting anything.
     * We pass Context as a parameter — we never store it as a field.
     */

    fun onPdfSelected(uri: Uri?, context: Context) {

        val safeUri = uri ?: run {
            _uiState.value = PdfPickerUiState.Error("No PDF selected.")
            return
        }

        try {
            context.contentResolver.takePersistableUriPermission(
                safeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val fileName = getFileName(safeUri, context)

        if (fileName == null) {
            _uiState.value = PdfPickerUiState.Error("Could not read file name.")
            return
        }

        _uiState.value = PdfPickerUiState.Selected(
            pdfFile = PdfFile(
                name = fileName,
                uri = safeUri
            )
        )
    }


    /**
     * Asks Android's ContentResolver for the display name of this Uri.
     *
     * Why not just use uri.lastPathSegment?
     * Because SAF Uris look like "content://.../.../pdf%3A42" — the last
     * segment is an internal ID, not the file name. DISPLAY_NAME gives
     * us the real human-readable name.
     */
    private fun getFileName(uri: Uri, context: Context): String?{
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(
                        cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)
                    )
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Resets the screen back to Idle — used when the user taps "Clear". */
    fun reset() {
        _uiState.value = PdfPickerUiState.Idle
    }
}