plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.onemore.arcade.filament"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.onemore.arcade.filament"
        minSdk = 31
        targetSdk = 35
        versionCode = 16
        versionName = "0.4.0-filament-rt"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    androidResources {
        noCompress += listOf("glb", "ogg")
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui:1.8.0")
    implementation("androidx.compose.ui:ui-graphics:1.8.0")
    implementation("androidx.compose.foundation:foundation:1.8.0")
    implementation("androidx.compose.material3:material3:1.3.2")

    // Google Filament AAA Mobile PBR 3D Engine + glTF 2.0 / GLB loader & Animator
    implementation("com.google.android.filament:filament-android:1.70.0")
    implementation("com.google.android.filament:gltfio-android:1.70.0")
    implementation("com.google.android.filament:filament-utils-android:1.70.0")
}
