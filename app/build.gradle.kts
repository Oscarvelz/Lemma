plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.oscarvelz.lemma"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.oscarvelz.lemma"
        minSdk = 26
        targetSdk = 34
        versionCode = 29
        versionName = "1.9.16"
    }
    // One fixed signing key for every build, kept in the repo (debug.p12),
    // so every future version installs as an update over the previous one.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.p12")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            storeType = "PKCS12"
        }
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
}
