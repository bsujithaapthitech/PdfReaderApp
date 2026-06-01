package com.example.intellisummarize


import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.intellisummarize.navigation.NavRoutes

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.intellisummarize.presentation.pdfViewer.PdfReaderScreen
import com.example.intellisummarize.presentation.pdfpicker.PdfPickerScreen
import com.example.intellisummarize.presentation.shared.SharedViewModel
import com.example.intellisummarize.presentation.summary.SummaryScreen
import com.example.intellisummarize.presentation.textextractor.TextExtractorScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        enableEdgeToEdge()

        setContent {
            MaterialTheme {
                Surface {
                    val navController  = rememberNavController()

                    // viewModel() here = Activity scope.
                    // Every composable below that also calls
                    // viewModel<SharedViewModel>() with this Activity
                    // as owner gets the SAME instance.
                    val sharedViewModel: SharedViewModel = viewModel()

                    NavHost(
                        navController    = navController,
                        startDestination = NavRoutes.PICKER
                    ) {

                        composable(NavRoutes.PICKER) {
                            PdfPickerScreen(
                                onPdfSelected = { pdfFile ->
                                    sharedViewModel.setSelectedPdf(pdfFile)
                                    navController.navigate(NavRoutes.READER)
                                }
                            )
                        }

                        composable(NavRoutes.READER) {
                            val pdf by sharedViewModel.selectedPdf
                                .collectAsStateWithLifecycle()
                            pdf?.let {
                                PdfReaderScreen(
                                    pdfUri = it.uri,
                                    pdfName = it.name,
                                    onExtractText = {
                                        navController.navigate(NavRoutes.EXTRACTOR)
                                    },
                                    onNavigateBack = {
                                        navController.navigate(NavRoutes.PICKER)
                                    }
                                )
                            }
                        }

                        composable(NavRoutes.EXTRACTOR) {
                            val pdf by sharedViewModel.selectedPdf
                                .collectAsStateWithLifecycle()
                            pdf?.let {
                                TextExtractorScreen(
                                    pdfUri          = it.uri,
                                    pdfName         = it.name,
                                    onTextExtracted = { text ->
                                        sharedViewModel.setExtractedText(text)
                                        navController.navigate(NavRoutes.SUMMARY)
                                    }
                                )
                            }
                        }

                        composable(NavRoutes.SUMMARY) {
                            val text by sharedViewModel.extractedText
                                .collectAsStateWithLifecycle()
                            SummaryScreen(
                                extractedText = text,
                                onStartOver   = {
                                    navController.popBackStack(
                                        route            = NavRoutes.PICKER,
                                        inclusive        = false
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}