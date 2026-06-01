package com.example.intellisummarize.presentation.insights


/**
 * The 6 types of offline insight the user can request.
 *
 * WHY an enum?
 * It gives each chip a name the compiler understands.
 * The when() block in the engine is exhaustive — if you add a 7th
 * chip, the compiler immediately tells you to handle it everywhere.
 *
 * displayName → the text shown on the chip button in the UI.
 */
enum class InsightType(val displayName: String) {
    ABOUT("What is this about?"),
    KEY_POINTS("Key Points"),
    BULLET_SUMMARY("5 Bullet Summary"),
    IMPORTANT_DATES("Important Dates"),
    IMPORTANT_NUMBERS("Important Numbers"),
    DOCUMENT_STATISTICS("Document Statistics")
}