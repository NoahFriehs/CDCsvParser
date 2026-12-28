import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    testImplementation(kotlin("test-junit"))
}

kotlin { jvmToolchain(17) }

// The core's library travels in the package and is loaded by its place there.
val coreFiles = layout.buildDirectory.dir("coreFiles")
val copyCore by tasks.registering(Copy::class) {
    dependsOn(":shared:buildDesktopCore")
    from(project(":shared").layout.buildDirectory.file("core/desktop/${System.mapLibraryName("cdcsvparser")}"))
    into(coreFiles.map { it.dir("common") })
}

compose.desktop {
    application {
        mainClass = "at.msd.friehs_bicha.cdcsvparser.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "CDCsvParser"
            packageVersion = "1.0.0"
            appResourcesRootDir.set(coreFiles)
            // jlink keeps only what is named: German dates and numbers, https, the settings store's file access.
            modules("jdk.localedata", "jdk.crypto.ec", "jdk.unsupported", "java.naming", "java.sql")
            linux { iconFile.set(file("icons/icon.png")) }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(copyCore) }

// The packaging task does not see a changed resource by itself: the app would keep the core of the build before.
tasks.matching { it.name.startsWith("create") && it.name.endsWith("DistributableImpl") }.configureEach { inputs.dir(coreFiles).withPropertyName("core") }
