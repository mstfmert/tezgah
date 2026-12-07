plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

// Records the code paths of app start and feed browsing on a device, so the app ships with them
// compiled ahead of time; also measures start-up with and without that profile.
//   ./gradlew :app:generateBaselineProfile        (writes app/src/release/generated/baselineProfiles)
//   ./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest
// Both need a device or emulator on API 33+ and, for listings to show, the dev server running.
android {
    namespace = "io.github.mstfmert.tezgah.baselineprofile"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Emulator timings are only indicative; real numbers come from a physical device.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    targetProjectPath = ":app"
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
