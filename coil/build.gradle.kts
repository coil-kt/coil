import coil3.addAllMultiplatformTargets
import coil3.multiplatformAndroidLibrary
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.export.SwiftExportVisibility
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl

plugins {
    id("com.android.kotlin.multiplatform.library")
    id("kotlin-multiplatform")
    id("org.jetbrains.kotlinx.atomicfu")
}

addAllMultiplatformTargets()
multiplatformAndroidLibrary(name = "coil3.singleton")

kotlin {
    export {
        @OptIn(ExperimentalSwiftExportDsl::class)
        swift {
            moduleName = "CoilSingleton"
            rootPackage = "coil3"
            swiftPackageIntegration {
                outputDirectory.set(layout.buildDirectory.dir("swiftExport"))
                // Export Coil's API without pulling in the entire dependency graph.
                configure(libs.skiko) { visibility.set(SwiftExportVisibility.HIDDEN) }
                configure(libs.okio.core) { visibility.set(SwiftExportVisibility.HIDDEN) }
                configure(libs.coroutines.core) { visibility.set(SwiftExportVisibility.HIDDEN) }
                configure("org.jetbrains.kotlinx:atomicfu") {
                    visibility.set(SwiftExportVisibility.HIDDEN)
                }
            }
        }
    }

    // Only the standalone Swift package needs a bundled HTTP engine.
    targets.withType<KotlinNativeTarget>().configureEach {
        compilations.matching { it.name == "swiftPackageMain" }.configureEach {
            defaultSourceSet.dependencies {
                implementation(projects.coilNetworkKtor3)
                implementation(libs.ktor3.engine.darwin)
            }
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.coilCore)
            }
        }
        commonTest {
            dependencies {
                implementation(projects.internal.testUtils)
                implementation(libs.bundles.test.common)
            }
        }
        getByName("androidHostTest") {
            dependencies {
                implementation(projects.internal.testUtils)
                implementation(libs.bundles.test.jvm)
            }
        }
        getByName("androidDeviceTest") {
            dependencies {
                implementation(projects.internal.testUtils)
                implementation(libs.bundles.test.android)
            }
        }
    }
}

// Package the Swift extensions alongside the exported modules.
for (configuration in listOf("Debug", "Release")) {
    tasks.register<Sync>("assemble${configuration}SwiftPackage") {
        group = "SwiftExport"
        from("src/swift")
        from(tasks.named("export${configuration}SwiftPackage")) {
            into("CoilSingleton")
        }
        into(layout.buildDirectory.dir("swift/$configuration"))
        preserve {
            include(".swiftpm/**", ".build/**")
        }
    }
}
