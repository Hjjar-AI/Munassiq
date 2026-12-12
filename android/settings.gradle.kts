pluginManagement {
    // AGP 8.13.2 bundles D8/R8 8.13.19, so use a release that supports Kotlin 2.4.
    buildscript {
        repositories { google(); mavenCentral() }
        dependencies { classpath("com.android.tools:r8:9.1.57") }
    }
    repositories {
        google { content { excludeGroup("org.jetbrains.kotlin") } }
        mavenCentral()
        gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            // Resolve the published Kotlin implementations without a separate marker lookup.
            val version = requested.version ?: return@eachPlugin
            when (requested.id.id) {
                "org.jetbrains.kotlin.android" -> useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:$version")
                "org.jetbrains.kotlin.plugin.compose" -> useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$version")
                else -> Unit
            }
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Munassiq"
include(":app")
