import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType

// Shared Gradle setup for the Android library modules, so each module's build file only says what
// is particular to it (its namespace and its own dependencies).

internal const val COMPILE_SDK = 37
internal const val MIN_SDK = 28

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.lib(alias: String) = findLibrary(alias).orElseThrow { IllegalArgumentException("No library '$alias' in libs.versions.toml") }

/** An Android library: SDK levels, Java 17 and the unit-test stack every module uses. */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        extensions.configure<LibraryExtension> {
            compileSdk { version = release(COMPILE_SDK) { minorApiLevel = 2 } }
            defaultConfig {
                minSdk = MIN_SDK
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            lint {
                warningsAsErrors = true
                abortOnError = true
                lintConfig = rootProject.file("config/lint/lint.xml")
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            testOptions {
                unitTests {
                    isIncludeAndroidResources = true
                    all {
                        it.maxHeapSize = "2g"
                        // Generated sources make every module look like it has tests; only a module with
                        // its own src/test should fail when none run.
                        it.failOnNoDiscoveredTests.set(file("src/test").exists())
                    }
                }
            }
        }
        dependencies {
            for (alias in listOf("junit", "truth", "turbine", "kotlinx-coroutines-test", "robolectric", "androidx-test-core", "androidx-test-ext-junit")) {
                "testImplementation"(libs.lib(alias))
            }
        }
    }
}

/** An Android library with Jetpack Compose. */
class AndroidLibraryComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("tezgah.android.library")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        extensions.configure<LibraryExtension> { buildFeatures { compose = true } }
        dependencies {
            val bom = platform(libs.lib("androidx-compose-bom"))
            "implementation"(bom)
            "implementation"(libs.lib("androidx-compose-ui"))
            "implementation"(libs.lib("androidx-compose-ui-tooling-preview"))
            "implementation"(libs.lib("androidx-compose-material3"))
            "implementation"(libs.lib("androidx-compose-material-icons"))
            "debugImplementation"(libs.lib("androidx-compose-ui-tooling"))
            "testImplementation"(bom)
            "testImplementation"(libs.lib("androidx-compose-ui-test-junit4"))
            "debugImplementation"(libs.lib("androidx-compose-ui-test-manifest"))
        }
    }
}

/** Hilt dependency injection, with code generation through KSP. */
class AndroidHiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.google.devtools.ksp")
        pluginManager.apply("com.google.dagger.hilt.android")
        dependencies {
            "implementation"(libs.lib("hilt-android"))
            "ksp"(libs.lib("hilt-compiler"))
        }
    }
}

/**
 * A feature: a set of screens with their view models. Features see the domain layer (and through it the
 * data layer) and the shared UI, never each other; the app module wires them together in its navigation graph.
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("tezgah.android.library.compose")
        pluginManager.apply("tezgah.android.hilt")
        dependencies {
            "implementation"(project(":core:ui"))
            "implementation"(project(":core:domain"))
            "implementation"(libs.lib("androidx-lifecycle-runtime-compose"))
            "implementation"(libs.lib("androidx-lifecycle-viewmodel-compose"))
            "implementation"(libs.lib("androidx-navigation-compose"))
            "implementation"(libs.lib("androidx-hilt-viewmodel-compose"))
            "implementation"(libs.lib("coil-compose"))
            "testImplementation"(project(":core:testing"))
        }
    }
}
