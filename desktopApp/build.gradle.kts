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

// The picture beside the clock on Windows.
tasks.processResources { from("icons/icon.png") { rename { "tray.png" } } }

// The core's library travels in the package and is loaded by its place there.
val coreFiles = layout.buildDirectory.dir("coreFiles")
val copyCore by tasks.registering(Copy::class) {
    dependsOn(":shared:buildDesktopCore")
    from(project(":shared").layout.buildDirectory.file("core/desktop/${System.mapLibraryName("cdcsvparser")}"))
    into(coreFiles.map { it.dir("common") })
}

// Only what is packaged names its commit; a run from the build is "dev".
val buildNameFile by tasks.registering(WriteProperties::class) {
    destinationFile = layout.buildDirectory.file("buildName/build.properties")
    @Suppress("UNCHECKED_CAST")
    property("name", rootProject.extra["buildName"] as Provider<String>)
}
val copyBuildName by tasks.registering(Copy::class) {
    from(buildNameFile)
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

// The jars alone, with the graphics library of every system in them: the Windows package is put together from them.
val appJars by tasks.registering(Sync::class) {
    from(configurations.named("runtimeClasspath"), tasks.named("jar"))
    into(layout.buildDirectory.dir("appJars"))
    // Two libraries may call their file the same; the folder in Gradle's cache is the file's hash.
    eachFile { name = file.parentFile.name.take(8) + "-" + name }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(copyCore, copyBuildName) }

// The packaging task does not see a changed resource by itself: the app would keep the core of the build before.
tasks.matching { it.name.startsWith("create") && it.name.endsWith("DistributableImpl") }.configureEach { inputs.dir(coreFiles).withPropertyName("core") }
