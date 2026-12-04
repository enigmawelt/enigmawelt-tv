plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}

// Build-Ausgaben nicht im OpenCloud-Sync-Ordner ablegen
val buildRoot = file("${System.getProperty("user.home")}/Library/Caches/enigmawelt-tv-build")
allprojects {
    layout.buildDirectory.set(File(buildRoot, project.name))
}
