package com.example.intellisummarize.model

import android.net.Uri

/**
 * Represents a PDF file the user has selected.
 *
 * name → the display name shown on screen, e.g. "resume.pdf"
 * uri  → the content:// address Android gives us for this file.
 *        We keep this for Phase 2 when we need to open the file.
 *
 * We use a data class because Kotlin gives us equals() and copy()
 * for free, and it signals clearly: "this is just data, not behavior."
 */
data class PdfFile(
    val name: String,
    val uri: Uri
)