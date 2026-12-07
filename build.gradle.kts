plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.baselineprofile) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.detekt)
}

// Formatting for every module from the root: `./gradlew spotlessCheck` (CI) or `spotlessApply`.
spotless {
    kotlin {
        target("**/src/**/*.kt")
        targetExclude("**/build/**")
        ktlint(libs.versions.ktlint.get())
    }
    kotlinGradle {
        target("*.gradle.kts", "**/*.gradle.kts")
        targetExclude("**/build/**")
        ktlint(libs.versions.ktlint.get())
    }
}

// Static analysis over all Kotlin sources: `./gradlew detekt`. Rules beyond the defaults are in config/detekt.
detekt {
    source.setFrom(
        fileTree(rootDir) {
            include("**/src/main/**/*.kt", "**/src/dev/**/*.kt")
            exclude("**/build/**", "build-logic/**")
        },
    )
    config.setFrom(file("config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
    parallel = true
    // Findings that predate detekt; new code must pass without additions here.
    baseline = file("config/detekt/baseline.xml")
}

dependencies {
    detektPlugins("io.nlopez.compose.rules:detekt:${libs.versions.composeRules.get()}")
}
