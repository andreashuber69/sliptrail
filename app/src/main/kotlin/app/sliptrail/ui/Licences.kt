package app.sliptrail.ui

/** A library that SlipTrail or its OCR helper is built from, with the licence it comes under. */
internal class Library(val name: String, val licence: String)

internal const val APP_LICENCE =
    "Copyright © 2026 Andreas Huber. SlipTrail is free software under the GNU General Public License, version 3 or " +
        "any later version, with an additional permission to link Google's ML Kit."

/** The open-source libraries of the app and the helper, by the project that makes them. */
internal val LIBRARIES = listOf(
    Library("AndroidX: Activity, CameraX, Compose, Lifecycle, Room, SQLite and others (The Android Open Source Project)", "Apache License 2.0"),
    Library("Kotlin, kotlinx.coroutines and kotlinx.serialization (JetBrains)", "Apache License 2.0"),
    Library("Guava, Dagger, AutoValue and Error Prone annotations, which CameraX brings (Google)", "Apache License 2.0"),
    Library("JSpecify, JSR 305 and javax.inject / jakarta.inject annotations", "Apache License 2.0"),
    Library("Checker Framework annotations", "MIT License"),
)

/** ML Kit is not open source: it comes under Google's own terms. */
internal const val ML_KIT =
    "Text recognition is Google ML Kit, with the Google libraries that come with it. It runs only in the OCR helper " +
        "and is under Google's own terms, not an open-source licence."
