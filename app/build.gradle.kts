plugins {
    jacoco
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

kotlin {
    jvmToolchain(21)
}

android {
    namespace = "app.sliptrail"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.sliptrail"
        minSdk = 33
        targetSdk = 37
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = System.getenv("VERSION_NAME") ?: "0.0.0-dev"
        // An emulator on a PC needs x86_64 (-Pabi=x86_64); the phones run arm64-v8a.
        ndk { abiFilters += providers.gradleProperty("abi").getOrElse("arm64-v8a") }
    }

    val releaseSigning = System.getenv("KEYSTORE_FILE")?.let { keystore ->
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }

    // AGP counts coverage only in the build type that its (here unused) instrumented tests run against.
    testBuildType = "coverage"

    buildTypes {
        // The build of the full test run (docs/TESTING.md): the debug build with JaCoCo's counters in its classes.
        create("coverage") {
            initWith(getByName("debug"))
            enableAndroidTestCoverage = true
            matchingFallbacks += "debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), rootProject.file("proguard-rules.pro"))
            signingConfig = releaseSigning
        }
    }

    buildFeatures {
        aidl = true
        compose = true
    }

    testOptions {
        // The Compose runtime that a test runs logs through android.util.Log.
        unitTests.isReturnDefaultValues = true
        // The UI tests (Robolectric) read the app's texts.
        unitTests.isIncludeAndroidResources = true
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
            output.outputFileName = output.versionName.zip(output.versionCode) { name, code -> "sliptrail-$name.$code$suffix.apk" }
        }
    }
}

// Robolectric loads the app's classes itself, without a location, which JaCoCo leaves out unless told otherwise.
tasks.withType<Test>().configureEach {
    configure<JacocoTaskExtension> {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}

// The report of what a test run executed in the coverage build: scripts/maestro-device.sh and scripts/coverage-pull.sh
// put the counters of the device into build/coverage. The classes are those that AGP instrumented, before it did.
tasks.register<JacocoReport>("coverageReport") {
    group = "verification"
    description = "Reports the coverage files in build/coverage as HTML and XML in build/reports/coverage."
    dependsOn("compileCoverageKotlin", ":core:classes")
    val core = project(":core")
    executionData(fileTree(layout.buildDirectory.dir("coverage")) { include("*.exec") })
    classDirectories.from(
        fileTree(layout.buildDirectory.dir("intermediates/built_in_kotlinc/coverage/compileCoverageKotlin/classes")) {
            exclude("app/sliptrail/coverage/**", "app/sliptrail/data/*_Impl*")
        },
        fileTree(core.layout.buildDirectory.dir("classes/kotlin/main")),
    )
    sourceDirectories.from("src/main/kotlin", core.file("src/main/kotlin"))
    reports {
        xml.required = true
        html.outputLocation = layout.buildDirectory.dir("reports/coverage/html")
        xml.outputLocation = layout.buildDirectory.file("reports/coverage/coverage.xml")
    }
}

// Schema files are committed, so that later migrations can be tested against every released version.
room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":ocr-api"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.compose)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.sqlite.bundled.jvm)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
}
