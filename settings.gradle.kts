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

rootProject.name = "LocalShare"

include(":app")
include(":core:common")
include(":core:database")
include(":core:datastore")
include(":core:network")
include(":core:security")
include(":core:ui")
include(":core:permissions")
include(":core:files")
include(":core:transfer")
include(":core:discovery")
include(":core:pairing")
include(":core:notifications")
include(":feature:home")
include(":feature:send")
include(":feature:receive")
include(":feature:files")
include(":feature:history")
include(":feature:devices")
include(":feature:settings")
include(":feature:websharing")
