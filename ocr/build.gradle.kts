plugins {
    alias(libs.plugins.android.application)
}

kotlin {
    jvmToolchain(21)
}

android {
    namespace = "app.sliptrail.ocr"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.sliptrail.ocr"
        minSdk = 33
        targetSdk = 37
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = System.getenv("VERSION_NAME") ?: "0.0.0-dev"
        // An emulator on a PC needs x86_64 (-Pabi=x86_64); the phones run arm64-v8a.
        ndk { abiFilters += providers.gradleProperty("abi").getOrElse("arm64-v8a") }
    }

    // The main app's key: the OCR service only accepts apps signed with the same key.
    val releaseSigning = System.getenv("KEYSTORE_FILE")?.let { keystore ->
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), rootProject.file("proguard-rules.pro"))
            signingConfig = releaseSigning
        }
    }
}

// The APK files say what they are and which version (#169): sliptrail-1.2.0.35.apk, sliptrail-1.2.0.35-debug.apk.
androidComponents {
    onVariants { variant ->
        val suffix = when {
            variant.buildType != "release" -> "-${variant.buildType}"
            System.getenv("KEYSTORE_FILE") == null -> "-unsigned"
            else -> ""
        }
        for (output in variant.outputs) {
            output.outputFileName = output.versionName.zip(output.versionCode) { name, code -> "sliptrail-ocr-$name.$code$suffix.apk" }
        }
    }
}

dependencies {
    implementation(project(":ocr-api"))
    implementation(libs.mlkit.text.recognition)
    testImplementation(libs.junit)
}
