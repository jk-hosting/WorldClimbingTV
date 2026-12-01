pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
rootProject.name = "WorldClimbingTV"
include(":app")

// SmartTube playback engine. Sources come unmodified from the ../SmartTube submodule;
// the build files under engine/ are ours (AGP 8 / Kotlin 1.9). Updating the engine is a
// submodule bump. If upstream adds a module or a library, add it here / in that build file.
listOf(
    "commons-io",
    "j2v8",
    "sharedutils",
    "mediaserviceinterfaces",
    "youtubeapi",
    "exo-core",
    "exo-dash",
    "exo-hls",
    "exo-sabr",
    "exo-ui",
    "exo-okhttp",
).forEach { include(":engine:$it") }
