plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "os.fusion.staple"
    compileSdk = 35

    defaultConfig {
        applicationId = "os.fusion.staple"
        minSdk = 30   // setUserAuthenticationParameters, for the fingerprint-bound decide key
        targetSdk = 35
        // CI's run number, so each build installs over the last one (a higher versionCode) and shows which build it is.
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = run
        versionName = "0.1.$run"
    }

    // One stable key, so each new build installs over the last without losing the phone's pairing. CI writes it
    // from the STAPLE_KEYSTORE_* and STAPLE_KEY_* secrets when they are set; without them (or on a laptop) the debug key signs,
    // and an update then needs an uninstall and a fresh pairing.
    val keystoreFile = System.getenv("STAPLE_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (keystoreFile != null) create("stable") {
            storeFile = keystoreFile
            storeType = "pkcs12"
            storePassword = System.getenv("STAPLE_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("STAPLE_KEY_ALIAS")
            keyPassword = System.getenv("STAPLE_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (keystoreFile != null) "stable" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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
        buildConfig = true   // BuildConfig.VERSION_NAME, shown in the app
    }

    testOptions {
        unitTests.all {
            it.testLogging {
                events("passed", "skipped", "failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")   // #252: the widget's 30-minute refresh
    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub on the JVM; tests use the real library.
    testImplementation("org.json:json:20240303")
}
