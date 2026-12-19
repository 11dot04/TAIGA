plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.taiga"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "app.taiga"
        minSdk = 26
        targetSdk = 36
        // each CI build is newer than the last, so an update always installs over the old one
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        // a tag build is named after its tag (v0.4.0 -> 0.4.0); other builds carry the run number
        versionName = System.getenv("GITHUB_REF_NAME")?.takeIf { System.getenv("GITHUB_REF_TYPE") == "tag" }?.removePrefix("v")
            ?: "dev.${System.getenv("GITHUB_RUN_NUMBER") ?: "local"}"
    }

    // One fixed key (from GitHub secrets) so every build is an update, not a different app.
    // Without the secrets (local builds) the debug key is used as before.
    val taigaKeystore = System.getenv("TAIGA_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (taigaKeystore != null) {
            create("taiga") {
                storeFile = taigaKeystore
                storePassword = System.getenv("TAIGA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TAIGA_KEY_ALIAS")
                keyPassword = System.getenv("TAIGA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (taigaKeystore != null) signingConfig = signingConfigs.getByName("taiga")
        }
        release {
            // shrink the code and drop what is not used; this is what gets published
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (taigaKeystore != null) "taiga" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

// Firebase turns on only once google-services.json is in app/, so the build works without it.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-text")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    // Both ML Kit models come from Google Play services and download the first time they are needed
    // (the manifest asks for them at install). Bundling them added tens of megabytes per CPU type.
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // cuts the person out of an uploaded photo
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("dev.chrisbanes.haze:haze:2.1.0")
    implementation("dev.chrisbanes.haze:haze-blur:2.1.0")
    implementation("com.google.android.filament:filament-android:1.77.1")
    implementation("com.google.android.filament:filament-utils-android:1.77.1")
    implementation("com.google.android.filament:gltfio-android:1.77.1")
    testImplementation("junit:junit:4.13.2")
}
