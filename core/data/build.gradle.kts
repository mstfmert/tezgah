plugins {
    id("tezgah.android.library")
    id("tezgah.android.hilt")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room)
}

// The emulator reaches the host machine at 10.0.2.2. Override with -Ptezgah.apiUrl=... for a device or server.
val apiUrl = (findProperty("tezgah.apiUrl") as String?) ?: "http://10.0.2.2:8080"

// Public-key pins for the API host: -Ptezgah.certPins=sha256/AAA...=,sha256/BBB...= (live key + backup).
// A single pin is refused: when that key is rotated, every installed copy would stop connecting.
val certPins = (findProperty("tezgah.certPins") as String?).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
require(certPins.all { it.startsWith("sha256/") }) { "tezgah.certPins entries must look like sha256/<base64>" }
require(certPins.size != 1) { "tezgah.certPins needs a backup pin as well as the live one" }

android {
    namespace = "io.github.mstfmert.tezgah.core.data"
    defaultConfig {
        buildConfigField("String", "API_BASE_URL", "\"$apiUrl\"")
        buildConfigField("String", "CERT_PINS", "\"${certPins.joinToString(",")}\"")
    }
    buildFeatures {
        buildConfig = true
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":shared"))
    api(libs.androidx.paging.runtime)
    api(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)

    api(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.logging)

    testImplementation(project(":core:testing"))
    testImplementation(libs.androidx.paging.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}
