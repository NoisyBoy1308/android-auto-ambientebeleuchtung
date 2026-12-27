plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "de.ambiente.licht"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "de.ambiente.licht"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.10"
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

// ESP32-Firmware mitliefern: firmware.bin aus dem PlatformIO-Build nach assets kopieren.
// Variante wählbar mit -PfirmwareEnv=testbank (Standard: auto). Ohne Build fehlt die Datei, das Update per App ist dann aus.
val firmwareEnv = (findProperty("firmwareEnv") as String?) ?: "auto"
val bundleFirmware by tasks.registering(Copy::class) {
    from(rootProject.file("../ambiente-esp32/.pio/build/$firmwareEnv/firmware.bin"))
    into(layout.projectDirectory.dir("src/main/assets"))
}
tasks.named("preBuild") { dependsOn(bundleFirmware) }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.car.app:app:1.8.0")
}
