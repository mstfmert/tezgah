plugins {
    id("tezgah.android.feature")
}

android {
    namespace = "io.github.mstfmert.tezgah.feature.home"
}

dependencies {
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.activity.compose)
}
