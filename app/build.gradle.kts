import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
}

// Hanya untuk lingkungan tanpa akses ke Google Maven: -PoffineCompileCheck=true
if (providers.gradleProperty("offlineCompileCheck").isPresent) {
    configurations.all {
        exclude(group = "androidx.annotation")
        exclude(group = "androidx.lifecycle")
        exclude(group = "androidx.arch.core")
        exclude(group = "androidx.collection")
    }
}

compose.desktop {
    application {
        mainClass = "com.jodmdia.autofontmaker.app.MainKt"
        jvmArgs += listOf("-Xmx2g")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "AutoFontMaker"
            packageVersion = "1.0.0"
            description = "Ubah gambar huruf menjadi file font TTF/OTF"
            copyright = "© 2026 Ciptara AI Studio"
            vendor = "Ciptara AI Studio"
            modules("java.desktop", "java.datatransfer")
            windows {
                menuGroup = "Auto Font Maker"
                shortcut = true
                menu = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6f0b8a52-3c1e-4d7a-9e55-2a1c6b7d9f10"
                iconFile.set(project.file("icons/app.ico"))
            }
            linux {
                iconFile.set(project.file("icons/app.png"))
            }
        }
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    systemProperty("afm.shots", layout.buildDirectory.dir("ui-shots").get().asFile.absolutePath)
    testLogging { events("passed", "failed", "skipped"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
