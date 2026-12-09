plugins {
    alias(libs.plugins.android.application)
}

kotlin {
    jvmToolchain(21)
}

android {
    namespace = "ledger.receipt.ocr"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "ledger.receipt.ocr"
        minSdk = 33
        targetSdk = 37
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = System.getenv("VERSION_NAME") ?: "0.0.0-dev"
        ndk { abiFilters += "arm64-v8a" }
    }
}

dependencies {
    implementation(project(":ocr-api"))
    implementation(libs.mlkit.text.recognition)
    testImplementation(libs.junit)
}
