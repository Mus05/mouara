plugins {
    id("com.android.application") version "8.9.3" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
}

// Heavy build output lives outside OneDrive so it does not sync gigabytes.
allprojects {
    layout.buildDirectory.set(file("${System.getenv("LOCALAPPDATA")}/MuaraTools/build-mouara-car/${project.name}"))
}
