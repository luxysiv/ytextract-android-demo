plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.ytextractdemo"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.ytextractdemo"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    // org.json thật cho unit test JVM (android.jar chỉ có stub org.json).
    testImplementation("org.json:json:20250517")
    testImplementation("junit:junit:4.13.2")
}
