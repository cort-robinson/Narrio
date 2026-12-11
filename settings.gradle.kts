pluginManagement {
    repositories {
        google()
        // Cold GitHub runners can hit Maven Central's rate limit. Try Google's mirror first in test jobs.
        if (System.getenv("NARRIO_CI_MAVEN_MIRROR") == "true") {
            maven("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        if (System.getenv("NARRIO_CI_MAVEN_MIRROR") == "true") {
            maven("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
    }
}
rootProject.name = "Narrio"
include(":app")
