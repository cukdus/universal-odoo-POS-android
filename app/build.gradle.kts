plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "id.distrosaja.pos"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.distrosaja.pos"
        minSdk = 26
        targetSdk = 34
        versionCode = 17
        versionName = "0.13.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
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
    // Odoo JSON-RPC (/jsonrpc) — OkHttp 4.12.0, used by OdooClient.
    implementation(libs.okhttp)

    // NOTE: kotlinx-serialization-json and DataStore Preferences were
    // declared in v0.1.0 but are NOT used: JSON is parsed with org.json
    // (built into Android) and settings are stored in SharedPreferences
    // (+ Android Keystore for the password, see SecureStore). They stay
    // in libs.versions.toml for a future Gradle build if ever needed.
}
