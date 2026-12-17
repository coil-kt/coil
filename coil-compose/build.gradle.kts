import coil3.addAllMultiplatformTargets
import coil3.multiplatformAndroidLibrary
import coil3.skikoAwtRuntimeDependency

plugins {
    id("com.android.kotlin.multiplatform.library")
    id("kotlin-multiplatform")
    id("org.jetbrains.kotlinx.atomicfu")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

addAllMultiplatformTargets(enableNativeLinux = false, enableTvos = false)
multiplatformAndroidLibrary(name = "coil3.compose.singleton") {
    androidResources {
        enable = true
    }
}

compose.resources {
    generateResClass = never
}

kotlin {
    sourceSets {
        commonMain {
            dependencies {
                api(projects.coil)
                api(projects.coilComposeCore)
                api(libs.compose.components.resources)
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.coroutines.test)
                implementation(libs.kotlin.test.junit)
                implementation(skikoAwtRuntimeDependency())
            }
        }
    }
}
