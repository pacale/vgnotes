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

rootProject.name = "NoteBelle"

include(":app")
include(":core:common")
include(":core:model")
include(":core:data")
include(":core:designsystem")
include(":core:security")
include(":engine:ink")
include(":engine:document")
include(":engine:pdf")
include(":engine:audio")
include(":recognition:shape")
include(":recognition:hwr")
include(":recognition:ocr")
include(":feature:home")
include(":feature:editor")
include(":feature:search")
include(":feature:library")
include(":feature:settings")
include(":feature:backup")
include(":feature:presentation")
include(":import:pptx")
include(":import:starnote")
include(":export")
include(":sync")
include(":benchmark")
