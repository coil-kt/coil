import coil3.androidApplication

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

androidApplication(name = "coil3.benchmark.app") {
    defaultConfig.minSdk = 31
    sourceSets["main"].assets.directories += "../test-utils/src/androidMain/assets"
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs["debug"]
        }
    }
}

dependencies {
    implementation(projects.coilCompose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.profileinstaller)
}
