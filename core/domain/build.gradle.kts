plugins {
    id("tezgah.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.mstfmert.tezgah.core.domain"
}

// Business rules the screens share: what makes a listing draft valid, how publishing reports problems,
// which listings fill the home shelves and the "similar" shelf. Use cases depend on the data layer's
// repositories and are created by Hilt through their @Inject constructors.
dependencies {
    api(project(":core:data"))
    api(libs.javax.inject)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(project(":core:testing"))
    testImplementation(libs.androidx.datastore.preferences)
    testImplementation(libs.androidx.room.runtime)
}
