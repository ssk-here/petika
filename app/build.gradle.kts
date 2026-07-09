plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.petika.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.petika.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.biometric)
    // Per-app locales (setApplicationLocales) across all API levels, and the
    // AppCompat base activity the language feature needs.
    implementation(libs.androidx.appcompat)
    // Biometric pulls in fragment 1.2.5, whose FragmentActivity crashes on
    // modern permission requests — force a current version.
    implementation(libs.androidx.fragment.ktx)

    // Unit tests run on the JVM; the real org.json artifact replaces the
    // non-functional stubs in the mockable android.jar.
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
