package com.example.intellisummarize.presentation.pdfpicker


import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.intellisummarize.model.PdfFile

/**
 * The PDF Picker Screen.
 *
 * This composable does only four things:
 *   1. Observes state from the ViewModel.
 *   2. Shows the right UI for each state.
 *   3. Launches the system file picker when the user taps the button.
 *   4. Forwards the result to the ViewModel.
 *
 * It contains zero logic. Every decision is made in PdfPickerViewModel.
 *
 * onPdfReady is a callback to MainActivity — when the user taps
 * "Summarize This PDF", we tell the parent "here is the file, go next."
 * Phase 2 will use this to navigate to the viewer screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPickerScreen(
    onPdfSelected: (PdfFile) -> Unit = {},
    viewModel: PdfPickerViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // This launcher opens the system file picker filtered to PDFs only.
    // The lambda runs when the user picks a file (or cancels).
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        viewModel.onPdfSelected(uri, context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("IntelliSummarize") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when (val state = uiState) {

                is PdfPickerUiState.Idle -> {
                    IdleContent(
                        onPickPdf = {
                            launcher.launch(arrayOf("application/pdf"))
                        }
                    )
                }



                is PdfPickerUiState.Selected -> {
                    // Remove SelectedContent entirely.
                    // Navigate as soon as the state flips to Selected.
                    LaunchedEffect(state.pdfFile) {
                        onPdfSelected(state.pdfFile)
                    }
                    // Optionally show a brief loading indicator while navigation fires:
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text  = state.pdfFile.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is PdfPickerUiState.Error -> {
                    ErrorContent(
                        message = state.message,
                        onRetry = {
                            launcher.launch(arrayOf("application/pdf"))
                        }
                    )
                }
            }
        }
    }
}

// ─── Sub-composables ──────────────────────────────────────────────────────────
// Breaking the screen into small composables keeps each piece readable.
// PdfPickerScreen just decides WHICH piece to show — it doesn't define them.

@Composable
private fun IdleContent(onPickPdf: () -> Unit) {
    Icon(
        imageVector = Icons.Default.PictureAsPdf,
        contentDescription = null,
        modifier = Modifier.size(80.dp),
        tint = MaterialTheme.colorScheme.primary
    )
    Spacer(Modifier.height(24.dp))
    Text(
        text = "No PDF selected",
        style = MaterialTheme.typography.headlineSmall
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "Select a PDF to extract text and generate an AI summary.",
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(32.dp))
    Button(onClick = onPickPdf, modifier = Modifier.fillMaxWidth()) {
        Text("Select PDF")
    }
}

@Composable
private fun SelectedContent(
    pdfFile: PdfFile,
    onPickAnother: () -> Unit,
    onClear: () -> Unit,
    onContinue: () -> Unit
) {
    Icon(
        imageVector = Icons.Default.PictureAsPdf,
        contentDescription = null,
        modifier = Modifier.size(80.dp),
        tint = MaterialTheme.colorScheme.primary
    )
    Spacer(Modifier.height(24.dp))
    Text(
        text = "PDF Ready",
        style = MaterialTheme.typography.headlineSmall
    )
    Spacer(Modifier.height(12.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Text(
            text = pdfFile.name,
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(Modifier.height(24.dp))
    Button(
        onClick = onContinue,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Summarize This PDF")
    }
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onClear,
            modifier = Modifier.weight(1f)
        ) {
            Text("Clear")
        }
        OutlinedButton(
            onClick = onPickAnother,
            modifier = Modifier.weight(1f)
        ) {
            Text("Pick Another")
        }
    }
}

@Composable
private fun ErrorContent(message: String, onRetry: () -> Unit) {
    Text(
        text = "Something went wrong",
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.error
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(24.dp))
    Button(onClick = onRetry) {
        Text("Try Again")
    }
}