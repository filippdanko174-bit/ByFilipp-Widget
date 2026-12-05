plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Every CI build gets a higher versionCode (the Actions run number), so a new APK is installed
// as an update over the previous one instead of asking to uninstall first.
val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

// Permanent signing key, provided by CI through environment variables (GitHub Secrets).
// Values are trimmed: a space or newline pasted into a secret would break the password.
// Without them (local builds) the standard debug key is used.
fun env(name: String): String? = System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }
val ksPath: String? = env("KEYSTORE_PATH")

android {
    namespace = "com.byfilipp.widget"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.byfilipp.widget"
        minSdk = 26
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.0.$runNumber"
    }

    signingConfigs {
        create("ci") {
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = env("KEYSTORE_PASSWORD")
                keyAlias = env("KEY_ALIAS")
                keyPassword = env("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (ksPath != null) signingConfig = signingConfigs.getByName("ci")
        }
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("com.google.android.material:material:1.12.0")
}
