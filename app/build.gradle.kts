plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val runNum = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.example.kasiroffline"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.kasiroffline"
        minSdk = 24
        targetSdk = 36
        versionCode = runNum
        versionName = "1.0.$runNum"
    }

    signingConfigs {
        val ksFile = file("kasir.jks")
        if (ksFile.exists()) {
            create("fixedKey") {
                storeFile = ksFile
                storePassword = "kasiroffline123"
                keyAlias = "kasirkey"
                keyPassword = "kasiroffline123"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            val ksFile = file("kasir.jks")
            if (ksFile.exists()) {
                signingConfig = signingConfigs.getByName("fixedKey")
            }
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.02.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    // SQLite dengan Room
    val roomVersion = "2.8.4"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
}
