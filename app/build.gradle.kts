import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.baselineprofile)
}

// Release signing comes from the environment (CI secrets), never from files in the repository.
// Without it, release builds are unsigned and can't be uploaded, which is the safe default.
val releaseKeystore = System.getenv("TEZGAH_KEYSTORE")?.takeIf { it.isNotBlank() }

// Shared listing links point at the API server, which serves a preview page for them; the app claims that host.
val apiUrl = (findProperty("tezgah.apiUrl") as String?) ?: "http://10.0.2.2:8080"
val webHost: String = URI(apiUrl).host

// A signed release is meant for Play, and release builds only talk HTTPS: refuse to build one that points at
// the emulator's dev server, rather than ship a build that can't connect on any tester's phone.
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    val url = apiUrl
    val signed = releaseKeystore != null
    doFirst {
        check(!signed || url.startsWith("https://")) { "A signed release build needs -Ptezgah.apiUrl=https://... (now $url)" }
    }
}

// Firebase (push, crash reports, analytics, remote config) is configured by app/google-services.json from the
// Firebase console. The file is not in the repository; without it the app builds and runs with all of that off.
val firebaseConfigured = file("google-services.json").exists()
if (firebaseConfigured) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

android {
    namespace = "io.github.mstfmert.tezgah"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.mstfmert.tezgah"
        minSdk = 28
        targetSdk = 36
        // CI passes -Ptezgah.versionCode (the run number) and -Ptezgah.versionName (the tag).
        versionCode = (findProperty("tezgah.versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("tezgah.versionName") as String?) ?: "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["webHost"] = webHost
        // The Google Cloud project linked to the app in Play Console; 0 sends no Play Integrity tokens.
        buildConfigField("long", "CLOUD_PROJECT_NUMBER", "${(findProperty("tezgah.cloudProjectNumber") as String?)?.toLong() ?: 0L}L")
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("TEZGAH_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TEZGAH_KEY_ALIAS")
                keyPassword = System.getenv("TEZGAH_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        lintConfig = rootProject.file("config/lint/lint.xml")
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/LICENSE*", "/META-INF/INDEX.LIST", "/META-INF/io.netty.versions.properties")
    }
}

// The app module only starts the app and wires the features into one navigation graph; screens live in
// :feature:*, the data layer in :core:data and the design system in :core:ui.
dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":core:ui"))
    implementation(project(":feature:home"))
    implementation(project(":feature:favorites"))
    implementation(project(":feature:listing"))
    implementation(project(":feature:sell"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:account"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    // Generates the factories for @HiltWorker classes in this module (SavedSearchAlertWorker).
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    // The home-screen widget's list without a RemoteViewsService (backports RemoteCollectionItems).
    implementation(libs.androidx.core.remoteviews)

    // In-app updates and ratings from Google Play; both do nothing on builds that did not come from Play.
    implementation(libs.play.app.update)
    implementation(libs.play.review)
    // Proves SMS code requests come from this app on a genuine device (checked by the server).
    implementation(libs.play.integrity)

    // Every Firebase call checks that Firebase was configured (see firebaseConfigured above).
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.config)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Installs the baseline profile (generated by :baselineprofile) on devices without Play.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)
    testImplementation(libs.truth)

    // On-device tests: the whole app driven through Compose and Espresso.
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
