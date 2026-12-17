import com.google.firebase.appdistribution.gradle.firebaseAppDistribution

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("com.google.firebase.firebase-perf")
    id("com.google.firebase.appdistribution")
}

val defaultApiBaseUrl = "https://tako.lagoshost.com.br/"
val debugApiBaseUrl = project.providers.gradleProperty("TAKO_API_BASE_URL").orElse(defaultApiBaseUrl).get()
val releaseApiBaseUrl = project.providers.gradleProperty("TAKO_API_BASE_URL").orElse(defaultApiBaseUrl).get()
val appVersionCode = project.providers.gradleProperty("TAKO_VERSION_CODE").orElse("1").get().toInt()
val releaseStoreFile = project.providers.gradleProperty("TAKO_RELEASE_STORE_FILE").orNull
val releaseStorePassword = project.providers.gradleProperty("TAKO_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = project.providers.gradleProperty("TAKO_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = project.providers.gradleProperty("TAKO_RELEASE_KEY_PASSWORD").orNull
val hasReleaseSigning = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "com.tako.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tako.app"
        minSdk = 23
        targetSdk = 35
        versionCode = appVersionCode
        versionName = "0.1.0"
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"$debugApiBaseUrl\""
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("stableRelease") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storeType = "PKCS12"
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        getByName("release") {
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiBaseUrl\"")
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("stableRelease")
            firebaseAppDistribution {
                artifactType = "APK"
                groups = System.getenv("FIREBASE_TESTER_GROUPS") ?: ""
                System.getenv("FIREBASE_SERVICE_CREDENTIALS")?.let { serviceCredentialsFile = it }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("io.ktor:ktor-client-core:3.0.3")
    implementation("io.ktor:ktor-client-okhttp:3.0.3")
    implementation("io.ktor:ktor-client-websockets:3.0.3")
    implementation("io.livekit:livekit-android:2.32.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation(platform("com.google.firebase:firebase-bom:34.19.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-config")
    implementation("com.google.firebase:firebase-perf")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
