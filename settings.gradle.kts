pluginManagement {
    // Limit plugin lookups on Google to Android and Google artifacts.
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android(\\..*)?")
                includeGroupByRegex("androidx\\..*")
                includeGroupByRegex("com\\.google\\..*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
    // Skip the extra marker request that failed on cold runners. The root plugins block pins the version.
    resolutionStrategy.eachPlugin {
        if (requested.id.id == "org.jetbrains.kotlin.plugin.compose" && requested.version != null) {
            useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${requested.version}")
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Narrio"
include(":app")
