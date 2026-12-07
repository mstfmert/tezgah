pluginManagement {
    // The server image builds without an Android SDK, so it leaves out the Android build logic too.
    if (System.getenv("TEZGAH_SERVER_ONLY") != "true") includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "tezgah"
include(":shared", ":server")

if (providers.environmentVariable("TEZGAH_SERVER_ONLY").orNull != "true") {
    include(":app")
    include(":core:data", ":core:domain", ":core:ui", ":core:testing")
    include(":feature:home", ":feature:favorites", ":feature:listing", ":feature:sell", ":feature:chat", ":feature:account")
    include(":baselineprofile")
}
