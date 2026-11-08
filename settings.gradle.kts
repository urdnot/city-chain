pluginManagement {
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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "CityGame"
val coreOnly = providers.gradleProperty("coreOnly").orNull?.let { value ->
    require(value == "true" || value == "false") {
        "coreOnly must be true or false, but was '$value'"
    }
    value.toBoolean()
} ?: false

if (!coreOnly) {
    include(":app")
}
include(":game-core")
include(":catalog-tool")
include(":console-game")
