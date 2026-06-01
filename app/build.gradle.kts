
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("kotlin-parcelize")

    /*
    Why kotlin-parcelize? The @Parcelize annotation auto-generates the Parcelable implementation for PdfFile. Without it, you'd write 30 lines of boilerplate writeToParcel / createFromParcel manually. The plugin generates it at compile time — zero runtime cost.
     */
}

android {
    namespace = "com.example.intellisummarize"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.intellisummarize"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

}


dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)


    // Compose BOM — ensures all Compose libs use compatible versions
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // ViewModel + StateFlow
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")

    // collectAsStateWithLifecycle() — lifecycle-aware state collection
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")

    // Activity Compose — rememberLauncherForActivityResult
    implementation("androidx.activity:activity-compose:1.9.0")

    implementation("androidx.compose.material:material-icons-extended")


    implementation("androidx.compose.material:material-icons-extended")

    // PdfBox Android — reads PDF text content
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")


    // Jetpack Navigation for Compose
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // ML Kit Text Recognition (Google Play Services version to keep APK size small)
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // Kotlin Coroutines Play Services integration for .await() support on Tasks
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.0")

    // AndroidX WorkManager for robust background processing
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Google ML Kit GenAI Summarization (Gemini Nano on-device AI)
    implementation("com.google.mlkit:genai-summarization:1.0.0-beta1")
}