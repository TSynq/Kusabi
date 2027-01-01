plugins {
    // No version: the software.morphe.patches settings plugin brings it.
    id("com.android.application")
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "app.kusabi"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.kusabi"
        // The same as the supported version of LINE.
        minSdk = 32
        targetSdk = 37
        versionCode = 1
        versionName = version.toString()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // For android.util.Log.
        unitTests.isReturnDefaultValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(mapOf("path" to ":patches", "configuration" to "appJarElements")))
    implementation(libs.morphe.patcher)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.kotlin.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
