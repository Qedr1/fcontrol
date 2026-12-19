pluginManagement {
    repositories {
        google()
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

rootProject.name = "fcontrol"
rootProject.buildFileName = "build_T4.gradle.kts"
include(":app")
project(":app").buildFileName = "build_T4.gradle.kts"
