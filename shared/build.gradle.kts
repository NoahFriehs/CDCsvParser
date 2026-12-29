import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

val composeVersion = "1.13.0"

// The Apple SDK is needed to build the core for iOS and to read its C
// header: only a Mac binds it. Elsewhere the iOS code compiles against a
// stand-in, so its klibs stay a check on every host.
val isMac = System.getProperty("os.name").startsWith("Mac")
val coreSources = rootProject.file("app/src/main/cpp")

fun KotlinNativeTarget.coreBuildDir() = layout.buildDirectory.dir("core/$targetName").get().asFile

/** Builds the C++ core as a static library for this target. */
fun KotlinNativeTarget.coreTask(sysroot: String) =
    tasks.register<Exec>("buildCore${targetName.replaceFirstChar { it.uppercase() }}") {
        val out = coreBuildDir()
        val project = rootProject.file("iosApp/core")
        inputs.dir(coreSources)
        inputs.dir(project)
        outputs.file(File(out, "libnfcore.a"))
        commandLine(
            "bash", "-c",
            "cmake -S '$project' -B '$out' -DCMAKE_SYSTEM_NAME=iOS -DCMAKE_OSX_ARCHITECTURES=arm64 " +
                "-DCMAKE_OSX_SYSROOT=$sysroot -DCMAKE_OSX_DEPLOYMENT_TARGET=16.0 -DCMAKE_BUILD_TYPE=Release " +
                "&& cmake --build '$out' --target nfcore -j 4",
        )
    }

