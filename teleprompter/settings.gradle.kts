pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "teleprompter"
include(":core")
// The script matcher (:core) is plain Kotlin and can be tested without the Android SDK.
if (System.getenv("CORE_ONLY") == null) include(":app")
