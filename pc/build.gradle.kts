import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21"
    id("org.jetbrains.compose") version "1.8.2"
}

group = "com.mouara.music"
version = "2.2.3"

// Heavy build output lives outside OneDrive so it does not sync gigabytes.
layout.buildDirectory.set(file("${System.getenv("LOCALAPPDATA")}/MuaraTools/build-mouara-pc/app"))

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.addAll(
            "-opt-in=kotlin.RequiresOptIn",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
        )
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.components.resources)

    implementation("com.github.MetrolistGroup.innertubex:innertubex:v0.13.2")
    implementation("io.ktor:ktor-client-okhttp:3.6.0")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.0")
    implementation("io.ktor:ktor-client-encoding:3.6.0")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")

    implementation("com.google.zxing:core:3.5.3")
    implementation("io.github.jaredmdobson:concentus:1.0.2")
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
    implementation("org.slf4j:slf4j-nop:2.0.17")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("net.java.dev.jna:jna-platform:5.17.0")
    implementation("io.github.kdroidfilter:composewebview:1.0.0-beta-02") { exclude(group = "org.jetbrains.skiko") }

    testImplementation("junit:junit:4.13.2")
}

tasks.withType<Test> {
    testLogging { events("passed", "failed", "standardOut", "standardError"); showStandardStreams = true }
}

compose.desktop {
    application {
        mainClass = "com.mouara.music.MainKt"
        jvmArgs += listOf("-Xmx768m", "-Dfile.encoding=UTF-8")
        // Developer switches for a `run`, e.g. -PmouaraArgs="-Dmouara.shot=C:/tmp/a.png -Dmouara.nav=settings"
        (project.findProperty("mouaraArgs") as String?)?.split(" ")?.filter { it.isNotBlank() }?.let { jvmArgs += it }
        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "Mouara"
            packageVersion = "2.2.3"
            description = "Mouara — YouTube Music player"
            vendor = "Mouara"
            licenseFile.set(project.file("licenses/GPL-3.0.txt"))
            modules("java.instrument", "java.management", "jdk.management", "jdk.unsupported", "java.net.http", "java.naming", "java.logging", "jdk.crypto.ec")
            windows {
                iconFile.set(project.file("icons/mouara.ico"))
                menuGroup = "Mouara"
                shortcut = true
                menu = true
                perUserInstall = true
                upgradeUuid = "6f0c7c2e-5f0b-4f9e-9b55-3d1c1a7e4b10"
            }
        }
    }
}
