import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

// Values from local.properties (CI writes them from Secrets):
//  signing.*        -> release signing keystore
//  default.*        -> optional preset model config baked into BuildConfig
val localProps = Properties()
val localPropsFile = rootProject.file("local.properties")
if (localPropsFile.exists()) localPropsFile.inputStream().use { localProps.load(it) }

fun prop(key: String): String = localProps.getProperty(key) ?: ""

fun qString(s: String): String =
    "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

android {
    namespace = "com.agnet.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.agnet.app"
        minSdk = 26
        versionCode = 2
        versionName = "1.1.0"
        // targetSdk 28 is intentional: Android 10+ blocks exec() of files in the app's
        // writable data dir for apps targeting 29+. proot needs to exec binaries inside
        // the downloaded rootfs (which lives in filesDir), so we keep the legacy target.
        targetSdk = 28
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            abiFilters += "arm64-v8a"
        }

        buildConfigField("String", "DEFAULT_PROVIDER", qString(prop("default.provider")))
        buildConfigField("String", "DEFAULT_BASE_URL", qString(prop("default.base.url")))
        buildConfigField("String", "DEFAULT_API_KEY", qString(prop("default.api.key")))
        buildConfigField("String", "DEFAULT_MODEL", qString(prop("default.model")))
    }

    packaging {
        jniLibs {
            // Keep libproot.so as an executable file and extract it to nativeLibraryDir.
            useLegacyPackaging = true
            keepDebugSymbols += "**/libproot.so"
        }
    }

    // Fixed debug keystore (public debug key, not a secret) so every CI build of the debug
    // APK has the same signature and can be installed over the previous build.
    signingConfigs {
        create("agenticDebug") {
            storeFile = rootProject.file("app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("agenticDebug")
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

// Release signing: read signing.* from local.properties (CI writes it from secrets)
val keystorePath = prop("signing.keystore")
if (keystorePath.isNotBlank() && rootProject.file(keystorePath).exists()) {
    android.signingConfigs.create("release") {
        storeFile = rootProject.file(keystorePath)
        storePassword = prop("signing.store.password")
        keyAlias = prop("signing.key.alias")
        keyPassword = prop("signing.key.password")
    }
    android.buildTypes["release"].signingConfig = android.signingConfigs["release"]
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-util")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.10.1")

    // Rootfs archive extraction (tar.gz / tar.xz / tar.bz2)
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
