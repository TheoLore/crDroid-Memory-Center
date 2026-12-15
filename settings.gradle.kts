pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "crDroidMemoryCenter"

include(
    ":system-stubs",
    ":core:compatibility",
    ":core:diagnostics",
    ":core:system",
    ":core:monitor",
    ":core:apps",
    ":core:sleep",
    ":core:engine",
    ":core:performance",
    ":app"
)
