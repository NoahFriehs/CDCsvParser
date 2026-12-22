plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

val composeVersion = "1.13.0"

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

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.compose.runtime:runtime:$composeVersion")
            implementation("org.jetbrains.compose.foundation:foundation:$composeVersion")
            implementation("org.jetbrains.compose.material3:material3:$composeVersion")
            implementation("org.jetbrains.compose.ui:ui:$composeVersion")
            // Res is public API: :app reads the texts through it.
            api("org.jetbrains.compose.components:components-resources:$composeVersion")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.9.0")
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
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-okhttp:3.6.3")
            // The system pickers and the permission request of the screens.
            implementation("androidx.activity:activity-compose:1.13.1")
            implementation("androidx.core:core-ktx:1.19.1")
            // Newer patch releases than the multiplatform artifacts ask for.
            implementation("androidx.navigation:navigation-compose:2.10.2")
            implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
            implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("androidHostTest").dependencies {
            implementation("junit:junit:4.13.2")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
            implementation("io.ktor:ktor-client-mock:3.6.3")
        }
    }
}

compose.resources {
    // :app reads the texts too; its own R stays for the manifest, widgets and notifications.
    publicResClass = true
    packageOfResClass = "at.msd.friehs_bicha.cdcsvparser.shared.resources"
    generateResClass = always
}
