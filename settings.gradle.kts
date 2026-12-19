pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "parfait"

// Everything of parfait's that isn't a screen (talking to Bluesky, signing in, what a post is and
// how its text is cut up), as ParfaitKit is on iOS: plain Kotlin, tested on the JVM in seconds.
include(":kit")
// The app built on it.
include(":app")
