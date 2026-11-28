pluginManagement {
    repositories {
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeGroupByRegex("ru\\.lukesv\\.shared.*") }
        }
        gradlePluginPortal()
    }
}

plugins {
    id("ru.lukesv.shared.dependencies") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeGroup("ru.lukesv.auth") }
        }
    }
    versionCatalogs {
        named("libs") {
            library("auth-shared", "ru.lukesv.auth", "shared").version("1.0.0")
        }
    }
}

rootProject.name = "web-bff"

include("app")
