plugins {
    id("com.android.application") version "9.3.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10"
}

android {
    namespace = "org.fot.psalter"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.fot.psalter"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "0.2.0"
    }

    val keyDir = file(System.getProperty("user.home") + "/.android/psalter-release")
    val signingKey = keyDir.resolve("psalter.p12")
    if (signingKey.isFile) {
        signingConfigs.create("psalter") {
            storeFile = signingKey
            storePassword = keyDir.resolve("password").readText().trim()
            keyAlias = "psalter"
            keyPassword = storePassword
        }
    }
    buildTypes {
        getByName("release") {
            applicationIdSuffix = ".reader"
            signingConfig = signingConfigs.findByName("psalter")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
