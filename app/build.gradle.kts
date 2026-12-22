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


val notificationToneB64File = file("notification_tone.wav.b64")
val notificationToneResDirFile = file("build/generated/notificationTone/res")
tasks.register("generateNotificationTone") {
    inputs.file(notificationToneB64File)
    outputs.dir(notificationToneResDirFile)
    doLast {
        val bytes = java.util.Base64.getMimeDecoder()
            .decode(notificationToneB64File.readText())
        val out = java.io.File(
            notificationToneResDirFile, "raw/notification_tone.wav"
        )
        out.parentFile.mkdirs()
        out.writeBytes(bytes)
    }
}
tasks.configureEach {
    if (name.endsWith("Resources") || name == "preBuild") {
        dependsOn("generateNotificationTone")
    }
}
