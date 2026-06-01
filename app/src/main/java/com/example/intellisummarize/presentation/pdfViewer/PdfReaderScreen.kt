package com.example.intellisummarize.presentation.pdfViewer


import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    pdfUri: Uri,
    pdfName: String,
    onExtractText: () -> Unit,
    onNavigateBack: () -> Unit,
    viewModel: PdfReaderViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.loadPdf(pdfUri, context)
    }

    Scaffold(
        topBar = {
            TopAppBar(


                title = {
                    Text(pdfName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },

                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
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
                is PdfReaderUiState.Loading -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Rendering page…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is PdfReaderUiState.Viewing -> {

                    PageContent(
                        state = state,
                        onPrevious = { viewModel.previousPage() },
                        onNext = { viewModel.nextPage() },
                        onExtractText = onExtractText
                    )
                }

                is PdfReaderUiState.Error -> {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Cannot Open PDF",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            state.message,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))

                    }
                }
            }
        }
    }
}

/**
 * The reading view: PDF page image + pinch-to-zoom + nav bar.
 *
 * Zoom resets on every page change — remember(state.currentPage)
 * creates a fresh scale and offset each time the page number changes.
 */
@Composable
private fun PageContent(
    state: PdfReaderUiState.Viewing,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExtractText:() -> Unit
) {
    var scale  by remember(state.currentPage) { mutableStateOf(1f) }
    var offset by remember(state.currentPage) { mutableStateOf(Offset.Zero) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale  = (scale * zoomChange).coerceIn(1f, 5f)
        offset += panChange
    }

    Column(modifier = Modifier.fillMaxSize()) {

        // Page image — takes all space above the nav bar
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap             = state.bitmap.asImageBitmap(),
                contentDescription = "Page ${state.currentPage + 1}",
                contentScale       = ContentScale.Fit,
                modifier           = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX       = scale,
                        scaleY       = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
                    .transformable(transformState)
            )
        }

        // Navigation bar
        Surface(tonalElevation = 3.dp) {
            Column {

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    FilledTonalIconButton(
                        onClick = onPrevious,
                        enabled = state.canGoPrevious
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }

                    Text(
                        "Page ${state.currentPage + 1} of ${state.totalPages}"
                    )

                    FilledTonalIconButton(
                        onClick = onNext,
                        enabled = state.canGoNext
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
                    }
                }

                Button(
                    onClick = onExtractText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text("Extract Text")
                }
            }
        }

    }
}