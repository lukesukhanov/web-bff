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
    id("ru.lukesv.shared.dependencies") version "0.0.0-SNAPSHOT"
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
            library("auth-shared", "ru.lukesv.auth", "shared").version("0.0.0-SNAPSHOT")
        }
    }
}

rootProject.name = "web-bff"

include("app")
