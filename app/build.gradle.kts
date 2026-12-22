plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.waqas.sudanservices"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.waqas.sudanservices"
        minSdk = 24
        targetSdk = 34
        versionCode = 6
        versionName = "1.2.3"
        testInstrumentationRunner = "android.test.InstrumentationTestRunner"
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
    // No runtime third-party libraries: the app uses only the Android SDK
    // (HttpURLConnection + org.json) and the Kotlin standard library.
    // Firebase is reached through its official REST APIs, so no Firebase
    // SDK is needed at runtime.
    testImplementation("junit:junit:4.13.2")
    // Real org.json for local unit tests only (the android.jar stub throws).
    testImplementation("org.json:json:20240303")
}

android {
    sourceSets {
        getByName("main") {
            res.srcDir("build/generated/notificationTone/res")
        }
    }
}




val notificationToneBytes = java.util.Base64.getMimeDecoder()
    .decode(file("notification_tone.wav.b64").readText())
val notificationToneOut = file(
    "build/generated/notificationTone/res/raw/notification_tone.wav"
)
notificationToneOut.parentFile.mkdirs()
notificationToneOut.writeBytes(notificationToneBytes)
