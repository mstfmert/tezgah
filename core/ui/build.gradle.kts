plugins {
    id("tezgah.android.library.compose")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.mstfmert.tezgah.core.ui"
}

// Theme, shared components, labels and every string resource of the app.
dependencies {
    implementation(project(":core:data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(project(":core:testing"))
}
