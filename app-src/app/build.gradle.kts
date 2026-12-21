plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.gorditaancha.radar"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.gorditaancha.radar"
        minSdk = 26          // Android 8.0 o superior
        targetSdk = 35
        versionCode = 12
        versionName = "0.7.1"
    }

    // Firma fija para que cada versión nueva se instale encima de la anterior
    // sin perder palabras clave ni historial. No es una credencial sensible:
    // solo identifica a la app para el instalador de Android.
    signingConfigs {
        create("radar") {
            storeFile = file("../keystore/radar.jks")
            storePassword = "gorditaancha"
            keyAlias = "radar"
            keyPassword = "gorditaancha"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("radar")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("radar")
        }
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
