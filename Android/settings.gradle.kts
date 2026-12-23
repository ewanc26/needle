pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    @Suppress("UnstableApiUsage")
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "redthat-android"
include(":app")
include(":shared")

// Android/ is the only Gradle root; the shared core lives beside it.
project(":shared").projectDir = java.io.File(rootDir, "../shared")
