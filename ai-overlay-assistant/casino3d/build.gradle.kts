plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val natives by configurations.creating

android {
    namespace = "eng.zheksendin.casino3d"
    compileSdk = 34

    defaultConfig {
        applicationId = "eng.zheksendin.casino3d"
        minSdk = 26
        targetSdk = 34
        versionCode = 14
        versionName = "3.2.0"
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
    sourceSets {
        getByName("main") {
            jniLibs.srcDir("libs")
        }
    }
}

dependencies {
    implementation("com.badlogicgames.gdx:gdx-backend-android:1.12.1")
    implementation("com.badlogicgames.gdx:gdx:1.12.1")
    implementation("com.github.mgsx-dev.gdx-gltf:gltf:2.3.0")
    natives("com.badlogicgames.gdx:gdx-platform:1.12.1:natives-armeabi-v7a")
    natives("com.badlogicgames.gdx:gdx-platform:1.12.1:natives-arm64-v8a")
    natives("com.badlogicgames.gdx:gdx-platform:1.12.1:natives-x86_64")
    natives("com.badlogicgames.gdx:gdx-platform:1.12.1:natives-x86")
}

tasks.register("copyAndroidNatives") {
    doFirst {
        for (abi in listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")) {
            file("libs/" + abi).mkdirs()
        }
        configurations.getByName("natives").files.forEach { jar ->
            val name = jar.name
            val abi = when {
                name.contains("natives-arm64-v8a") -> "arm64-v8a"
                name.contains("natives-armeabi-v7a") -> "armeabi-v7a"
                name.contains("natives-x86_64") -> "x86_64"
                name.contains("natives-x86") -> "x86"
                else -> null
            }
            if (abi != null) {
                copy {
                    from(zipTree(jar))
                    into(file("libs/" + abi))
                    include("*.so")
                }
            }
        }
    }
}

tasks.named("preBuild") {
    dependsOn("copyAndroidNatives")
}
