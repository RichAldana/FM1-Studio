plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.fm1mix"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.fm1mix"
        minSdk = 31
        targetSdk = 35
        versionCode = 168
        versionName = "0.88.1"
        ndk { abiFilters += "arm64-v8a" }
    }
    // a fixed debug key, so that a new build installs over the previous one
    signingConfigs {
        getByName("debug") {
            // A published version is signed with the private key (the release workflow decodes it and sets these);
            // everything else (a build on a computer, a test) keeps the public debug key.
            val ks = System.getenv("FM1_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("FM1_KS_PASS")
                keyAlias = System.getenv("FM1_KEY_ALIAS") ?: "fm1mix"
                keyPassword = System.getenv("FM1_KS_PASS")
            } else {
                storeFile = file("debug.keystore")
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("debug") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // libfm1mix.so is built by ../build-native.sh into src/main/jniLibs/arm64-v8a
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")
}
