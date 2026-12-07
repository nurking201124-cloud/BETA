plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "uz.beta.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "uz.beta.voice"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "1.4"
        fun env(k: String) = (System.getenv(k) ?: "").trim().replace("\"", "")
        buildConfigField("String", "ELEVEN_KEY", "\"${env("ELEVEN_KEY")}\"")
        buildConfigField("String", "ELEVEN_VOICE", "\"${env("ELEVEN_VOICE")}\"")
        buildConfigField("String", "GEMINI_KEY", "\"${env("GEMINI_KEY")}\"")
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        getByName("debug") {
            storeFile = file("beta-debug.keystore")
            storePassword = "android"
            keyAlias = "beta"
            keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes { release { isMinifyEnabled = false } }
}
