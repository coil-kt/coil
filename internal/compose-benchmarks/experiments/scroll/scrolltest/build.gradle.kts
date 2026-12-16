import coil3.androidApplication

plugins {
    id("com.android.application")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

val variant = providers.gradleProperty("probeVariant").get()
androidApplication(name = "scroll.bench") {
    defaultConfig {
        applicationId = "coil3.scrollbench.$variant"
        minSdk = 31
    }
    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs["debug"]
        }
    }
}
dependencies {
    implementation(projects.coilComposeCore)
    implementation(libs.androidx.activity.compose)
}
