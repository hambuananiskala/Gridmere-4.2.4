plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.gridmere.autofishing"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.gridmere.autofishing"
        minSdk = 26
        targetSdk = 35
        versionCode = 46
        versionName = "4.2.4-floating-capture-beta"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}


dependencies {
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
