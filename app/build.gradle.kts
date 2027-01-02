plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.jchuang1977.ceramichex"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jchuang1977.ceramichex"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "1.2.0"
        resValue("string", "leaderboard_captcha_url", providers.gradleProperty("leaderboardCaptchaUrl").orElse("").get())
    }

    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("signing/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel)
    testImplementation(libs.junit)
}
