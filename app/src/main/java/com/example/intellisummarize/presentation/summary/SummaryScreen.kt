package com.example.intellisummarize.presentation.summary


import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.intellisummarize.presentation.insights.InsightType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryScreen(
    extractedText: String,
    onStartOver: () -> Unit,
    viewModel: SummaryViewModel = viewModel()
) {
    val uiState     by viewModel.uiState.collectAsStateWithLifecycle()
    val insightState by viewModel.insightState.collectAsStateWithLifecycle()
    val context     = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.summarize(context, extractedText)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI Explanation & Insights") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { padding ->
        when (val state = uiState) {

            is SummaryUiState.Loading -> {
                Box(
                    Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text(state.message,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            is SummaryUiState.Error -> {
                Box(
                    Modifier.fillMaxSize().padding(padding).padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Error", style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        Text(state.message, textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(20.dp))
                        if (state.canRetry) {
                            Button(onClick = { viewModel.summarize(context, extractedText) }) {
                                Text("Retry")
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        OutlinedButton(onClick = onStartOver) { Text("Start Over") }
                    }
                }
            }

            is SummaryUiState.Success -> {
                // Main scrollable content when summary is ready
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    // ── Stats row ──────────────────────────────────────────
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StatChip("Original", "${state.originalWordCount}w")
                        StatChip("Summary",  "${state.summaryWordCount}w")
                        StatChip("Reduced",  "${state.reductionPercent}%")
                    }

                    Spacer(Modifier.height(16.dp))

                    // ── Summary card ───────────────────────────────────────
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Text(
                            text     = state.summary,
                            modifier = Modifier.padding(16.dp),
                            style    = MaterialTheme.typography.bodyMedium,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    // ── Action buttons ─────────────────────────────────────
                    Row(Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick  = { copyToClipboard(context, state.summary) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, null,
                                Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            onClick  = { shareText(context, state.summary) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick  = { viewModel.summarize(context, extractedText) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Re-explain")
                    }

                    Spacer(Modifier.height(24.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(16.dp))

                    // ── Insight chips section ──────────────────────────────
                    InsightChipsSection(
                        insightState  = insightState,
                        onChipTapped  = { type ->
                            viewModel.loadInsight(type, extractedText)
                        },
                        onClearInsight = { viewModel.clearInsight() }
                    )

                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick  = onStartOver,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Explain Another PDF")
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// INSIGHT CHIPS SECTION
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Shows the 6 insight chips and the result panel below them.
 *
 * WHY a separate composable?
 * It has its own internal logic (which chip is active, loading state).
 * Keeping it separate makes SummaryScreen readable — it just slots this
 * block in without knowing how it works.
 */
@Composable
private fun InsightChipsSection(
    insightState:   InsightUiState,
    onChipTapped:   (InsightType) -> Unit,
    onClearInsight: () -> Unit
) {
    Text(
        "Offline Insights",
        style = MaterialTheme.typography.titleMedium
    )
    Text(
        "Tap a chip to analyze the document — no internet needed.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Spacer(Modifier.height(12.dp))

    // Which chip is currently active (highlighted)
    val activeType = (insightState as? InsightUiState.Result)?.activeType

    // Two rows of 3 chips each
    val allTypes = InsightType.entries
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        allTypes.chunked(2).forEach { rowTypes ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowTypes.forEach { type ->
                    InsightChip(
                        type     = type,
                        isActive = type == activeType,
                        isLoading = insightState is InsightUiState.Loading
                                && type == activeType,
                        onClick  = { onChipTapped(type) },
                        modifier = Modifier.weight(1f)
                    )
                }
                // If row has only 1 chip, fill the other side with spacer
                if (rowTypes.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))

    // Result panel — only shown when there is a result or loading
    AnimatedVisibility(
        visible = insightState !is InsightUiState.Idle,
        enter   = fadeIn() + expandVertically(),
        exit    = fadeOut() + shrinkVertically()
    ) {
        InsightResultPanel(
            state   = insightState,
            onClose = onClearInsight
        )
    }
}

/**
 * A single insight chip button.
 *
 * Active (just tapped): uses FilledTonalButton — visually highlighted.
 * Inactive: uses OutlinedButton — clearly tappable but not selected.
 *
 * This visual feedback tells the user which chip's result they are
 * currently viewing — important when switching between chips.
 */
@Composable
private fun InsightChip(
    type:      InsightType,
    isActive:  Boolean,
    isLoading: Boolean,
    onClick:   () -> Unit,
    modifier:  Modifier = Modifier
) {
    if (isActive) {
        FilledTonalButton(
            onClick  = onClick,
            modifier = modifier.height(48.dp),
            enabled  = !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier  = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    type.displayName,
                    style   = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        OutlinedButton(
            onClick  = onClick,
            modifier = modifier.height(48.dp)
        ) {
            Text(
                type.displayName,
                style    = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * The result card that appears below the chips.
 *
 * Shows the formatted text from OfflineInsightEngine.
 * Uses a monospace font for Document Statistics so columns align.
 */
@Composable
private fun InsightResultPanel(
    state:   InsightUiState,
    onClose: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically
            ) {
                val title = (state as? InsightUiState.Result)?.activeType?.displayName
                    ?: "Analyzing…"
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                TextButton(onClick = onClose) {
                    Text("✕ Close",
                        style = MaterialTheme.typography.labelSmall)
                }
            }

            Spacer(Modifier.height(8.dp))

            when (state) {
                is InsightUiState.Loading -> {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }

                is InsightUiState.Result -> {
                    // Use monospace for statistics so numbers align cleanly
                    val isStats = state.activeType == InsightType.DOCUMENT_STATISTICS
                    Text(
                        text  = state.result,
                        style = if (isStats)
                            MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace
                            )
                        else
                            MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                else -> { /* Idle — not shown due to AnimatedVisibility */ }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// HELPERS — reused from previous phase
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun StatChip(label: String, value: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Summary", text))
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share Summary"))
}
/*
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * The Summary Screen — the final screen of IntelliSummarize.
 *
 * extractedText  → the full text from Phase 3
 * onStartOver    → called when user taps "Start Over" → back to picker
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryScreen(
    extractedText: String,
    onStartOver: () -> Unit,
    viewModel: SummaryViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Run summarization exactly once when the screen opens
    LaunchedEffect(Unit) {
        viewModel.summarize(extractedText)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI Summary") },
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

                is SummaryUiState.Loading -> {
                    LoadingContent(message = state.message)
                }

                is SummaryUiState.Success -> {
                    SuccessContent(
                        state       = state,
                        context     = context,
                        onStartOver = onStartOver,
                        onRetry     = { viewModel.summarize(extractedText) }
                    )
                }

                is SummaryUiState.Error -> {
                    ErrorContent(
                        state       = state,
                        onRetry     = { viewModel.summarize(extractedText) },
                        onStartOver = onStartOver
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
        modifier            = Modifier.padding(24.dp)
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
            text      = "Analyzing document content…",
            style     = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Shows the completed summary with stats and action buttons.
 *
 * Copy: writes the summary to the system clipboard.
 * Share: opens Android's share sheet so the user can send
 *        the summary to any app (Messages, Email, Notes, etc.).
 *
 * WHY a snackbar for copy confirmation?
 * Silently copying to clipboard gives the user no feedback —
 * they don't know if it worked. A brief snackbar message closes
 * the loop without interrupting their flow.
 */
@Composable
private fun SuccessContent(
    state: SummaryUiState.Success,
    context: Context,
    onStartOver: () -> Unit,
    onRetry: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState       = rememberScrollState()
    var showCopied        by remember { mutableStateOf(false) }

    // Show "Copied!" snackbar briefly when copy is tapped
    LaunchedEffect(showCopied) {
        if (showCopied) {
            snackbarHostState.showSnackbar(
                message  = "Summary copied to clipboard",
                duration = SnackbarDuration.Short
            )
            showCopied = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier            = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Stats row
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatChip(
                    label = "Original",
                    value = "${state.originalWordCount}w"
                )
                StatChip(
                    label = "Summary",
                    value = "${state.summaryWordCount}w"
                )
                StatChip(
                    label = "Reduced",
                    value = "${state.reductionPercent}%"
                )
            }

            Spacer(Modifier.height(16.dp))

            // Summary card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors   = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Text(
                    text     = state.summary,
                    modifier = Modifier.padding(16.dp),
                    style    = MaterialTheme.typography.bodyMedium,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = MaterialTheme.typography.bodyMedium.lineHeight
                )
            }

            Spacer(Modifier.height(20.dp))

            // Action buttons
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Copy button
                OutlinedButton(
                    onClick  = {
                        copyToClipboard(context, state.summary)
                        showCopied = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }

                // Share button
                OutlinedButton(
                    onClick  = { shareText(context, state.summary) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }

            Spacer(Modifier.height(8.dp))

            // Retry if user wants a fresh run
            OutlinedButton(
                onClick  = onRetry,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Re-summarize")
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick  = onStartOver,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Summarize Another PDF")
            }

            Spacer(Modifier.height(16.dp))
        }

        // Snackbar anchored to bottom of screen
        SnackbarHost(
            hostState = snackbarHostState,
            modifier  = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier            = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text  = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text  = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun ErrorContent(
    state: SummaryUiState.Error,
    onRetry: () -> Unit,
    onStartOver: () -> Unit
) {
    Column(
        modifier            = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text  = "Summarization Failed",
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
        OutlinedButton(
            onClick  = onStartOver,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Start Over")
        }
    }
}

// ─── Utility functions ────────────────────────────────────────────────────────

/**
 * Copies text to the Android system clipboard.
 * After this, the user can paste the summary anywhere.
 */
private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip      = ClipData.newPlainText("IntelliSummarize Summary", text)
    clipboard.setPrimaryClip(clip)
}

/**
 * Opens Android's share sheet — lets the user send the summary
 * to any installed app that accepts text (Messages, Gmail, Notes, etc.)
 */
private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type    = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, "Document Summary — IntelliSummarize")
    }
    context.startActivity(Intent.createChooser(intent, "Share Summary"))
}
*/