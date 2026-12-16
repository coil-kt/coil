import coil3.androidTest
plugins { id("com.android.test") }
androidTest(name = "coil3.timing") {
    defaultConfig { minSdk = 31 }
    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs["debug"]
            matchingFallbacks += "release"
        }
    }
    targetProjectPath = ":scrolltest"
    experimentalProperties["android.experimental.self-instrumenting"] = true
}
dependencies {
    implementation(libs.androidx.benchmark.macro)
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.test.uiautomator)
}
