plugins {
    kotlin("jvm")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // Font hasil uji disimpan di sini supaya bisa divalidasi dengan alat luar (fontTools / OTS).
    systemProperty("afm.testOut", layout.buildDirectory.dir("test-fonts").get().asFile.absolutePath)
    testLogging { events("passed", "failed", "skipped"); showStandardStreams = true }
}
