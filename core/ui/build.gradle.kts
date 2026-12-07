plugins {
    id("tezgah.android.library.compose")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "io.github.mstfmert.tezgah.core.ui"
}

// Screenshots of the shared components live next to the tests and are reviewed like code:
// `./gradlew :core:ui:recordRoborazziDebug` updates them, `verifyRoborazziDebug` (CI) compares.
roborazzi {
    outputDir.set(file("src/test/screenshots"))
}

// Theme, shared components, labels and every string resource of the app.
dependencies {
    implementation(project(":core:data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(project(":core:testing"))
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
}

// On a device the Accessibility Test Framework runs for real (it does nothing under Robolectric).
dependencies {
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4.accessibility)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(project(":core:testing"))
}
