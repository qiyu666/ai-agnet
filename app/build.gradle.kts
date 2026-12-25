plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Load the CI signing keystore (committed) so every build signs with the same key.
val keystorePropsFile = file("../keystore.properties")
val ks: Map<String, String> = if (keystorePropsFile.exists()) {
    keystorePropsFile.readLines().associate { line ->
        val i = line.indexOf('=')
        if (i < 0) "" to "" else line.substring(0, i).trim() to line.substring(i + 1).trim()
    }.filter { it.key.isNotBlank() && !it.key.startsWith("#") }
} else emptyMap()
fun ksGet(k: String): String? = ks[k]
val hasSigningKey = ksGet("keystoreFile") != null

android {
    namespace = "com.example.agnet"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.agnet"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    signingConfigs {
        if (hasSigningKey) {
            create("ci") {
                storeFile = rootProject.file(ksGet("keystoreFile"))
                storePassword = ksGet("storePassword")
                keyAlias = ksGet("keyAlias")
                keyPassword = ksGet("keyPassword")
                storeType = ksGet("storeType") ?: "pkcs12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (hasSigningKey) signingConfig = signingConfigs.getByName("ci")
        }
        debug {
            if (hasSigningKey) signingConfig = signingConfigs.getByName("ci")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-process:2.8.4")

    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.apache.commons:commons-compress:1.26.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.3.7")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
