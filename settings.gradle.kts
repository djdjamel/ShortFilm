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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ShortFilmMaker"

include(":app")
include(":core:common")
include(":core:designsystem")
include(":core:database")
include(":core:camera")
include(":domain")
include(":engine:template")
include(":engine:analyzer")
include(":engine:timeline")
include(":engine:effects")
include(":engine:renderer")
include(":data")
include(":feature:home")
include(":feature:templates")
include(":feature:project")
include(":feature:guided-camera")
include(":feature:editor")
include(":feature:export")
include(":feature:settings")
