package com.example.intellisummarize.presentation.textextractor


import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Text Extractor Screen.
 *
 * Receives the Uri and file name from MainActivity.
 * Triggers extraction once via LaunchedEffect.
 * Shows the right UI for each state.
 *
 * onTextExtracted → called when user taps "Generate Summary"
 *                   passes the extracted text up to MainActivity
 *                   which will open Phase 4's summary screen
 *
 * onClose         → called when user taps X to go back to picker
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextExtractorScreen(
    pdfUri: Uri,
    pdfName: String,
    onTextExtracted: (String) -> Unit,
    viewModel: TextExtractorViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Runs once when the screen opens — triggers the extraction
    LaunchedEffect(Unit) {
        viewModel.extractText(pdfUri, context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text     = pdfName,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                },

                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center
        ) {
            when (val state = uiState) {

                is TextExtractorUiState.Idle -> {
                    // Briefly visible before LaunchedEffect fires
                    CircularProgressIndicator()
                }

                is TextExtractorUiState.Loading -> {
                    LoadingContent(message = state.message)
                }

                is TextExtractorUiState.Success -> {
                    SuccessContent(
                        state           = state,
                        onSummarize     = { onTextExtracted(state.extractedText) }
                    )
                }

                is TextExtractorUiState.Error -> {
                    ErrorContent(
                        state = state,
                        onRetry = {
                            viewModel.extractText(pdfUri, context)
                        }
                    )
                }
            }
        }
    }
}

// ─── Sub-composables ──────────────────────────────────────────────────────────

@Composable
private fun LoadingContent(message: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(24.dp)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(24.dp))
        Text(
            text      = message,
            style     = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text      = "Large PDFs may take a few seconds.",
            style     = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Shows the extracted text in a scrollable box with stats and
 * a "Generate Summary" button.
 *
 * WHY show word count and page count?
 * The user should know how much text was found. If they selected a
 * 50-page document and only see 10 words, something went wrong.
 * Transparency builds trust in the feature.
 *
 * WHY limit the text box height with fillMaxHeight(0.5f)?
 * On a phone screen, showing 10,000 words without any limit pushes
 * the "Generate Summary" button off screen. We cap the preview to
 * half the screen height and let it scroll inside.
 */
@Composable
private fun SuccessContent(
    state: TextExtractorUiState.Success,
    onSummarize: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Stats row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatChip(label = "Pages", value = state.pageCount.toString())
            StatChip(label = "Words", value = state.wordCount.toString())
        }

        Spacer(Modifier.height(16.dp))

        // Extracted text preview — scrollable
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.55f)        // takes up to 55% of screen height
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline,
                    shape = MaterialTheme.shapes.medium
                )
                .background(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                )
        ) {
            val scrollState = rememberScrollState()
            Text(
                text     = state.extractedText,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .verticalScroll(scrollState),
                style    = MaterialTheme.typography.bodySmall,
                color    = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text  = "Text extracted successfully. Ready to summarize.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(16.dp))

        Button(
            onClick  = onSummarize,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Generate AI Summary")
        }
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier           = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text  = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text  = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun ErrorContent(
    state: TextExtractorUiState.Error,
    onRetry: () -> Unit
) {
    Column(
        modifier            = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text  = "Extraction Failed",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text      = state.message,
            style     = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        if (state.canRetry) {
            Button(
                onClick  = onRetry,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Try Again")
            }
            Spacer(Modifier.height(8.dp))
        }

    }
}