kotlin {
    android {
        namespace = "at.msd.friehs_bicha.cdcsvparser.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26
        // Compose resources need Android resource processing.
        androidResources { enable = true }
        // Framework calls (Log, ...) in host tests answer defaults.
        withHostTest { isReturnDefaultValues = true }
    }

    jvm("desktop")

    listOf(iosArm64() to "iphoneos", iosSimulatorArm64() to "iphonesimulator").forEach { (target, sysroot) ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
        if (isMac) {
            val core = target.coreTask(sysroot)
            target.compilations.getByName("main").cinterops.create("nfcore") {
                definitionFile.set(file("src/nativeInterop/cinterop/nfcore.def"))
                includeDirs(coreSources)
                extraOpts("-libraryPath", target.coreBuildDir().absolutePath)
                tasks.named(interopProcessingTaskName) { dependsOn(core) }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.compose.runtime:runtime:$composeVersion")
            implementation("org.jetbrains.compose.foundation:foundation:$composeVersion")
            implementation("org.jetbrains.compose.ui:ui-backhandler:$composeVersion")
            implementation("org.jetbrains.compose.material3:material3:$composeVersion")
            implementation("org.jetbrains.compose.ui:ui:$composeVersion")
            // Res is public API: :app reads the texts through it.
            api("org.jetbrains.compose.components:components-resources:$composeVersion")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.9.1")
            // Path is part of the file helpers :app calls.
            api("org.jetbrains.kotlinx:kotlinx-io-core:0.9.3")
            implementation("org.jetbrains.kotlinx:atomicfu:0.33.0")
            implementation("org.kotlincrypto.hash:sha2:0.8.0")
            implementation("io.ktor:ktor-client-core:3.6.3")
            implementation("androidx.datastore:datastore-preferences-core:1.3.0")
            implementation("androidx.lifecycle:lifecycle-viewmodel:2.11.1")
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
            implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
            implementation("org.jetbrains.androidx.navigation:navigation-compose:2.10.0")
            // The last release under this name; Android resolves it to androidx's own.
            implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
            // Charts.
            implementation("com.patrykandpatrick.vico:compose-m3:3.4.0")
        }
        // Plain JVM code of Android and the desktop; Skia, which draws on iOS and the desktop. Folders, not
        // intermediate source sets: each target compiles them with its own libraries.
        androidMain { kotlin.srcDir("src/jvmSharedMain/kotlin") }
        getByName("desktopMain") {
            kotlin.srcDir("src/jvmSharedMain/kotlin")
            kotlin.srcDir("src/skikoMain/kotlin")
            dependencies {
                implementation("io.ktor:ktor-client-okhttp:3.6.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
                // The line of pdfbox-android, so a statement gives the same lines as on the phone.
                implementation("org.apache.pdfbox:pdfbox:2.0.35")
                api(compose.desktop.currentOs)
            }
        }
        getByName("desktopTest").dependencies { implementation(kotlin("test-junit")) }
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-okhttp:3.6.3")
            // The system pickers and the permission request of the screens.
            implementation("androidx.activity:activity-compose:1.13.1")
            implementation("androidx.core:core-ktx:1.20.0")
            // Newer patch releases than the multiplatform artifacts ask for.
            implementation("androidx.navigation:navigation-compose:2.10.2")
            implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
            implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
        }
        iosMain {
            kotlin.srcDir(if (isMac) "src/iosCoreMain/kotlin" else "src/iosNoCoreMain/kotlin")
            kotlin.srcDir("src/skikoMain/kotlin")
            dependencies {
                implementation("io.ktor:ktor-client-darwin:3.6.3")
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
        }
        getByName("androidHostTest").dependencies {
            implementation("junit:junit:4.13.2")
            implementation("io.ktor:ktor-client-mock:3.6.3")
        }
    }
}

/** The C++ core with its JNI entry for this computer's JVM: the desktop app loads it by path. */
val buildDesktopCore by tasks.registering(Exec::class) {
    val project = rootProject.file("desktopApp/core")
    val out = layout.buildDirectory.dir("core/desktop").get().asFile
    inputs.dir(coreSources)
    inputs.dir(project)
    outputs.file(File(out, System.mapLibraryName("cdcsvparser")))
    val cmake = providers.gradleProperty("cmake").orElse("cmake").get()
    commandLine(
        "bash", "-c",
        "'$cmake' -S '$project' -B '$out' -DCMAKE_BUILD_TYPE=Release -DJAVA_HOME='${System.getProperty("java.home")}' && '$cmake' --build '$out' -j 4",
    )
}

tasks.named<Test>("desktopTest") {
    // The shared tests read numbers in English, as on Android.
    systemProperty("user.language", "en")
    systemProperty("user.country", "US")
    exclude("**/DesktopCore*Test*")
}

/** The whole app with the real core: a process per class, since each fills the app's singletons. */
val desktopAppTest by tasks.registering(Test::class) {
    val all = tasks.named<Test>("desktopTest").get()
    testClassesDirs = all.testClassesDirs
    classpath = all.classpath
    include("**/DesktopCore*Test*")
    forkEvery = 1
    maxParallelForks = 3
    // A proxy nobody listens at: a price that arrives in the middle would change the figures.
    listOf("http", "https").forEach {
        systemProperty("$it.proxyHost", "127.0.0.1")
        systemProperty("$it.proxyPort", "9")
    }
    // An input, not only a dependency: another core must run the tests again.
    inputs.files(buildDesktopCore)
    // The JVM hands the user's locale to C code: a decimal comma there would reach the core.
    environment("LC_ALL", "de_AT.UTF-8")
    systemProperty("cdcsvparser.core", layout.buildDirectory.file("core/desktop/${System.mapLibraryName("cdcsvparser")}").get().asFile.path)
}

// CI picks an installed simulator (the runner image decides which exist).
providers.gradleProperty("iosSimDevice").orNull?.let { sim ->
    tasks.withType<KotlinNativeSimulatorTest>().configureEach { device.set(sim) }
}

compose.resources {
    // :app reads the texts too; its own R stays for the manifest, widgets and notifications.
    publicResClass = true
    packageOfResClass = "at.msd.friehs_bicha.cdcsvparser.shared.resources"
    generateResClass = always
}

// The expected texts are English: a German system must not fail them. Tests of another locale set their own.
tasks.withType<Test>().configureEach {
    systemProperty("user.language", "en")
    systemProperty("user.country", "US")
}
