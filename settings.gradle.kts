pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "Kizaku-repo"

include(":zaku-sdk")
include(":zaku-packager")
include(":providers:FourKHDHubProvider")
include(":providers:GogoAnimeProvider")
