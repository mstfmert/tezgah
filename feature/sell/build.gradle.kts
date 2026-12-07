plugins {
    id("tezgah.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.mstfmert.tezgah.feature.sell"
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.serialization.json)
}
