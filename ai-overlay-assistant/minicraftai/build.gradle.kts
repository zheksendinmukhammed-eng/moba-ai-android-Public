plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.nushackers.Minicraft"
    compileSdk = 34

    defaultConfig {
        applicationId = "eng.zheksendin.minicraftai"
        minSdk = 21
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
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
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
}
