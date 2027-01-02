import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing.
//
// The signing password is kept only in the password manager; keystore.properties
// is recreated from it for a release build and deleted again afterwards. Without
// that file a release build is left UNSIGNED, which is what every downstream
// builder needs: F-Droid and other repositories compile from source and sign the
// APK with their own key. For a local release install, ask for signing first:
//
//     ./gradlew :app:assembleRelease -Pomarchy.requireSigning
//
// Then a missing keystore.properties fails the build here, instead of quietly
// producing an APK that adb would refuse or that a stale signed APK could be
// confused with. Debug and tooling tasks (tasks, lint, assembleDebug) never
// need the file.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val releaseBuildRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true)
}
val signingRequired = gradle.startParameter.projectProperties
    .keys.any { it.equals("omarchy.requireSigning", ignoreCase = true) }

if (releaseBuildRequested && signingRequired && !keystorePropertiesFile.exists()) {
    throw GradleException(
        """
        Release build was asked to sign, but keystore.properties is missing.

        Restore it from your password manager, run the build, then delete it again:

            storeFile=keystore/omarchy-remote.jks
            storePassword=<from password manager>
            keyAlias=omarchy-remote
            keyPassword=<same as storePassword>
        """.trimIndent()
    )
}

val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

if (releaseBuildRequested && keystorePropertiesFile.exists()) {
    val missing = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
        .filter { keystoreProperties.getProperty(it).isNullOrBlank() }
    if (missing.isNotEmpty()) {
        throw GradleException(
            "keystore.properties is missing required entries: ${missing.joinToString()}"
        )
    }
    val store = rootProject.file(keystoreProperties.getProperty("storeFile"))
    if (!store.isFile) {
        throw GradleException("Signing keystore not found: ${store.absolutePath}")
    }
}

android {
    namespace = "org.omarchyremote"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.omarchyremote"
        minSdk = 36
        targetSdk = 36
        versionCode = 50
        versionName = "1.1.46"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("io.coil-kt.coil3:coil-compose:3.5.0")
    implementation("io.coil-kt.coil3:coil-svg:3.5.0")

    implementation("com.squareup.okhttp3:okhttp:5.2.1")
    // Exempts SurfaceControl from the hidden-API blocklist so the mirror can
    // switch the display panel off (scrcpy's --turn-screen-off). Apache-2.0.
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    implementation("com.google.zxing:core:3.5.3")

    val camerax = "1.5.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
