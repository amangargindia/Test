pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        // sherpa-onnx (on-phone natural voices) is published here.
        maven("https://jitpack.io") { content { includeGroup("com.github.k2-fsa") } }
    }
}
rootProject.name = "FocusProject"
include(":app")
// The Russian project (docs/RUSSIAN_PROJECT.md says how to take it out).
include(":russian")
