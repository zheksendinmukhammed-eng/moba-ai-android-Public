plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.aioverlay"
    compileSdk = 34

    defaultConfig {
        applicationId = "eng.zheksendin.aioverlay"
        minSdk = 26
        targetSdk = 34
        versionCode = 29
        versionName = "0.11.0"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("APK_KEYSTORE")
                ?: "${rootProject.projectDir}/signing/release.keystore"
            storeFile = file(keystorePath)
            storeType = "PKCS12"
            storePassword = System.getenv("APK_STORE_PASSWORD") ?: "ai-overlay-signing-2026"
            keyAlias = System.getenv("APK_KEY_ALIAS") ?: "ai-overlay"
            keyPassword = System.getenv("APK_STORE_PASSWORD") ?: "ai-overlay-signing-2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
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
        viewBinding = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
}
