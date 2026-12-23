pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// The recorder's Rust core. A checkout next to this repo whose Android libraries are built (scripts/build-core.sh) is
// used directly; otherwise the AAR comes from GitHub Packages, which needs a token even to read (see README.md).
val recorderDir = file(providers.gradleProperty("chesscam.recorderDir").getOrElse("../ChessCamRecorder"))
val useLocalCore = recorderDir.resolve("native/android/jniLibs").isDirectory

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
        if (!useLocalCore) {
            maven("https://maven.pkg.github.com/Pbatch/ChessCamRecorder") {
                credentials {
                    username = System.getenv("GITHUB_ACTOR")
                    password = System.getenv("GITHUB_TOKEN")
                }
                content { includeGroup("net.chesscam") }
            }
        }
    }
}

rootProject.name = "ChessCamAndroid"
include(":app")

if (useLocalCore) {
    includeBuild(recorderDir.resolve("android")) {
        dependencySubstitution {
            substitute(module("net.chesscam:chesscam-core")).using(project(":"))
        }
    }
}
