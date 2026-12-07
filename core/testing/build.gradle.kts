plugins {
    id("tezgah.android.library")
}

android {
    namespace = "io.github.mstfmert.tezgah.core.testing"
}

// Test data and fakes shared by the unit tests of every module.
dependencies {
    api(project(":core:data"))
    api(libs.okhttp.mockwebserver)
}
