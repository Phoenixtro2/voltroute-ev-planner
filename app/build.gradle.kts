plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Conditionally apply google-services plugin when app/google-services.json is present
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

base {
    archivesName.set("VoltRouteEV")
}

val resolvedVersionName: String = providers.gradleProperty("appVersionName").orNull
    ?: libs.versions.appVersionName.get()
val resolvedVersionCode: Int = providers.gradleProperty("appVersionCode").orNull?.toIntOrNull()
    ?: libs.versions.appVersionCode.get().toInt()

android {
    namespace = "com.voltroute.evplanner"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.voltroute.evplanner"
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }

        // Optional provider keys & update repository defaults
        buildConfigField("String", "DEFAULT_NLR_API_KEY", "\"\"")
        buildConfigField("String", "DEFAULT_GOOGLE_ROUTES_API_KEY", "\"\"")
        buildConfigField("String", "DEFAULT_GOOGLE_PLACES_API_KEY", "\"\"")
        buildConfigField("String", "DEFAULT_GOOGLE_WEB_CLIENT_ID", "\"\"")
        buildConfigField("String", "DEFAULT_GITHUB_REPO", "\"Phoenixtro2/voltroute-ev-planner\"")
    }

    // Build a single universal 64-bit APK so one artifact installs on Pixel 11 Pro & HP Googlebook 14
    splits {
        abi {
            isEnable = false
        }
    }

    signingConfigs {
        val keystorePath = providers.gradleProperty("RELEASE_KEYSTORE_PATH").orNull
            ?: System.getenv("RELEASE_KEYSTORE_PATH")
        val keystorePassword = providers.gradleProperty("KEYSTORE_PASSWORD").orNull
            ?: System.getenv("KEYSTORE_PASSWORD")
        val keyAliasProp = providers.gradleProperty("KEY_ALIAS").orNull
            ?: System.getenv("KEY_ALIAS")
        val keyPasswordProp = providers.gradleProperty("KEY_PASSWORD").orNull
            ?: System.getenv("KEY_PASSWORD")

        if (!keystorePath.isNullOrBlank() && file(keystorePath).exists() &&
            !keystorePassword.isNullOrBlank() && !keyAliasProp.isNullOrBlank() && !keyPasswordProp.isNullOrBlank()
        ) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = keyAliasProp
                keyPassword = keyPasswordProp
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs(
                    "--add-opens=java.base/java.lang=ALL-UNNAMED",
                    "--add-opens=java.base/java.util=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "--add-opens=java.base/java.security=ALL-UNNAMED",
                    "--add-opens=java.base/java.text=ALL-UNNAMED",
                    "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED"
                )
            }
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Compose BOM 2026.12.00 + Material 3 (Material You)
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    testImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")

    // Core AndroidX, Adaptive Windowing & WorkManager
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.window:window:1.4.0")
    implementation("androidx.graphics:graphics-path:1.0.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    // Android for Cars App Library (Android Auto)
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-projected:1.7.0")

    // Firebase BoM 35.3.0 (Offline-first Firestore + Auth) & Credential Manager Google Sign-In
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // Coroutines & Serialization
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    // Room + Preferences DataStore (16 KB page-size aligned)
    val roomVersion = "2.8.5"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    // Ktor HTTP Client (Photon, OSRM, Open-Meteo, NLR AFDC, GitHub Releases)
    val ktorVersion = "3.1.2"
    implementation("io.ktor:ktor-client-okhttp:$ktorVersion")
    implementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")

    // Debug & Antigravity In-App Bridge
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    debugImplementation(files("/home/droid/.local/lib/antigravity/antigravity-bridge.aar"))

    // Unit, Room, Car App, & Robolectric Compose UI Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("org.conscrypt:conscrypt-openjdk-uber:2.9.0")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.car.app:app-testing:1.7.0")
    testImplementation("androidx.window:window-testing:1.4.0")
    testImplementation("io.ktor:ktor-client-mock:$ktorVersion")
}
