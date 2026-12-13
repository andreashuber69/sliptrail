plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.sliptrail.ocr.api"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 33
    }

    buildFeatures {
        aidl = true
    }
}
