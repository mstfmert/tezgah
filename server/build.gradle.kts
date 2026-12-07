plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("io.github.mstfmert.tezgah.server.ApplicationKt")
}

// Local development runs PostgreSQL in-process (embedded binaries), so `./gradlew :server:run` works
// without installing a database. That launcher lives in its own source set: the production
// distribution (`installDist`, Docker image) never contains the embedded binaries.
val dev: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations[dev.implementationConfigurationName].extendsFrom(configurations.implementation.get())
configurations[dev.runtimeOnlyConfigurationName].extendsFrom(configurations.runtimeOnly.get())

dependencies {
    implementation(project(":shared"))
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jwt)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.call.id)
    implementation(libs.ktor.server.compression)
    implementation(libs.ktor.server.default.headers)
    implementation(libs.ktor.server.rate.limit)
    implementation(libs.ktor.server.metrics.micrometer)
    implementation(libs.micrometer.prometheus)
    implementation(libs.postgresql)
    implementation(libs.flyway.core)
    implementation(libs.flyway.postgresql)
    implementation(libs.hikari)
    implementation(libs.bcrypt)
    implementation(libs.logback.classic)
    runtimeOnly(libs.imageio.webp)

    "devImplementation"(libs.embedded.postgres)
    "devRuntimeOnly"(enforcedPlatform(libs.embedded.postgres.binaries.bom))

    testImplementation(libs.embedded.postgres)
    testRuntimeOnly(enforcedPlatform(libs.embedded.postgres.binaries.bom))
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.content.negotiation)
    testImplementation(libs.ktor.client.websockets)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.named<JavaExec>("run") {
    mainClass.set("io.github.mstfmert.tezgah.server.dev.DevMainKt")
    classpath = dev.runtimeClasspath
    workingDir = projectDir
    environment("SEED_DEMO", System.getenv("SEED_DEMO") ?: "true")
}

tasks.test {
    // One embedded PostgreSQL serves the whole test JVM; each test gets a fresh database.
    maxParallelForks = 1
}
